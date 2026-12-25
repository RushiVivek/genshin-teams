package app.genshinteams

import app.genshinteams.engine.good.*
import app.genshinteams.engine.hoyolab.*
import app.genshinteams.engine.model.*
import app.genshinteams.engine.score.Filters
import app.genshinteams.engine.update.Found
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelTest {
    @get:Rule val folder = TemporaryFolder()
    private val scheduler = TestCoroutineScheduler()
    private val dispatcher = StandardTestDispatcher(scheduler)

    @Before fun before() = Dispatchers.setMain(dispatcher)
    @After fun after() = Dispatchers.resetMain()

    private val site = FakeHoyolab()
    private fun newApp(on: CoroutineDispatcher = dispatcher) =
        AppViewModel(AccountStore(folder.root), realPack, on, HoyolabClient(site), SessionStore(folder.root, PlainVault), on, data)
    private val data = FakeData()
    private fun start() = newApp().also { settle() }
    private fun settle() = scheduler.advanceUntilIdle()
    private val AppViewModel.now get() = state.value

    @Test fun `bad import keeps the old account and shows the message`() {
        val app = start()
        app.upsertCharacter(owned("Bennett", 3)); settle()
        app.importFile("{\"format\":\"GOOD\", \"char"); settle()
        assertEquals(listOf("Bennett"), app.now.account.characters.map { it.key })
        assertNull(app.now.pendingImport)
        assertEquals("This file is damaged or incomplete.", app.now.message)
    }

    @Test fun `first import needs no question`() {
        val app = start()
        app.importFile(exportGood(sampleAccount)); settle()
        assertEquals(12, app.now.account.characters.size)
        assertTrue(app.now.search!!.teams.isNotEmpty())
        assertNotNull(app.now.abyss)
        assertTrue(app.now.upgrades!!.isNotEmpty())
        assertFalse(app.now.working)
    }

    @Test fun `importing over an account asks first`() {
        val app = start()
        app.upsertCharacter(owned("Qiqi")); settle()
        app.importFile(exportGood(sampleAccount)); settle()
        assertEquals(1, app.now.account.characters.size)
        app.cancelImport()
        assertNull(app.now.pendingImport)

        app.importFile(exportGood(sampleAccount)); settle()
        app.confirmImport(); settle()
        assertEquals(12, app.now.account.characters.size)
        assertNull(app.now.pendingImport)
    }

    @Test fun `a file opened while the saved account loads still asks first`() {
        start().run { upsertCharacter(owned("Qiqi")); settle() }
        // Holds back the first job, which is loading the account.
        var held: Runnable? = null
        val slow = object : CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
                if (held == null) held = block else dispatcher.dispatch(context, block)
            }
        }
        val app = newApp(slow)
        scheduler.runCurrent()
        app.importFile(exportGood(sampleAccount)); settle()
        held!!.run(); settle()
        assertEquals(listOf("Qiqi"), app.now.account.characters.map { it.key })
        assertNotNull(app.now.pendingImport)
    }

    @Test fun `items newer than our data are reported`() {
        val app = start()
        app.importFile(exportGood(sampleAccount.copy(characters = sampleAccount.characters + owned("Futura")))); settle()
        assertTrue(app.now.message!!, "1 item" in app.now.message!!)
    }

    @Test fun `hand edits survive a restart`() {
        val app = start()
        app.upsertCharacter(owned("Bennett", 0)); app.upsertCharacter(owned("Bennett", 6)); app.upsertCharacter(owned("Amber"))
        app.removeCharacter("Amber"); app.addWeapon("AquilaFavonia", 80, 2)
        app.setFilters(Filters(excluded = setOf("Bennett"))); settle()

        val again = start()
        assertEquals(6, again.now.account.characters.single().constellation)
        assertEquals("AquilaFavonia" to 2, again.now.account.weapons.single().let { it.key to it.refinement })
        assertEquals(setOf("Bennett"), again.now.filters.excluded)
        again.removeWeapon(again.now.account.weapons.single().id); settle()
        assertEquals(0, start().now.account.weapons.size)
    }

    @Test fun `removing a character frees their gear and their lock`() {
        val app = start()
        app.importFile(exportGood(sampleAccount)); app.setFilters(Filters(locked = setOf("Bennett"))); settle()
        app.removeCharacter("Bennett"); settle()
        assertTrue(app.now.account.weapons.any { it.key == "SkywardBlade" && it.location == null })
        assertTrue(app.now.account.artifacts.none { it.location == "Bennett" })
        assertEquals(10, app.now.account.weapons.size)
        assertEquals(emptySet<String>(), app.now.filters.locked)
        assertTrue(app.now.search!!.teams.isNotEmpty())
    }

    @Test fun `new results replace old ones when edits come quickly`() {
        val app = start()
        app.importFile(exportGood(sampleAccount)); settle()
        repeat(3) { app.setFilters(Filters(excluded = sampleAccount.characters.take(it).map { c -> c.key }.toSet())); scheduler.runCurrent() }
        settle()
        val shown = app.now.search!!.teams.flatMap { it.members }.map { it.key }
        assertTrue("Bennett" !in shown && "Xiangling" !in shown && "Xingqiu" in shown)
        assertFalse(app.now.working)
    }

    @Test fun `export can be imported again`() {
        val app = start()
        app.importFile(exportGood(sampleAccount)); settle()
        val account = (importGood(app.exportFile(), realPack) as ImportResult.Ok).account
        assertEquals(app.now.account, account)
    }

    @Test fun `a damaged save says so`() {
        AccountStore(folder.root).save(sampleAccount)
        folder.root.listFiles()!!.single().writeText("{")
        assertTrue("damaged" in start().now.message!!)
    }

    @Test fun `logging in syncs the account and is remembered`() {
        val app = start()
        app.loggedIn(LOGIN); settle()
        assertEquals("Tester", app.now.hoyolab.account?.nickname)
        assertEquals(setOf("Bennett", "Odette"), app.now.account.characters.map { it.key }.toSet())
        assertEquals("Synced 2 characters.", app.now.message)
        assertNotNull(app.now.hoyolab.lastSync)
        assertFalse(app.now.hoyolab.syncing)

        val again = start()
        assertEquals("Tester", again.now.hoyolab.account?.nickname)
        site.constellation = 6
        again.sync(); settle()
        assertEquals(6, again.now.account.characters.first { it.key == "Bennett" }.constellation)
    }

    @Test fun `several game accounts let the player choose`() {
        site.accounts = listOf("600000001" to "os_usa", "800000001" to "os_asia")
        val app = start()
        app.loggedIn(LOGIN); settle()
        assertEquals(2, app.now.hoyolab.choices.size)
        assertTrue(app.now.account.characters.isEmpty())
        app.chooseGameAccount(app.now.hoyolab.choices[1]); settle()
        assertEquals("800000001", app.now.hoyolab.account?.uid)
        assertEquals(2, app.now.account.characters.size)
        assertTrue(site.bodies.last { "character_ids" in it }.contains("os_asia"))
    }

    @Test fun `not choosing a game account logs out`() {
        site.accounts = listOf("600000001" to "os_usa", "800000001" to "os_asia")
        val app = start()
        app.loggedIn(LOGIN); settle()
        app.logOut(); settle()
        assertEquals(HoyolabState(), app.now.hoyolab)
        assertNull(start().now.hoyolab.account)
    }

    @Test fun `an expired login asks to log in again and keeps the account`() {
        val app = start()
        app.loggedIn(LOGIN); settle()
        site.code = -100
        app.sync(); settle()
        assertEquals(2, app.now.account.characters.size)
        assertTrue(app.now.message!!, "Log in again" in app.now.message!!)
        assertNull(app.now.hoyolab.account)
        assertNull(start().now.hoyolab.account)
    }

    @Test fun `being offline keeps the login`() {
        val app = start()
        app.loggedIn(LOGIN); settle()
        site.offline = true
        app.sync(); settle()
        assertTrue(app.now.message!!, "connection" in app.now.message!!)
        assertNotNull(app.now.hoyolab.account)
        assertFalse(app.now.hoyolab.syncing)
    }

    @Test fun `a failed first sync keeps the login so it can be tried again`() {
        site.code = 1034
        site.failFrom = "character"
        val app = start()
        app.loggedIn(LOGIN); settle()
        assertEquals("Tester", app.now.hoyolab.account?.nickname)
        assertTrue(app.now.hoyolab.needsCheck)
        site.code = 0
        app.sync(); settle()
        assertFalse(app.now.hoyolab.needsCheck)
        assertEquals(2, app.now.account.characters.size)
    }

    @Test fun `logging out erases the login and keeps the account`() {
        val app = start()
        app.loggedIn(LOGIN); settle()
        app.logOut(); settle()
        assertNull(app.now.hoyolab.account)
        assertEquals(2, app.now.account.characters.size)
        assertTrue(folder.root.listFiles()!!.none { "ltoken" in it.readText() })
    }

    @Test fun `a login that finishes after logging out is dropped`() {
        val app = start()
        site.during = { if ("detail" in it) app.logOut() }
        app.loggedIn(LOGIN); settle()
        assertNull(app.now.hoyolab.account)
        assertTrue(app.now.account.characters.isEmpty())
    }

    @Test fun `a sync keeps edits made while it ran`() {
        val app = start()
        app.loggedIn(LOGIN); settle()
        app.sync(); app.upsertCharacter(owned("Xingqiu", 6)); settle()
        assertEquals(setOf("Bennett", "Odette", "Xingqiu"), app.now.account.characters.map { it.key }.toSet())
    }

    @Test fun `an unreadable saved login means logged out`() {
        val app = start()
        app.loggedIn(LOGIN); settle()
        val broken = object : Vault { override fun lock(data: ByteArray) = data; override fun unlock(data: ByteArray): ByteArray = throw java.security.GeneralSecurityException("no key") }
        assertNull(SessionStore(folder.root, broken).load())
    }

    @Test fun `an old request that fails late cannot end a newer login`() {
        val app = start()
        app.loggedIn(LOGIN); settle()
        // Like a real request, this one can't be interrupted: it fails after the logout and the new login.
        site.during = { site.during = {}; site.code = -100; app.logOut(); app.loggedIn(LOGIN) }
        site.after = { site.code = 0; site.after = {} }
        app.sync(); settle()
        assertNotNull(app.now.hoyolab.account)
        assertFalse(app.now.hoyolab.syncing)
        assertEquals("Synced 2 characters.", app.now.message)
        assertNotNull(start().now.hoyolab.account)
    }

    @Test fun `syncing another game account asks before replacing`() {
        val app = start()
        app.loggedIn(LOGIN); settle()
        app.upsertCharacter(owned("Xingqiu")); settle()
        app.logOut(); settle()
        site.accounts = listOf("600000001" to "os_usa")
        app.loggedIn(LOGIN); settle()
        assertNotNull(app.now.pendingSync)
        assertEquals(3, app.now.account.characters.size)
        app.cancelSync(); settle()
        assertEquals(3, app.now.account.characters.size)
        app.sync(); settle()
        app.confirmSync(); settle()
        assertEquals(setOf("Bennett", "Odette"), app.now.account.characters.map { it.key }.toSet())
        assertNotNull(app.now.hoyolab.lastSync)
        app.sync(); settle()
        assertNull(app.now.pendingSync)
    }

    @Test fun `a login whose accounts could not be read can be tried again`() {
        site.offline = true
        val app = start()
        app.loggedIn(LOGIN); settle()
        assertTrue(app.now.hoyolab.unfinished)
        site.offline = false
        app.sync(); settle()
        assertEquals("Tester", app.now.hoyolab.account?.nickname)
        assertFalse(app.now.hoyolab.unfinished)
        assertEquals(2, app.now.account.characters.size)
    }

    @Test fun `newer game data is used right away`() {
        AccountStore(folder.root).save(Account(listOf(owned("Danica"), owned("Bennett"))))
        data.found = Found(newerPack, "0.0.1", false)
        val app = start()
        assertEquals("new", app.pack.version)
        assertEquals("New game data: Danica added.", app.now.message)
        assertEquals(DataState(), app.now.data)
        assertFalse(app.now.working)
        assertEquals(emptyList<String>(), app.now.search!!.noTeamData)
        assertEquals(realPack.version, data.asked.single())
    }

    @Test fun `opening the app offline says nothing, asking by hand does`() {
        data.found = null
        val app = start()
        assertNull(app.now.message)
        app.checkForData(); settle()
        assertEquals("Couldn't get new game data. Check your connection, or try again later.", app.now.message)
        assertFalse(app.now.data.checking)
        data.found = Found(null, null, false)
        app.checkForData(); settle()
        assertEquals("You have the newest game data.", app.now.message)
    }

    @Test fun `a newer app is offered`() {
        data.found = Found(null, "99.0.0", false)
        assertEquals(DataState(newApp = "99.0.0"), start().now.data)
        data.found = Found(null, null, true)
        val app = start()
        assertTrue(app.now.data.tooOld)
        assertTrue(app.now.message!!, "Update the app" in app.now.message!!)
    }

    @Test fun `new game data does not disturb a running sync`() {
        val app = start()
        app.loggedIn(LOGIN); settle()
        data.found = Found(newerPack, null, false)
        site.during = { site.during = {}; app.checkForData() }
        app.sync(); settle()
        assertEquals("new", app.pack.version)
        assertEquals(2, app.now.account.characters.size)
        assertFalse(app.now.hoyolab.syncing)
    }

    @Test fun `a slow data check does not hold up syncing or importing`() {
        // The first job sent to the network is the check on opening. It never finishes.
        var held: Runnable? = null
        val network = object : CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
                if (held == null) held = block else dispatcher.dispatch(context, block)
            }
        }
        val app = AppViewModel(AccountStore(folder.root), realPack, dispatcher, HoyolabClient(site), SessionStore(folder.root, PlainVault), network, data)
        settle()
        assertTrue(app.now.data.checking)
        app.importFile(exportGood(sampleAccount)); settle()
        assertEquals(12, app.now.account.characters.size)
        app.loggedIn(LOGIN); settle()
        assertNotNull(app.now.hoyolab.lastSync)
    }

    @Test fun `teams with a character the new data lacks are dropped at once`() {
        AccountStore(folder.root).save(sampleAccount)
        data.found = null
        val app = start()
        assertTrue(app.now.search!!.teams.any { t -> t.members.any { it.key == "Bennett" } })
        data.found = Found(realPack.copy(version = "less", builds = realPack.builds - "Bennett"), null, false)
        var steps = 0
        val shown = mutableListOf<Boolean>()
        val watching = CoroutineScope(UnconfinedTestDispatcher(scheduler)).launch {
            app.state.collect { now ->
                if (app.pack.version != "less") return@collect
                steps++
                val teams = now.search?.teams.orEmpty() + listOfNotNull(now.abyss?.first, now.abyss?.second)
                shown += teams.any { t -> t.members.any { it.key == "Bennett" } }
            }
        }
        app.checkForData(); settle()
        watching.cancel()
        assertTrue(steps > 1)
        assertFalse(true in shown)
        assertNotNull(app.now.abyss)
    }

    @Test fun `an important message is not replaced by the data update`() {
        java.io.File(folder.root, "account.json").writeText("{")
        data.found = Found(newerPack, null, false)
        val app = start()
        assertEquals("new", app.pack.version)
        assertTrue(app.now.message!!, "damaged" in app.now.message!!)
    }
}
