package app.genshinteams.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.genshinteams.BuildConfig
import app.genshinteams.engine.pack.Pack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Credit(val title: String, val detail: String, val file: String)

private val credits = listOf(
    Credit("Genshin Rater by nate12345678", "Team chemistry and recommended builds, changed to fit this app. Free for noncommercial use.", "genshin-rater-PolyForm-Noncommercial-1.0.0.txt"),
    Credit("Genshin Optimizer by frzyc and contributors", "Character, weapon and artifact data. MIT license.", "genshin-optimizer-MIT.txt"),
    Credit("Sofia Sans by the Sofia Sans Project Authors", "The typeface. SIL Open Font License.", "sofia-sans-OFL.txt"),
)

@Composable
fun SettingsScreen(pack: Pack, actions: Actions) =
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 24.dp), Arrangement.spacedBy(12.dp)) {
        LabelledLine("App", BuildConfig.VERSION_NAME)
        LabelledLine("Game data", pack.version)
        ScreenTitle("Your data", Modifier.padding(top = 12.dp))
        Text("Your account stays on this phone. This version can't connect to the internet. If you use Android's own backup, it may include your account.", style = MaterialTheme.typography.bodyMedium)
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
