package app.genshinteams

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.viewmodel.compose.viewModel
import app.genshinteams.engine.hoyolab.HoyolabClient
import app.genshinteams.engine.hoyolab.WebHttp
import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.update.DataUpdater
import app.genshinteams.engine.update.WebDownload
import app.genshinteams.ui.AppUi
import app.genshinteams.ui.TeamsTheme
import app.genshinteams.ui.downloadedData
import app.genshinteams.ui.forgetLeftoverWebLogin
import app.genshinteams.ui.forgetWebLogin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) forgetLeftoverWebLogin(applicationContext)
        setContent {
            TeamsTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val pack by produceState<Pack?>(null) { value = withContext(Dispatchers.IO) { updater.current() } }
                    pack?.let { AppUi(viewModel { newApp(it) }) }
                }
            }
        }
    }

    /** The activity isn't restarted for these, so the bars need their colors again. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge()
    }

    private val updater by lazy {
        val assets = applicationContext.assets // the updater outlives this activity
        DataUpdater(
            downloadedData(applicationContext), { assets.open("pack.json").use { it.readBytes().decodeToString() } },
            listOf("character", "card", "item").flatMapTo(HashSet()) { folder -> assets.list("art/$folder").orEmpty().map { "$folder/${it.removeSuffix(".webp")}" } },
            WebDownload,
        )
    }

    private fun newApp(pack: Pack) = AppViewModel(
        AccountStore(filesDir), pack, Dispatchers.Default,
        HoyolabClient(WebHttp(USER_AGENT)), SessionStore(noBackupFilesDir, KeystoreVault), Dispatchers.IO, updater::check, { forgetWebLogin(applicationContext) },
    )

    private companion object { const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36" }
}
