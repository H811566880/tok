package io.github.meiyongai.toki.hook

import android.os.Looper
import android.view.View
import android.widget.ImageView
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Method

/** Post-trackHook-dispatch only. HISTORICAL_MATCH is past predicate evidence, not current ownership. */
internal object LayoutLiveMountDiagnostics {
    internal const val TYPE = "X.05Bv"
    internal enum class Kind { INSTALL, Q2, SETTER, STATUS }
    internal enum class Event { INSTALL_ENTER, INSTALL_EXIT, Q2_ENTER, Q2_EXIT, SETTER_ENTER, SETTER_EXIT, BUDGET_END }
    internal enum class Type { UNKNOWN, NULL, IMAGE, VIEW, OTHER }
    internal enum class Relation { UNKNOWN, OFF_MAIN, NOT_LIVE, UNSEEN, PENDING, RETURN_ONLY, HISTORICAL_MATCH }
    internal enum class Install { UNKNOWN, READY, INACTIVE, IDENTITY_REJECTED, CONTRACT_REJECTED, THREW }
    internal class Ticket internal constructor(val kind: Kind, val enter: Int, val exit: Int, val main: Boolean) {
        var valid = true
        var done = false
        var failed = true
        var type = Type.UNKNOWN
        var image: Boolean? = null
        var same: Boolean? = null
        var tag: Boolean? = null
        var gravity: Boolean? = null
        var live: Boolean? = null
        var relation = Relation.UNKNOWN
        var related = 0
    }
    internal fun contract(identity: String?, load: (String) -> Class<*>): Method? {
        if (identity != HostSymbols.HOST_4813_IDENTITY) return null
        val type = load(TYPE)
        check(type.name == TYPE && type.modifiers == 17 && type.superclass == Any::class.java)
        val method = type.getDeclaredMethod("LJJIII", View::class.java, String::class.java)
        check(method.declaringClass === type && method.modifiers == 9 && method.returnType == Void.TYPE)
        return method
    }
    internal class Probe(private val sink: (String, String) -> Unit = HookRuntime::event,
        private val main: () -> Boolean = { Looper.myLooper() === Looper.getMainLooper() }) {
        private val lock = Any()
        private class Record(val ticket: Ticket, owner: Any) {
            val owner = WeakReference(owner)
            var view: WeakReference<View>? = null
        }
        private val records = arrayOfNulls<Record>(8)
        private var cursor = 0
        private var slots = 0
        private var failures = 0
        private var busy = false
        private var installation = false
        private var q2Calls = 0
        private var liveCalls = 0
        private var work = 0
        private var ignored = 0
        private var readFailures = 0
        private var terminal = false
        private fun <T> guarded(fallback: T, block: () -> T): T = try {
            synchronized(lock) {
                if (busy) fallback else {
                    busy = true
                    try { block() } finally { busy = false }
                }
            }
        } catch (_: Throwable) { fallback }
        private fun reserve(kind: Kind): Ticket? {
            if (slots > 28) return null
            if (kind == Kind.Q2 && q2Calls >= 6 || kind == Kind.SETTER && liveCalls >= 8) return null
            if (kind == Kind.Q2) q2Calls++
            if (kind == Kind.SETTER) liveCalls++
            if (kind == Kind.INSTALL && installation) return null
            if (kind == Kind.INSTALL) installation = true
            val first = slots + 1
            slots += 2
            return Ticket(kind, first, slots, main())
        }
        private fun write(t: Ticket, event: Event, exit: Boolean = false, install: Install = Install.UNKNOWN,
            resolvedExact: Boolean? = null) {
            val seq = if (exit) t.exit else t.enter
            val text = "live-mount-v1 seq=$seq event=${event.name} call=${t.enter} main=${t.main}" +
                " type=${t.type.name} relation=${t.relation.name} q2=${t.related} live=${t.live}" +
                " image=${t.image} same=${t.same} tag=${t.tag} gravity=${t.gravity}" +
                " threw=${t.failed} valid=${t.valid} install=${install.name} resolvedExact=$resolvedExact" +
                " used=$slots failures=$failures work=$work ignored=$ignored readFailures=$readFailures q2Calls=$q2Calls liveCalls=$liveCalls"
            try {
                check(text.length + 24 <= 512)
                sink("TokiLiveMountDiagnostic", text)
            } catch (_: Throwable) { failures++ }
        }
        fun q2Enter(): Ticket? = guarded(null) {
            val t = reserve(Kind.Q2) ?: return@guarded null
            write(t, Event.Q2_ENTER)
            t
        }
        fun owner(t: Ticket?, value: Any) { guarded(Unit) {
            if (t == null || !t.main || t.done) return@guarded
            for (old in records) if (old != null && old.owner.get() === value) old.ticket.valid = false
            records[cursor] = Record(t, value)
            cursor = (cursor + 1) % records.size
        } }
        fun returned(t: Ticket?, value: Any?) { guarded(Unit) {
            if (t == null || t.done) return@guarded
            t.type = when (value) { null -> Type.NULL; is ImageView -> Type.IMAGE; is View -> Type.VIEW; else -> Type.OTHER }
            if (!t.main || !t.valid || value !is View) return@guarded
            for (old in records) if (old != null && old.ticket !== t && old.view?.get() === value) old.ticket.valid = false
            for (record in records) if (record != null && record.ticket === t) record.view = WeakReference(value)
        } }
        fun matched(t: Ticket?, matched: Boolean) { guarded(Unit) {
            if (t == null || t.done) return@guarded
            // true consumes the complete, unchanged original predicate; false does not identify its failed term.
            if (matched) { t.image = true; t.same = true; t.tag = true; t.gravity = true }
        } }
        fun succeeded(t: Ticket?) { guarded(Unit) { if (t != null && !t.done) t.failed = false } }
        fun q2Exit(t: Ticket?) { guarded(Unit) {
            if (t == null || t.done) return@guarded
            t.done = true
            write(t, Event.Q2_EXIT, true)
        } }
        private fun correlate(t: Ticket, view: View?) {
            if (!t.main) { t.relation = Relation.OFF_MAIN; return }
            if (view == null) { t.relation = Relation.UNKNOWN; return }
            t.relation = Relation.UNSEEN
            for (old in records) {
                if (old == null || !old.ticket.valid || old.owner.get() == null || old.view?.get() !== view) continue
                t.related = old.ticket.enter
                t.relation = when {
                    !old.ticket.done -> Relation.PENDING
                    old.ticket.failed -> Relation.RETURN_ONLY
                    old.ticket.same == true -> Relation.HISTORICAL_MATCH
                    else -> Relation.RETURN_ONLY
                }
                return
            }
        }
        private fun terminal(forced: Boolean = false) {
            if (terminal || !forced && work < 64 && liveCalls < 8) return
            terminal = true
            val t = Ticket(Kind.STATUS, 31, 31, false)
            t.failed = false
            write(t, Event.BUDGET_END)
        }
        fun setterEnter(argument: (Int) -> Any?): Ticket? = guarded(null) {
            if (terminal || work >= 64 || liveCalls >= 8) return@guarded null
            work++
            try {
                if ((argument(1) as? String) != "live") { ignored++; terminal(); return@guarded null }
                val t = reserve(Kind.SETTER) ?: return@guarded null
                t.live = true
                val view = argument(0) as? View
                t.type = when (view) { null -> Type.NULL; is ImageView -> Type.IMAGE; else -> Type.VIEW }
                correlate(t, view)
                write(t, Event.SETTER_ENTER)
                terminal()
                t
            } catch (_: Throwable) { readFailures++; terminal(true); null }
        }
        fun setterExit(t: Ticket?, failed: Boolean) { guarded(Unit) {
            if (t == null || t.done) return@guarded
            t.done = true
            t.failed = failed
            write(t, Event.SETTER_EXIT, true)
        } }
        fun installEnter(): Ticket? = guarded(null) {
            val t = reserve(Kind.INSTALL) ?: return@guarded null
            write(t, Event.INSTALL_ENTER)
            t
        }
        fun installExit(t: Ticket?, state: Install, resolved: Boolean?) { guarded(Unit) {
            if (t == null || t.done) return@guarded
            t.done = true
            t.failed = state == Install.THREW || state == Install.CONTRACT_REJECTED
            write(t, Event.INSTALL_EXIT, true, state, resolved)
        } }
        internal fun snapshot(): IntArray = synchronized(lock) {
            intArrayOf(slots, failures, records.count { it != null })
        }
    }
    internal val process = Probe()
    fun install(module: XposedModule, loader: ClassLoader, feature: String) {
        val t = process.installEnter() ?: return
        var state = Install.THREW
        var resolved: Boolean? = null
        try {
            if (!HookRuntime.scope(feature).active) { state = Install.INACTIVE; return }
            val method = try { contract(HostSymbols.currentIdentity()) { loader.loadClass(it) } }
            catch (_: Throwable) { state = Install.CONTRACT_REJECTED; return }
            if (method == null) { state = Install.IDENTITY_REJECTED; return }
            resolved = try {
                HostSymbols.name(HostSymbol.LAYOUT_TOOLBAR) == TYPE &&
                    HostSymbols.member(HostSymbol.LAYOUT_TOOLBAR, "tag") == "LJJIII"
            } catch (_: Throwable) { null }
            module.trackHook(feature, method, requiresConfiguration = false).intercept { chain ->
                val observation = process.setterEnter { chain.getArg<Any?>(it) }
                var failed = true
                try {
                    val result = chain.proceed()
                    failed = false
                    result
                } finally { process.setterExit(observation, failed) }
            }
            state = Install.READY
        } catch (_: Throwable) {
            // Optional diagnostic installation cannot revoke existing q2/destroy/claims or replace their errors.
            state = Install.THREW
        } finally { process.installExit(t, state, resolved) }
    }
}
