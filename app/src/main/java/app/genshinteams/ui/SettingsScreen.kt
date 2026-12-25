package app.genshinteams.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.genshinteams.AppState
import app.genshinteams.AppViewModel
import app.genshinteams.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val RELEASES = "https://github.com/RushiVivek/genshin-teams/releases/latest"

private class Credit(val title: String, val detail: String, val file: String)

private val credits = listOf(
    Credit("Genshin Rater by nate12345678", "Team chemistry and recommended builds, changed to fit this app. Free for noncommercial use.", "genshin-rater-PolyForm-Noncommercial-1.0.0.txt"),
    Credit("Genshin Optimizer by frzyc and contributors", "Character, weapon and artifact data. MIT license.", "genshin-optimizer-MIT.txt"),
    Credit("genshin.py by sadru and contributors", "How to ask HoYoLAB for your characters. MIT license.", "genshin.py-MIT.txt"),
    Credit("genshin_artifact by wormtql and TwiceDrop", "The HoYoLAB login window. MIT license.", "genshin-artifact-MIT.txt"),
    Credit("Sofia Sans by the Sofia Sans Project Authors", "The typeface. SIL Open Font License.", "sofia-sans-OFL.txt"),
)

@Composable
fun SettingsScreen(app: AppViewModel, state: AppState, actions: Actions) =
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 24.dp), Arrangement.spacedBy(12.dp)) {
        LabelledLine("App", BuildConfig.VERSION_NAME)
        LabelledLine("Game data", app.pack.version)
        val links = LocalUriHandler.current
        if (state.data.newApp != null || state.data.tooOld) {
            Quiet("Download the new version and open it to update. Your account and login stay.")
            Button({ links.openUri(RELEASES) }) { Text(state.data.newApp?.let { "Get version $it" } ?: "Get the new version") }
        }
        OutlinedButton(app::checkForData, enabled = !state.data.checking) { Text(if (state.data.checking) "Checking" else "Check for new game data") }
        ScreenTitle("HoYoLAB", Modifier.padding(top = 12.dp))
        val account = state.hoyolab.account
        if (account == null) {
            SyncButton(app, state.hoyolab, actions)
            if (state.hoyolab.unfinished) OutlinedButton(app::logOut) { Text("Log out") }
        } else {
            LabelledLine("Account", account.nickname)
            LabelledLine("Server", account.serverName)
            LabelledLine("UID", account.uid)
            OutlinedButton(app::logOut) { Text("Log out") }
            Quiet("Logging out erases your login from this phone. Your characters and gear stay.")
        }
        ScreenTitle("Your data", Modifier.padding(top = 12.dp))
        Text("Your account stays on this phone. The app itself contacts HoYoverse's servers when you log in or sync, and GitHub for new game data when you open it. Nothing about you or your account is sent to GitHub. HoYoLAB's own pages may load other services. Your login is stored encrypted, sent only to HoYoverse and never backed up. If you use Android's own backup, it may include your characters and gear.", style = MaterialTheme.typography.bodyMedium)
        ScreenTitle("Built with", Modifier.padding(top = 12.dp))
        credits.forEach { credit ->
            Column(Modifier.fillMaxWidth().clickable { actions.open("license:${credit.file}") }.padding(vertical = 6.dp)) {
                Text(credit.title, style = MaterialTheme.typography.titleSmall)
                Quiet(credit.detail)
            }
        }
        Quiet("This is a fan-made app. It isn't made or endorsed by HoYoverse, which owns the character, weapon and artifact pictures.", Modifier.padding(top = 12.dp))
    }

@Composable
fun LicenseScreen(file: String) {
    val assets = LocalContext.current.assets
    val text by produceState("", file) { value = withContext(Dispatchers.IO) { assets.open(file).use { it.readBytes().decodeToString() } } }
    Text(text, Modifier.verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 24.dp), style = MaterialTheme.typography.bodySmall)
}
