package app.genshinteams

import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import app.genshinteams.engine.good.exportGood
import app.genshinteams.engine.hoyolab.HoyolabClient
import app.genshinteams.engine.model.Account
import app.genshinteams.engine.pack.*
import app.genshinteams.engine.model.OwnedArtifact
import app.genshinteams.engine.model.OwnedWeapon
import app.genshinteams.engine.model.Slot
import app.genshinteams.ui.AppUi
import app.genshinteams.engine.update.Found
import app.genshinteams.engine.plan.Upgrade
import app.genshinteams.ui.TeamsTheme
import app.genshinteams.ui.teamId
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h740dp-xhdpi")
class ScreenTest {
    @get:Rule(order = 0) val folder = TemporaryFolder()
    @get:Rule(order = 1) val ui = createComposeRule()

    private lateinit var app: AppViewModel
    private val site = FakeHoyolab()
    private val data = FakeData()

    private fun open(withAccount: Boolean, account: Account = sampleAccount, dark: Boolean = false, fontScale: Float = 1f) {
        if (withAccount) AccountStore(folder.root).save(account)
        app = AppViewModel(AccountStore(folder.root), realPack, Dispatchers.Default, HoyolabClient(site), SessionStore(folder.root, PlainVault), Dispatchers.Default, data)
        ui.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TeamsTheme(dark) { AppUi(app) }
            }
        }
        settle()
    }

    /** The wait itself runs on Robolectric's main thread, so results only arrive if it is told to run. */
    private fun waitFor(done: () -> Boolean) = ui.waitUntil(20_000) { shadowOf(Looper.getMainLooper()).idle(); done() }
    private fun settle() = waitFor { app.state.value.let { !it.loading && !it.working && it.pendingImport == null } }

    /** Pictures for a person to look at, in app/build/screens. */
    @OptIn(ExperimentalRoborazziApi::class)
    private fun picture(name: String) = ui.onAllNodes(isRoot()).onLast()
        .captureRoboImage("build/screens/$name.png", RoborazziOptions(taskType = RoborazziTaskType.Record))

    @Test fun `empty account shows how to start`() {
        open(withAccount = false)
        ui.onNodeWithText("Import a scan file").assertIsDisplayed()
        ui.onNodeWithText("Add characters by hand").assertIsDisplayed()
        picture("empty")
        ui.onNodeWithText("Abyss").performClick()
        ui.onNodeWithText("Import a scan file").assertIsDisplayed()
        ui.onNodeWithText("Upgrades").performClick()
        ui.onNodeWithText("Import a scan file").assertIsDisplayed()
    }

    @Test fun `a character can be added by hand`() {
        open(withAccount = false)
        ui.onNodeWithText("Add characters by hand").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("benn")
        ui.onNodeWithText("Bennett").performClick()
        ui.onNodeWithText("C6").performClick()
        picture("edit-character")
        ui.onNodeWithText("Save").performClick()
        settle()
        val saved = app.state.value.account.characters.single()
        Assert.assertEquals("Bennett" to 6, saved.key to saved.constellation)
    }

    @Test fun `the editor shows the account as it is now`() {
        open(withAccount = true)
        ui.onNodeWithText("Account").performClick()
        ui.onNodeWithText("Bennett").performClick()
        ui.onNodeWithText("90").performTextReplacement("70")
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Bennett").performClick()
        ui.onNodeWithText("70").assertDoesNotExist()
        ui.onNodeWithText("90").assertExists()
    }

    @Test fun `adding several characters starts each search fresh`() {
        open(withAccount = false)
        ui.onNodeWithText("Add characters by hand").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("benn")
        ui.onNodeWithText("Bennett").performClick()
        ui.onNodeWithText("Save").performClick()
        settle()
        ui.onNodeWithText("No match", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Aino").assertExists()
    }

    @Test fun `a team opens with its gear`() {
        open(withAccount = true)
        picture("teams")
        ui.onAllNodesWithTag("team")[0].performClick()
        waitFor { ui.onAllNodesWithTag("gear").fetchSemanticsNodes().isNotEmpty() }
        picture("team")
        ui.onNodeWithText("Bennett C1", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Show all reasons").performClick()
        ui.onNodeWithText("Bennett C1", substring = true).assertExists()
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("Aim for", substring = true) and hasAnyAncestor(hasTestTag("gear")))
        picture("team-gear")
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onAllNodesWithTag("team")[0].assertIsDisplayed()
    }

    @Test fun `a left out character disappears from teams`() {
        open(withAccount = true)
        ui.onNodeWithText("Choose characters").performClick()
        ui.onNode(hasText("Skip") and hasAnyAncestor(hasTestTag("filter:Bennett"))).performClick()
        settle()
        picture("filters")
        Assert.assertEquals(setOf("Bennett"), app.state.value.filters.excluded)
        Assert.assertTrue(app.state.value.search!!.teams.none { t -> t.members.any { it.key == "Bennett" } })
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Without Bennett").assertIsDisplayed()
    }

    @Test fun `replacing an account asks first`() {
        open(withAccount = true)
        app.importFile(exportGood(sampleAccount.copy(characters = sampleAccount.characters.take(5))))
        waitFor { app.state.value.pendingImport != null }
        ui.onNodeWithText("Replace your current account?").assertIsDisplayed()
        ui.onNodeWithText("Keep current").performClick()
        Assert.assertEquals(12, app.state.value.account.characters.size)
    }

    @Test fun `other tabs open`() {
        open(withAccount = true)
        ui.onNodeWithText("Abyss").performClick(); picture("abyss")
        ui.onNodeWithText("Upgrades").performClick(); picture("upgrades")
        ui.onNodeWithText("Account").performClick(); picture("account")
        ui.onNodeWithText("Bennett").assertIsDisplayed()
        ui.onNodeWithText("Weapons", substring = true).performClick()
        ui.onNodeWithText("Staff of Homa").assertIsDisplayed()
        ui.onNodeWithText("Settings").performClick(); picture("settings")
        ui.onNodeWithText("Genshin Rater", substring = true).performScrollTo().performClick()
        waitFor { ui.onAllNodesWithText("PolyForm Noncommercial License", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun `upgrades to one team show it once`() {
        open(withAccount = true)
        ui.onNodeWithText("Upgrades").performClick()
        val teams = app.state.value.upgrades!!.filterIsInstance<Upgrade.Build>().filter { it.gain >= 0.5 }.map { teamId(it.team) }
        Assert.assertTrue(teams.size > teams.distinct().size)
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("Farm next"))
        ui.onNode(hasScrollAction()).performScrollToIndex(0)
        ui.onAllNodes(hasTestTag("upgrade:${teams.first()}")).assertCountEquals(1)
    }

    @Test fun `every character, weapon and set has a picture`() {
        val art = java.io.File("src/main/assets/art")
        Assert.assertEquals(emptyList<String>(), realPack.characters.keys.filterNot { art.resolve("character/$it.webp").exists() })
        Assert.assertEquals(emptyList<String>(), realPack.weapons.keys.filterNot { art.resolve("item/$it.webp").exists() })
        Assert.assertEquals(emptyList<String>(), realPack.sets.flatMap { (k, s) -> s.slots.map { "$k-$it" } }.filterNot { art.resolve("item/$it.webp").exists() })
    }

    @Test fun `items newer than the app still show`() {
        val newer = sampleAccount.copy(
            characters = sampleAccount.characters + owned("Futura", 2),
            weapons = sampleAccount.weapons + OwnedWeapon("n", "FutureBlade", 90, 6, 1, "Futura"),
            artifacts = sampleAccount.artifacts + Slot.entries.map { OwnedArtifact("n$it", "FutureSet", it, 20, 5, "critRate_", emptyList(), "Futura") },
        )
        open(withAccount = true, account = newer)
        listOf("Abyss", "Upgrades", "Account").forEach { ui.onNodeWithText(it).performClick() }
        ui.onNode(hasSetTextAction()).performTextInput("Fut")
        ui.onNodeWithText("No team data yet").performClick()
        ui.onNodeWithText("Save").assertExists()
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onNodeWithText("Weapons", substring = true).performClick()
        ui.onNodeWithText("FutureBlade").assertExists()
        ui.onNodeWithText("Teams").performClick()
        ui.onAllNodesWithTag("team")[0].performClick()
        waitFor { ui.onAllNodesWithTag("gear").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tour(prefix: String, dark: Boolean) {
        open(withAccount = true, account = recentAccount, dark = dark)
        picture("$prefix-teams")
        ui.onAllNodesWithTag("team")[0].performClick()
        waitFor { ui.onAllNodesWithTag("gear").fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasScrollAction()).performTouchInput { swipeUp(startY = bottom * 0.8f, endY = bottom * 0.45f, durationMillis = 800) }
        picture("$prefix-gear")
        ui.onNodeWithContentDescription("Back").performClick()
        listOf("Abyss", "Upgrades", "Account").forEach { ui.onNodeWithText(it).performClick(); picture("$prefix-${it.lowercase()}") }
    }

    @Test fun `pictures of a recent account, light`() = tour("light", false)
    @Test fun `pictures of a recent account, dark`() = tour("dark", true)

    @Test fun `large text`() { open(withAccount = true, account = recentAccount, fontScale = 1.8f); picture("teams-large") }

    @Test fun `logging in, syncing and logging out`() {
        open(withAccount = false)
        ui.onNodeWithText("Log in to HoYoLAB").performClick()
        ui.onNodeWithText("Waiting for you to log in").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Back").performClick()
        app.loggedIn(LOGIN)
        waitFor { app.state.value.hoyolab.lastSync != null }
        settle()
        ui.onNodeWithText("Account").performClick()
        ui.onNodeWithText("Tester, synced just now").assertIsDisplayed()
        ui.onNodeWithText("Sync with HoYoLAB").assertIsEnabled()
        picture("account-synced")
        ui.onNodeWithText("Settings").performClick()
        picture("settings-hoyolab")
        ui.onNodeWithText("Log out").performClick()
        ui.onNodeWithText("Log in to HoYoLAB").assertExists()
        Assert.assertEquals(2, app.state.value.account.characters.size)
    }

    @Test fun `the login button waits for a finished login`() {
        open(withAccount = false)
        ui.onNodeWithText("Log in to HoYoLAB").performClick()
        ui.waitForIdle()
        android.webkit.CookieManager.getInstance().run { LOGIN.split("; ").forEach { setCookie("https://www.hoyolab.com/", it) } }
        ui.mainClock.advanceTimeBy(1_000)
        picture("login")
        ui.onNodeWithText("Sync my account").performClick()
        waitFor { app.state.value.hoyolab.lastSync != null }
        settle()
        Assert.assertNull(android.webkit.CookieManager.getInstance().getCookie("https://www.hoyolab.com/")?.takeIf { "ltoken" in it })
    }

    @Test fun `the player picks a game account`() {
        site.accounts = listOf("600000001" to "os_usa", "800000001" to "os_asia")
        open(withAccount = false)
        app.loggedIn(LOGIN)
        waitFor { app.state.value.hoyolab.choices.isNotEmpty() && !app.state.value.hoyolab.syncing }
        picture("choose-account")
        ui.onNodeWithText("UID 800000001", substring = true).performClick()
        waitFor { app.state.value.hoyolab.lastSync != null }
        Assert.assertEquals("800000001", app.state.value.hoyolab.account?.uid)
    }

    @Test fun `a security check offers HoYoLAB's page`() {
        site.code = 1034
        site.failFrom = "character"
        open(withAccount = false)
        app.loggedIn(LOGIN)
        waitFor { app.state.value.hoyolab.needsCheck }
        ui.onNodeWithText("Open the page").performClick()
        site.code = 0
        ui.onNodeWithText("Sync again").performClick()
        waitFor { app.state.value.hoyolab.lastSync != null }
    }

    @Test fun `leaving the login page with the arrow erases its cookies`() {
        open(withAccount = false)
        ui.onNodeWithText("Log in to HoYoLAB").performClick()
        ui.waitForIdle()
        val cookies = android.webkit.CookieManager.getInstance()
        LOGIN.split("; ").forEach { cookies.setCookie("https://www.hoyolab.com/", it) }
        ui.onNodeWithContentDescription("Back").performClick()
        ui.waitForIdle()
        Assert.assertFalse("ltoken" in cookies.getCookie("https://www.hoyolab.com/").orEmpty())
    }

    @Test fun `game data can be checked in Settings`() {
        data.found = Found(null, "99.0.0", false)
        open(withAccount = false)
        waitFor { app.state.value.data.newApp != null }
        ui.onNodeWithText("Settings").performClick()
        ui.onNodeWithText("Get version 99.0.0").assertIsDisplayed()
        data.found = Found(newerPack, null, false)
        ui.onNodeWithText("Check for new game data").performClick()
        waitFor { app.pack.version == "new" }
        ui.onNodeWithText("new").assertIsDisplayed()
        picture("settings-data")
    }
}
