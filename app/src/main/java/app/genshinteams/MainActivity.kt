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
import app.genshinteams.engine.pack.PackResult
import app.genshinteams.engine.pack.loadPack
import app.genshinteams.ui.AppUi
import app.genshinteams.ui.TeamsTheme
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
                    val pack by produceState<Pack?>(null) { value = withContext(Dispatchers.IO) { shippedPack() } }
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

    private fun newApp(pack: Pack) = AppViewModel(
        AccountStore(filesDir), pack, Dispatchers.Default,
        HoyolabClient(WebHttp(USER_AGENT), pack), SessionStore(noBackupFilesDir, KeystoreVault), Dispatchers.IO, { forgetWebLogin(applicationContext) },
    )

    private companion object { const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Mobile Safari/537.36" }

    private fun shippedPack(): Pack {
        val text = assets.open("pack.json").use { it.readBytes().decodeToString() }
        return when (val result = loadPack(text)) {
            is PackResult.Ok -> result.pack
            is PackResult.Bad -> error("The pack in this build is broken: ${result.problems.take(3)}") // RealPackTest guards this
        }
    }
}
