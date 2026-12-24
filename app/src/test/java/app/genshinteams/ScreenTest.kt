package app.genshinteams

import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import app.genshinteams.engine.good.exportGood
import app.genshinteams.ui.AppUi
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

    private fun open(withAccount: Boolean, dark: Boolean = false, fontScale: Float = 1f) {
        if (withAccount) AccountStore(folder.root).save(sampleAccount)
        app = AppViewModel(AccountStore(folder.root), realPack, Dispatchers.Default)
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

    @Test fun `a team opens with its gear`() {
        open(withAccount = true)
        picture("teams")
        ui.onAllNodesWithTag("team")[0].performClick()
        waitFor { ui.onAllNodesWithTag("gear").fetchSemanticsNodes().isNotEmpty() }
        picture("team")
        ui.onNodeWithText("Bennett C1", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Show all reasons").performClick()
        ui.onNodeWithText("Bennett C1", substring = true).assertExists()
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("Aim for", substring = true))
        picture("team-gear")
        ui.onNodeWithContentDescription("Back").performClick()
        ui.onAllNodesWithTag("team")[0].assertIsDisplayed()
    }

    @Test fun `a left out character disappears from teams`() {
        open(withAccount = true)
        ui.onNodeWithText("Choose characters").performClick()
        ui.onNode(hasText("Leave out") and hasAnyAncestor(hasTestTag("filter:Bennett"))).performClick()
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

    @Test fun `dark theme`() { open(withAccount = true, dark = true); picture("teams-dark") }

    @Test fun `large text`() { open(withAccount = true, fontScale = 1.8f); picture("teams-large") }
}
