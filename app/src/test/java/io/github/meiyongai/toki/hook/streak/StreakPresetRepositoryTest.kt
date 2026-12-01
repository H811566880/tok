package io.github.meiyongai.toki.hook.streak

import android.app.Application
import android.content.Context
import android.os.Handler
import io.github.meiyongai.toki.provider.ConfigClient
import io.github.meiyongai.toki.provider.ConfigStore
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Executors

/** Actual Repository/Tracker/reflection/Generation/storage; no alternate ownership implementation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35], application = Application::class)
class StreakPresetRepositoryTest {
    private val fixtures = StreakHostPortsTest()
    private val host get() = fixtures.app
    private val home get() = fixtures.home
    private lateinit var tracker: StreakHostPorts.Tracker
    private lateinit var repository: StreakPresetRepository
    private fun <T> work(block: () -> T): T {
        val worker = Executors.newSingleThreadExecutor()
        return try { worker.submit<T> { block() }.get() } finally { worker.shutdownNow() }
    }
    private fun resetConfig() {
        fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
        (field(ConfigClient::class.java, "main").get(null) as Handler).removeCallbacksAndMessages(null)
        for (name in listOf("listeners", "stateListeners"))
            (field(ConfigClient::class.java, name).get(null) as MutableCollection<*>).clear()
        for (name in listOf("initialized", "host")) field(ConfigClient::class.java, name).set(null, false)
        for (name in listOf("connectionChanged", "hostSessionTransform", "effectiveCache")) field(ConfigClient::class.java, name).set(null, null)
        val store = field(ConfigClient::class.java, "store").get(null)
        for (name in listOf("current", "syncError", "local", "remote")) field(ConfigStore::class.java, name).set(store, null)
        for (name in listOf("isReady", "host")) field(ConfigStore::class.java, name).set(store, false)
    }
    @Before fun setup() {
        resetConfig(); fixtures.setup()
        val preferences = RuntimeEnvironment.getApplication().getSharedPreferences("account-selection-88494", Context.MODE_PRIVATE)
        assertTrue(preferences.edit().clear().putInt(ConfigStore.PROTOCOL, 1).putLong(ConfigStore.REVISION, 1L)
            .putBoolean("streak_enabled", true).commit())
        assertTrue(ConfigClient.initHost({ preferences }) {})
        tracker = work { StreakHostPorts.Tracker(host, StreakHostPorts.Reflect(fixtures.types())).also { it.install() } }
        repository = StreakPresetRepository(host, javaClass.classLoader!!) { tracker.openAccount() }
    }
    @After fun cleanup() {
        repository.close(); resetConfig()
        assertEquals(0, StreakHostPortsTest.SendService.calls)
        val claims = File(home, "toki-streak-v1/claims")
        if (claims.exists()) assertTrue("selection never writes claims", claims.listFiles()!!.isEmpty())
    }
    private fun noOwner(view: StreakPresetRepository.View, code: String) {
        assertEquals(code, view.code); assertNull(view.owner); assertTrue(view.favorites.isEmpty())
    }
    private fun aba() {
        StreakHostPortsTest.Account.uid = "33"; StreakHostPortsTest.Account.event()
        StreakHostPortsTest.Account.uid = "11"; StreakHostPortsTest.Account.event()
    }
    @Test fun loggedInWithoutGraphQueriesAndSelectsRealFavoritesWithoutSenderOrClaim88494() = work {
        val base = fixtures.types()
        var forbidden = 0
        val accountOnly = StreakHostPorts.Tracker(host, StreakHostPorts.Reflect(StreakHostPorts.Types {
            if (it in setOf("X.0BPd", "X.0Bke", "X.052v", "X.0pKu", "X.0pTg", "X.0pLl")) {
                forbidden++; throw AssertionError("selection touched a sending graph")
            }
            base.load(it)
        })).also { it.install() }
        repository.close()
        repository = StreakPresetRepository(host, javaClass.classLoader!!) { accountOnly.openAccount() }
        val view = repository.query()
        assertEquals("ok", view.code); assertEquals("1:77", view.favorites.single().id)
        assertEquals("ok", repository.select(view.favorites.single().id, view.owner!!))
        assertEquals("1:77", repository.query().selectedId)
        assertEquals(0, forbidden); assertEquals(0, StreakHostPortsTest.Facade.captures)
        assertTrue(StreakHostPortsTest.TemplateService.calls >= 2)
    }
    @Test fun logoutAndEveryNonCanonicalUidNeverPublishAnOwner88494() = work {
        StreakHostPortsTest.Account.logged = false
        noOwner(repository.query(), "account_unavailable")
        StreakHostPortsTest.Account.logged = true
        for (uid in listOf("", "0", "-1", "011", "+11", " 11", "11 ", "9223372036854775808")) {
            StreakHostPortsTest.Account.uid = uid; StreakHostPortsTest.Account.event()
            noOwner(repository.query(), "account_unavailable")
        }
        assertFalse(File(home, "toki-streak-host-v1/session").exists())
        assertEquals(0, StreakHostPortsTest.Facade.captures)
    }
    @Test fun querySwitchAndAbaInsideRealFavoriteReadNeverRelabelOldList88494() = work {
        val original = repository.query(); assertEquals("ok", original.code)
        val generation = File(home, "toki-streak-v1/runtime-generation").readBytes()
        StreakHostPortsTest.TemplateService.afterEncode = {
            StreakHostPortsTest.Account.uid = "33"; StreakHostPortsTest.Account.event()
        }
        noOwner(repository.query(), "account_changed")
        assertArrayEquals(generation, File(home, "toki-streak-v1/runtime-generation").readBytes())
        StreakHostPortsTest.TemplateService.afterEncode = null
        // This global list still identifies account A: B cannot receive an owner.
        noOwner(repository.query(), "favorites_unavailable")
        StreakHostPortsTest.Account.uid = "11"; StreakHostPortsTest.Account.event()
        StreakHostPortsTest.TemplateService.afterEncode = { aba() }
        noOwner(repository.query(), "account_changed")
        assertArrayEquals(generation, File(home, "toki-streak-v1/runtime-generation").readBytes())
        StreakHostPortsTest.TemplateService.afterEncode = null
        val fresh = repository.query()
        assertEquals("ok", fresh.code); assertNotEquals(original.owner, fresh.owner)
        assertEquals("account_changed", repository.select("1:77", original.owner!!))
    }
    @Test fun selectSwitchAndAbaDuringRefreshRejectOldOwnerBeforeAnyStorageMutation88494() = work {
        val original = repository.query(); assertEquals("ok", original.code)
        val state = File(home, "toki-streak-v1/state").readBytes()
        val generation = File(home, "toki-streak-v1/runtime-generation").readBytes()
        StreakHostPortsTest.Favorites.afterRefresh = {
            StreakHostPortsTest.Account.uid = "33"; StreakHostPortsTest.Account.event()
        }
        assertEquals("account_changed", repository.select("1:77", original.owner!!))
        assertArrayEquals(state, File(home, "toki-streak-v1/state").readBytes())
        assertArrayEquals(generation, File(home, "toki-streak-v1/runtime-generation").readBytes())
        StreakHostPortsTest.Favorites.afterRefresh = null
        StreakHostPortsTest.Account.uid = "11"; StreakHostPortsTest.Account.event()
        val next = repository.query()
        assertEquals("ok", next.code); assertNotEquals(original.owner, next.owner)
        val beforeAba = File(home, "toki-streak-v1/state").readBytes()
        StreakHostPortsTest.Favorites.afterRefresh = { aba() }
        assertEquals("account_changed", repository.select("1:77", next.owner!!))
        assertArrayEquals(beforeAba, File(home, "toki-streak-v1/state").readBytes())
        StreakHostPortsTest.Favorites.afterRefresh = null
        val fresh = repository.query(); assertEquals("ok", fresh.code)
        assertEquals("account_changed", repository.select("1:77", next.owner!!))
        assertEquals("account_changed", repository.clear(original.owner!!))
    }
    @Test fun graphRebindAndRepositoryReopenPreserveSharedGenerationPresetAndPosition88494() = work {
        val original = repository.query(); assertEquals("ok", original.code)
        assertEquals("ok", repository.select("1:77", original.owner!!))
        val first = tracker.open()!!
        val storage = HostStreakStorage.open(host)!!
        val g = StreakRuntime.Generation(host).bind(first.session)
        assertEquals(HostStreakStorage.Status.READY, storage.bind(first.session.account, g).status)
        assertEquals(HostStreakStorage.Status.READY, storage.savePosition(first.session.account, g, StreakFloatingButton.Position(0.25f, 0.75f)))
        val journal = File(home, "toki-streak-host-v1/session").readBytes()
        val runtimeJournal = File(home, "toki-streak-v1/runtime-generation").readBytes()
        val state = File(home, "toki-streak-v1/state").readBytes()
        StreakHostPortsTest.Facade.provider = StreakHostPortsTest.Provider()
        val next = tracker.open()!!
        assertFalse(first.ports.isCurrent(first.session)); assertNull(first.ports.sender(first.session))
        assertSame(first.session, next.session)
        assertEquals(g, StreakRuntime.Generation(host).bind(next.session))
        repository.close()
        repository = StreakPresetRepository(host, javaClass.classLoader!!) { tracker.openAccount() }
        repeat(3) {
            val selected = repository.query()
            assertEquals("ok", selected.code); assertEquals(original.owner, selected.owner); assertEquals("1:77", selected.selectedId)
            assertEquals(g, StreakRuntime.Generation(host).bind(next.session))
        }
        val snapshot = storage.snapshot(next.session.account, g)
        assertEquals(HostStreakStorage.Status.READY, snapshot.status)
        assertEquals(0.25f, snapshot.position.x, 0f); assertEquals(0.75f, snapshot.position.y, 0f)
        assertArrayEquals(journal, File(home, "toki-streak-host-v1/session").readBytes())
        assertArrayEquals(runtimeJournal, File(home, "toki-streak-v1/runtime-generation").readBytes())
        assertArrayEquals(state, File(home, "toki-streak-v1/state").readBytes())
    }
    @Test fun unknownFavoriteOwnerOrLoadingCannotIssueOwnerOrErasePreset88494() = work {
        val first = repository.query(); assertEquals("ok", first.code)
        assertEquals("ok", repository.select("1:77", first.owner!!))
        val state = File(home, "toki-streak-v1/state").readBytes()
        StreakHostPortsTest.Favorites.owner = "33"
        noOwner(repository.query(), "favorites_unavailable")
        assertEquals("favorite_unavailable", repository.select("1:77", first.owner!!))
        assertArrayEquals(state, File(home, "toki-streak-v1/state").readBytes())
        StreakHostPortsTest.Favorites.owner = "11"; StreakHostPortsTest.Favorites.loading = true
        noOwner(repository.query(), "favorites_unavailable")
        assertArrayEquals(state, File(home, "toki-streak-v1/state").readBytes())
        StreakHostPortsTest.Favorites.loading = false
        assertEquals("1:77", repository.query().selectedId)
    }
    @Test fun legacyOrMissingGraphCannotBecomeSendingCapabilityAfterSelection88494() = work {
        val view = repository.query(); assertEquals("ok", view.code)
        assertEquals("ok", repository.select("1:77", view.owner!!))
        StreakHostPortsTest.Facade.wrappedOwner = Any()
        assertNull(tracker.open())
        assertEquals(StreakHostPorts.Failure.OWNER_NOT_SESSION_SCOPED, StreakHostPorts.lastFailure())
        assertEquals("1:77", repository.query().selectedId)
        StreakHostPortsTest.Facade.wrappedOwner = null
        StreakHostPortsTest.Facade.provider.LJFF.LJII = null
        assertNull(tracker.open())
        assertEquals(StreakHostPorts.Failure.CLIENT_UNAVAILABLE, StreakHostPorts.lastFailure())
        assertEquals(view.owner, repository.query().owner)
        assertEquals("1:77", repository.query().selectedId)
    }
    @Test fun corruptStateOrGenerationRemainUnavailableWithoutRepairOrToken88494() = work {
        val first = repository.query(); assertEquals("ok", first.code)
        assertEquals("ok", repository.select("1:77", first.owner!!))
        val state = File(home, "toki-streak-v1/state")
        val bytes = state.readBytes(); bytes[15] = (bytes[15].toInt() xor 1).toByte(); state.writeBytes(bytes)
        noOwner(repository.query(), "storage_unavailable")
        assertArrayEquals(bytes, state.readBytes())
        val generation = File(home, "toki-streak-v1/runtime-generation")
        val damaged = generation.readBytes(); damaged[15] = (damaged[15].toInt() xor 1).toByte(); generation.writeBytes(damaged)
        noOwner(repository.query(), "storage_unavailable")
        assertArrayEquals(damaged, generation.readBytes()); assertArrayEquals(bytes, state.readBytes())
    }
    @Test fun processRestartRotatesAccountTokenAndCorruptOrPendingJournalFailsClosed88494() = work {
        val first = repository.query(); assertEquals("ok", first.code)
        val lease = tracker.openAccount()!!
        val next = StreakHostPorts.Tracker(host, StreakHostPorts.Reflect(fixtures.types())).also { it.install() }
        val reconstructed = next.openAccount()!!
        assertTrue(reconstructed.session.epoch > lease.session.epoch)
        assertNotEquals(reconstructed.session.loginSession, lease.session.loginSession)
        val other = StreakPresetRepository(host, javaClass.classLoader!!) { next.openAccount() }
        try {
            val current = other.query(); assertEquals("ok", current.code); assertNotEquals(first.owner, current.owner)
            assertEquals("account_changed", other.select("1:77", first.owner!!))
        } finally { other.close() }
        repository.close()
        val journal = File(home, "toki-streak-host-v1/session")
        val corrupt = journal.readBytes(); corrupt[15] = (corrupt[15].toInt() xor 1).toByte(); journal.writeBytes(corrupt)
        val reopened = StreakHostPorts.Tracker(host, StreakHostPorts.Reflect(fixtures.types())).also { it.install() }
        repository = StreakPresetRepository(host, javaClass.classLoader!!) { reopened.openAccount() }
        noOwner(repository.query(), "account_unavailable")
        assertNull(reopened.open()); assertEquals(StreakHostPorts.Failure.SESSION_JOURNAL, StreakHostPorts.lastFailure())
        assertArrayEquals(corrupt, journal.readBytes())
        File(home, "toki-streak-host-v1/session.pending").writeBytes(byteArrayOf(1))
        noOwner(repository.query(), "account_unavailable")
        assertTrue(File(home, "toki-streak-host-v1/session.pending").exists())
    }
    @Test fun symlinkedAccountJournalIsNotFollowedBySelection88494() = work {
        val root = File(home, "toki-streak-host-v1").also { assertTrue(it.mkdir()) }
        val outside = File(home, "outside-session").also { it.writeBytes(byteArrayOf(1, 2, 3)) }
        Files.createSymbolicLink(File(root, "session").toPath(), outside.toPath())
        noOwner(repository.query(), "account_unavailable")
        assertArrayEquals(byteArrayOf(1, 2, 3), outside.readBytes())
        assertFalse(File(home, "toki-streak-v1").exists())
    }
    @Test fun defaultRepositoryAndStrictOpenShareOneProcessTrackerWithoutReallocating88494() = work {
        val loader = javaClass.classLoader!!
        val field = StreakHostPorts::class.java.getDeclaredField("trackers").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val cache = field.get(null) as java.util.IdentityHashMap<ClassLoader, MutableMap<String, StreakHostPorts.Tracker>>
        val key = host.noBackupFilesDir.canonicalPath
        synchronized(cache) { assertNull(cache.getOrPut(loader) { HashMap() }.put(key, tracker)) }
        val defaults = StreakPresetRepository(host, loader)
        var sending: StreakHostPorts.Binding? = null
        try {
            val first = defaults.query()
            assertEquals("ok", first.code); assertEquals(0, StreakHostPortsTest.Facade.captures)
            assertEquals("ok", defaults.select("1:77", first.owner!!))
            val session = tracker.openAccount()!!.session
            val journal = File(home, "toki-streak-host-v1/session").readBytes()
            val runtime = File(home, "toki-streak-v1/runtime-generation").readBytes()
            sending = StreakHostPorts.open(host, loader)
            assertNotNull(sending); assertSame(session, sending!!.session)
            val queried = defaults.query()
            assertEquals("ok", queried.code); assertEquals(first.owner, queried.owner); assertEquals("1:77", queried.selectedId)
            assertArrayEquals(journal, File(home, "toki-streak-host-v1/session").readBytes())
            assertArrayEquals(runtime, File(home, "toki-streak-v1/runtime-generation").readBytes())
        } finally {
            sending?.close(); defaults.close()
            synchronized(cache) { cache[loader]?.remove(key); if (cache[loader]?.isEmpty() == true) cache.remove(loader) }
        }
    }

    @Test fun refreshLoadingThenNextSamplePublishesRealFavorites88520() = work {
        StreakHostPortsTest.Favorites.afterRefresh = { StreakHostPortsTest.Favorites.loading = true }
        StreakHostPortsTest.Favorites.beforeValue = { sample ->
            if (sample == 2) StreakHostPortsTest.Favorites.loading = false
        }
        val view = repository.query()
        assertEquals("ok", view.code); assertNotNull(view.owner); assertNull(view.selectedId)
        assertEquals("1:77", view.favorites.single().id)
        assertEquals(2, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(1, StreakHostPortsTest.Favorites.loads); assertEquals(1, StreakHostPortsTest.TemplateService.calls)
        assertEquals(0, StreakHostPortsTest.Facade.captures)
    }

    @Test fun persistentLoadingAndNullReadsAreBoundedWithoutOwnerOrStorage88520() = work {
        StreakHostPortsTest.Favorites.loading = true
        noOwner(repository.query(), "favorites_unavailable")
        assertEquals(21, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(1, StreakHostPortsTest.Favorites.loads)
        StreakHostPortsTest.Favorites.loading = false; StreakHostPortsTest.Favorites.nullState = true
        StreakHostPortsTest.Favorites.flowReads = 0
        noOwner(repository.query(), "favorites_unavailable")
        assertEquals(21, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(2, StreakHostPortsTest.Favorites.loads)
        StreakHostPortsTest.Favorites.nullState = false; StreakHostPortsTest.Favorites.nullFlow = true
        StreakHostPortsTest.Favorites.flowReads = 0
        noOwner(repository.query(), "favorites_unavailable")
        assertEquals(0, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(3, StreakHostPortsTest.Favorites.loads)
        assertEquals(0, StreakHostPortsTest.TemplateService.calls); assertEquals(0, StreakHostPortsTest.Facade.captures)
        assertFalse("no Generation, preset, claim or selection token on timeout", File(home, "toki-streak-v1").exists())
    }

    @Test fun explicitEmptyFavoritesAreReadyWithoutAdditionalSamples88520() = work {
        StreakHostPortsTest.Favorites.items.clear()
        val view = repository.query()
        assertEquals("ok", view.code); assertNotNull(view.owner); assertTrue(view.favorites.isEmpty())
        assertNull(view.selectedId); assertEquals(1, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(1, StreakHostPortsTest.Favorites.loads); assertEquals(0, StreakHostPortsTest.TemplateService.calls)
    }

    @Test fun accountSwitchAndAbaOnLaterSampleNeverPublishOwner88520() = work {
        StreakHostPortsTest.Favorites.loading = true
        StreakHostPortsTest.Favorites.beforeValue = { sample ->
            if (sample == 2) {
                StreakHostPortsTest.Favorites.loading = false
                StreakHostPortsTest.Account.uid = "33"; StreakHostPortsTest.Account.event()
            }
        }
        noOwner(repository.query(), "account_changed")
        assertEquals(2, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(1, StreakHostPortsTest.Favorites.loads)
        assertFalse(File(home, "toki-streak-v1").exists())
        StreakHostPortsTest.Account.uid = "11"; StreakHostPortsTest.Account.event()
        StreakHostPortsTest.Favorites.loading = true; StreakHostPortsTest.Favorites.flowReads = 0
        StreakHostPortsTest.Favorites.beforeValue = { sample ->
            if (sample == 2) { StreakHostPortsTest.Favorites.loading = false; aba() }
        }
        noOwner(repository.query(), "account_changed")
        assertEquals(2, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(2, StreakHostPortsTest.Favorites.loads)
        assertEquals(0, StreakHostPortsTest.TemplateService.calls)
        assertFalse(File(home, "toki-streak-v1").exists())
    }

    @Test fun repositoryOwnerChangeOnLaterSampleIsNotLoadingTimeout88520() = work {
        StreakHostPortsTest.Favorites.loading = true
        StreakHostPortsTest.Favorites.beforeValue = { sample ->
            if (sample == 2) {
                StreakHostPortsTest.Favorites.owner = "33"
                StreakHostPortsTest.Favorites.loading = false
            }
        }
        noOwner(repository.query(), "account_changed")
        assertEquals(2, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(1, StreakHostPortsTest.Favorites.loads); assertEquals(0, StreakHostPortsTest.TemplateService.calls)
        assertFalse(File(home, "toki-streak-v1").exists())
    }

    @Test fun repositoryOwnerChangeDuringRefreshRejectsWithoutSampling88520() = work {
        StreakHostPortsTest.Favorites.afterRefresh = {
            StreakHostPortsTest.Favorites.owner = "33"; StreakHostPortsTest.Favorites.loading = true
        }
        noOwner(repository.query(), "account_changed")
        assertEquals(0, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(1, StreakHostPortsTest.Favorites.loads)
        assertFalse(File(home, "toki-streak-v1").exists())
    }

    @Test fun configRevisionChangeOnLaterSampleNeverIssuesOwner88520() = work {
        val field = ConfigClient::class.java.getDeclaredField("store").apply { isAccessible = true }
        val store = field.get(null) as ConfigStore
        val preferences = RuntimeEnvironment.getApplication().getSharedPreferences("account-selection-88494", Context.MODE_PRIVATE)
        StreakHostPortsTest.Favorites.loading = true
        StreakHostPortsTest.Favorites.beforeValue = { sample ->
            if (sample == 2) {
                assertTrue(preferences.edit().putLong(ConfigStore.REVISION, 2L).commit())
                store.reloadHost(); StreakHostPortsTest.Favorites.loading = false
            }
        }
        noOwner(repository.query(), "account_changed")
        assertEquals(2L, ConfigClient.revision); assertEquals(2, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(1, StreakHostPortsTest.Favorites.loads); assertEquals(0, StreakHostPortsTest.TemplateService.calls)
        assertFalse(File(home, "toki-streak-v1").exists())
    }

    @Test fun configBecomingUnavailableOnLaterSampleNeverIssuesOwner88520() = work {
        StreakHostPortsTest.Favorites.loading = true
        StreakHostPortsTest.Favorites.beforeValue = { sample ->
            if (sample == 2) { resetConfig(); StreakHostPortsTest.Favorites.loading = false }
        }
        noOwner(repository.query(), "account_changed")
        assertFalse(ConfigClient.isReady); assertEquals(2, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(1, StreakHostPortsTest.Favorites.loads); assertEquals(0, StreakHostPortsTest.TemplateService.calls)
        assertFalse(File(home, "toki-streak-v1").exists())
    }

    @Test fun identicalConfigReloadOnLaterSampleIsNotAccountChange88520() = work {
        val field = ConfigClient::class.java.getDeclaredField("store").apply { isAccessible = true }
        val store = field.get(null) as ConfigStore
        StreakHostPortsTest.Favorites.loading = true
        StreakHostPortsTest.Favorites.beforeValue = { sample ->
            if (sample == 2) { store.reloadHost(); StreakHostPortsTest.Favorites.loading = false }
        }
        val view = repository.query()
        assertEquals("ok", view.code); assertNotNull(view.owner); assertEquals("1:77", view.favorites.single().id)
        assertEquals(2, StreakHostPortsTest.Favorites.flowReads); assertEquals(1, StreakHostPortsTest.Favorites.loads)
    }



    @Test fun favoriteBecomingReadyOnLastBoundedSample88523() = work {
        StreakHostPortsTest.Favorites.loading = true
        StreakHostPortsTest.Favorites.beforeValue = { sample ->
            if (sample == 21) StreakHostPortsTest.Favorites.loading = false
        }
        val view = repository.query()
        assertEquals("ok", view.code); assertNotNull(view.owner)
        assertEquals("1:77", view.favorites.single().id)
        assertEquals(21, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(1, StreakHostPortsTest.Favorites.loads)
    }

    @Test fun firstRepositoryOwnerMustInitializeBeforeAnyCacheRead88523() = work {
        StreakHostPortsTest.Favorites.owner = ""
        var checks = 0
        StreakHostPortsTest.Favorites.beforeOwner = {
            assertTrue(Thread.holdsLock(StreakHostPortsTest.Favorites.LIZJ))
            if (++checks == 4) StreakHostPortsTest.Favorites.owner = "11"
        }
        StreakHostPortsTest.Favorites.beforeValue = { assertEquals("11", StreakHostPortsTest.Favorites.owner) }
        val view = repository.query()
        assertEquals("ok", view.code); assertNotNull(view.owner)
        assertEquals("1:77", view.favorites.single().id)
        assertEquals(1, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(1, StreakHostPortsTest.Favorites.loads)
    }

    @Test fun uninitializedRepositoryOwnerCannotReadCacheOrIssueOwner88523() = work {
        StreakHostPortsTest.Favorites.owner = ""
        noOwner(repository.query(), "favorites_unavailable")
        assertEquals(0, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(1, StreakHostPortsTest.Favorites.loads)
        assertEquals(0, StreakHostPortsTest.TemplateService.calls)
        assertFalse(File(home, "toki-streak-v1").exists())
    }

    @Test fun selectWaitsForReadinessButNeverRetriesSelectionOrSends88523() = work {
        val first = repository.query(); assertEquals("ok", first.code)
        StreakHostPortsTest.Favorites.flowReads = 0
        StreakHostPortsTest.Favorites.afterRefresh = { StreakHostPortsTest.Favorites.loading = true }
        StreakHostPortsTest.Favorites.beforeValue = { sample ->
            if (sample == 2) StreakHostPortsTest.Favorites.loading = false
        }
        assertEquals("ok", repository.select("1:77", first.owner!!))
        assertEquals(2, StreakHostPortsTest.Favorites.flowReads)
        assertEquals(2, StreakHostPortsTest.Favorites.loads)
        StreakHostPortsTest.Favorites.afterRefresh = null; StreakHostPortsTest.Favorites.beforeValue = null
        assertEquals("1:77", repository.query().selectedId)
        assertEquals(0, StreakHostPortsTest.SendService.calls)
    }

    @Test fun selectLoadingTimeoutIsNotFavoriteRemovalAndPreservesPreset88523() = work {
        val first = repository.query()
        assertEquals("ok", repository.select("1:77", first.owner!!))
        val state = File(home, "toki-streak-v1/state").readBytes()
        StreakHostPortsTest.Favorites.loading = true; StreakHostPortsTest.Favorites.flowReads = 0
        assertEquals("favorites_unavailable", repository.select("1:77", first.owner!!))
        assertEquals(21, StreakHostPortsTest.Favorites.flowReads)
        assertArrayEquals(state, File(home, "toki-streak-v1/state").readBytes())
        StreakHostPortsTest.Favorites.loading = false; StreakHostPortsTest.Favorites.items.clear()
        assertEquals("favorite_unavailable", repository.select("1:77", first.owner!!))
        assertArrayEquals(state, File(home, "toki-streak-v1/state").readBytes())
    }

    @Test fun ownerChangeDuringSelectWaitRejectsBeforeStorage88523() = work {
        val first = repository.query()
        assertEquals("ok", repository.select("1:77", first.owner!!))
        val state = File(home, "toki-streak-v1/state").readBytes()
        StreakHostPortsTest.Favorites.loading = true; StreakHostPortsTest.Favorites.flowReads = 0
        StreakHostPortsTest.Favorites.beforeValue = { sample ->
            if (sample == 2) { StreakHostPortsTest.Favorites.owner = "33"; StreakHostPortsTest.Favorites.loading = false }
        }
        assertEquals("account_changed", repository.select("1:77", first.owner!!))
        assertEquals(2, StreakHostPortsTest.Favorites.flowReads)
        assertArrayEquals(state, File(home, "toki-streak-v1/state").readBytes())
        assertEquals(0, StreakHostPortsTest.SendService.calls)
    }

}
