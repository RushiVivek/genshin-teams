package app.genshinteams

import app.genshinteams.engine.good.*
import app.genshinteams.engine.model.*
import app.genshinteams.engine.score.Filters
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

    private fun start() = AppViewModel(AccountStore(folder.root), realPack, dispatcher).also { settle() }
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
        val app = AppViewModel(AccountStore(folder.root), realPack, slow)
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
}
