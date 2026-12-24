package app.genshinteams

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import app.genshinteams.engine.good.exportGood
import app.genshinteams.ui.AppUi
import app.genshinteams.ui.TeamsTheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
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

    private fun settle() = ui.waitUntil(20_000) { app.state.value.let { !it.loading && !it.working && it.pendingImport == null } }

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
        ui.waitUntil(10_000) { ui.onAllNodesWithTag("gear").fetchSemanticsNodes().isNotEmpty() }
        picture("team")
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
        ui.waitUntil(5_000) { app.state.value.pendingImport != null }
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
        ui.onNodeWithText("The Catch").assertIsDisplayed()
        ui.onNodeWithContentDescription("Settings").performClick(); picture("settings")
        ui.onNodeWithText("Genshin Rater", substring = true).performScrollTo().performClick()
        ui.onNodeWithText("Noncommercial", substring = true).assertExists()
    }

    @Test fun `dark theme`() { open(withAccount = true, dark = true); picture("teams-dark") }

    @Test fun `large text`() { open(withAccount = true, fontScale = 1.8f); picture("teams-large") }
}
