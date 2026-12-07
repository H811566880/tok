package io.github.meiyongai.toki.hook

import android.os.Looper
import android.view.View

/** Process-global, bounded, content-free LIVE observations; never owns a host object. */
internal object LayoutLiveDiagnostics {
    internal const val BUILD = "live-diag-v1"
    private const val TAG = "TokiLiveDiagnostic"
    internal enum class InstallReason { READY, SCOPE_REJECTED, IDENTITY_REJECTED, IDENTITY_THROW, CONTRACT_THROW, REGISTRATION_THROW }
    internal enum class Release { DESTROY, DETACH, DISPOSE, REBIND }
    internal enum class ResultType { UNKNOWN, NULL, IMAGE, VIEW, OTHER }
    private enum class Kind { INSTALL, CONFIG, CREATE, ATTACH, RELEASE }
    // 31 regular reservations plus one marker, all ASCII and <=512 bytes including tag.
    // Reserving a full 512 bytes per event bounds all concurrent/in-flight writes by 16KiB.
    // The final regular reservation closes collection before rendering; no reset per owner.
    private val process = Budget()

    internal class Budget(private val sink: (String, String) -> Unit = HookRuntime::event) {
        private val lock = Any()
        private val counts = IntArray(5)
        private var slots = 0
        private var samples = 0
        private var markerPending = false
        @Volatile private var full = false
        private var configSeen = false
        private var lastReady = false
        private var lastTop: Boolean? = null
        private fun take(kind: Kind): Boolean {
            if (full || counts[kind.ordinal] >= when (kind) {
                Kind.INSTALL, Kind.CONFIG, Kind.RELEASE -> 4
                Kind.CREATE -> 16
                Kind.ATTACH -> 3
            }) return false
            counts[kind.ordinal]++
            slots++
            if (slots == 31) { full = true; markerPending = true }
            return true
        }
        private fun admit(kind: Kind): Boolean = synchronized(lock) { take(kind) }
        private fun marker() {
            val send = synchronized(lock) {
                if (!markerPending) false else { markerPending = false; true }
            }
            if (send) try { sink(TAG, "live-diag-v1 event=BUDGET_REACHED") } catch (_: Throwable) { }
        }
        private fun write(message: () -> String) {
            if (!full) try {
                val line = "$BUILD ${message()}"
                if (line.length + TAG.length + 2 <= 512) sink(TAG, line)
            } catch (_: Throwable) { }
            marker()
        }
        internal fun install(identity: Boolean?, scope: Boolean, contract: Boolean,
            q2: Boolean, destroy: Boolean, reason: InstallReason) {
            if (admit(Kind.INSTALL)) write {
                "event=INSTALL identity=$identity scope=$scope contract=$contract q2=$q2 destroy=$destroy reason=$reason"
            }
        }
        internal fun configuration(ready: Boolean, top: Boolean?, revision: () -> Long?) {
            val accepted = synchronized(lock) {
                if (full || configSeen && lastReady == ready && lastTop == top) false
                else if (!take(Kind.CONFIG)) false else {
                    configSeen = true; lastReady = ready; lastTop = top; true
                }
            }
            if (accepted) write { "event=CONFIG ready=$ready revision=${revision()} top=$top" }
        }
        internal fun begin(): Sample? = synchronized(lock) {
            if (full || samples >= 8) null else Sample(++samples)
        }
        internal fun open(sample: Sample): Boolean = !full && synchronized(lock) { !full && sample.events < 2 }
        private fun takeSample(sample: Sample): Boolean = synchronized(lock) {
            if (sample.events >= 2 || !take(Kind.CREATE)) false else { sample.events++; true }
        }
        internal fun created(sample: Sample, main: () -> Boolean) {
            if (takeSample(sample)) write {
                "event=CREATE sample=${sample.id} type=${sample.type} main=${main()} scope=${sample.scope} call=${sample.call} image=${sample.image} same=${sample.same} tag=${sample.tag} gravity=${sample.gravity} threw=${sample.threw}"
            }
        }
        internal fun reserveClaim(sample: Sample?): Reservation? = synchronized(lock) {
            if (sample != null && takeSample(sample)) Reservation(this, sample.id, false) else null
        }
        internal fun reserveAttach(): Reservation? = synchronized(lock) {
            if (take(Kind.ATTACH)) Reservation(this, null, true) else null
        }
        private fun consume(token: Reservation?, attach: Boolean): Boolean = synchronized(lock) {
            if (token == null || token.budget !== this || token.attach != attach || token.finished) false
            else { token.finished = true; true }
        }
        internal fun claimReserved(token: Reservation?, enabled: Boolean, established: Boolean,
            before: Int?, after: () -> Int?) {
            if (consume(token, false)) write {
                "event=CLAIM sample=${token!!.sampleId} enabled=$enabled established=$established before=${visibility(before)} after=${visibility(safeRead(after))}"
            }
        }
        internal fun claim(sample: Sample?, enabled: Boolean, established: Boolean,
            before: Int?, after: () -> Int?) = claimReserved(reserveClaim(sample), enabled, established, before, after)
        internal fun before(token: Reservation?, read: () -> Int): Int? {
            val accepted = synchronized(lock) {
                if (full || token == null || token.budget !== this || token.finished || token.beforeRead) false
                else { token.beforeRead = true; true }
            }
            return if (accepted) safeRead(read) else null
        }
        internal fun attachedReserved(token: Reservation?, enabled: Boolean, established: Boolean,
            before: Int?, after: () -> Int?) {
            if (consume(token, true)) write {
                "event=CLAIM_ATTACH enabled=$enabled established=$established before=${visibility(before)} after=${visibility(safeRead(after))}"
            }
        }
        internal fun attached(enabled: Boolean, established: Boolean, before: Int?, after: () -> Int?) =
            attachedReserved(reserveAttach(), enabled, established, before, after)
        internal fun beforeAttach(read: () -> Int): Int? = before(reserveAttach(), read)
        internal fun released(reason: Release) {
            if (admit(Kind.RELEASE)) write { "event=RELEASE reason=$reason" }
        }
        private fun safeRead(read: () -> Int?): Int? = try { if (full) null else read() } catch (_: Throwable) { null }
        private fun visibility(value: Int?): String = when (value) {
            View.VISIBLE -> "0"
            View.INVISIBLE -> "4"
            View.GONE -> "8"
            else -> "unknown"
        }
    }
    internal class Reservation internal constructor(internal val budget: Budget, internal val sampleId: Int?, internal val attach: Boolean) {
        internal var beforeRead = false
        internal var finished = false
    }
    internal class Sample(val id: Int) {
        internal var events = 0
        internal var type = ResultType.UNKNOWN
        internal var scope: Boolean? = null
        internal var call: Boolean? = null
        internal var image: Boolean? = null
        internal var same: Boolean? = null
        internal var tag: Boolean? = null
        internal var gravity: Boolean? = null
        internal var threw = true
    }
    internal fun begin(): Sample? = process.begin()
    internal fun observing(sample: Sample?) = sample != null && process.open(sample)
    internal fun created(sample: Sample) = process.created(sample) { Looper.myLooper() === Looper.getMainLooper() }
    internal fun claim(sample: Sample?, enabled: Boolean, established: Boolean, before: Int?, after: () -> Int?) =
        process.claim(sample, enabled, established, before, after)
    internal fun reserveClaim(sample: Sample?): Reservation? = process.reserveClaim(sample)
    internal fun reserveAttach(): Reservation? = process.reserveAttach()
    internal fun before(token: Reservation?, read: () -> Int): Int? = process.before(token, read)
    internal fun claimReserved(token: Reservation?, enabled: Boolean, established: Boolean, before: Int?, after: () -> Int?) =
        process.claimReserved(token, enabled, established, before, after)
    internal fun attachedReserved(token: Reservation?, enabled: Boolean, established: Boolean, before: Int?, after: () -> Int?) =
        process.attachedReserved(token, enabled, established, before, after)
    internal fun attached(enabled: Boolean, established: Boolean, before: Int?, after: () -> Int?) =
        process.attached(enabled, established, before, after)
    internal fun beforeAttach(read: () -> Int): Int? = process.beforeAttach(read)
    internal fun released(reason: Release) = process.released(reason)
    internal fun install(identity: Boolean?, scope: Boolean, contract: Boolean,
        q2: Boolean, destroy: Boolean, reason: InstallReason) = process.install(identity, scope, contract, q2, destroy, reason)
    internal fun configuration(ready: Boolean, top: Boolean?, revision: () -> Long?) =
        process.configuration(ready, top, revision)
}
