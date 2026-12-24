package app.genshinteams.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.Message
import android.text.format.DateUtils
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.genshinteams.AppViewModel
import app.genshinteams.HoyolabState
import app.genshinteams.engine.hoyolab.loginCookie
import kotlinx.coroutines.delay
import java.io.File

private const val SITE = "https://www.hoyolab.com/"
private const val LOGIN_PAGE = "https://www.hoyolab.com/home"
private const val BATTLE_CHRONICLE = "https://act.hoyolab.com/app/community-game-records-sea/m.html#/ys"
private const val COOKIE_CHECK_MS = 700L

private fun openMark(context: Context) = File(context.noBackupFilesDir, "hoyolab-page-open")

/** False when Android's WebView is missing or being updated. */
private fun webViewWorks() = try { CookieManager.getInstance(); true } catch (e: RuntimeException) { false }

/** The pages keep cookies outside our encrypted store, so they are erased whenever a page opens or closes. */
fun forgetWebLogin(context: Context) {
    if (!webViewWorks()) return
    CookieManager.getInstance().run { removeAllCookies(null); flush() }
    WebStorage.getInstance().deleteAllData()
    openMark(context).delete()
}

/** For when Android ended the app while a page was open. */
fun forgetLeftoverWebLogin(context: Context) { if (openMark(context).exists()) forgetWebLogin(context) }

/** HoYoLAB's own pages. Login and the security check open pop-ups that report back to the page that opened them. */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled") // HoYoLAB's login needs scripts. Nothing of the app is exposed to them.
class HoyolabPages(context: Context, private val problem: (String?) -> Unit, private val leave: () -> Unit) : FrameLayout(context) {
    // Adapted from HoyolabLoginDialog in TwiceDrop's genshin_artifact (MIT, see licenses).
    private val pages = ArrayList<WebView>()

    fun open(url: String) = add().loadUrl(url)

    private fun add(): WebView {
        val page = WebView(context)
        page.settings.run {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
        }
        page.webViewClient = object : WebViewClient() {
            // Only web pages. Links into other apps would leave the login.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.url.scheme !in setOf("https", "about", "blob")
            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) = problem(null)
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) problem("The page didn't load. Check your connection, then go back and try again.")
            }
        }
        page.webChromeClient = object : WebChromeClient() {
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                (resultMsg.obj as WebView.WebViewTransport).webView = add()
                resultMsg.sendToTarget()
                return true
            }
            override fun onCloseWindow(window: WebView) { if (pages.size > 1) close(window) }
        }
        pages.lastOrNull()?.visibility = View.GONE
        pages += page
        addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        page.requestFocus()
        return page
    }

    private fun close(page: WebView) {
        if (!pages.remove(page)) return
        removeView(page)
        page.stopLoading()
        page.destroy()
        pages.lastOrNull()?.run { visibility = View.VISIBLE; requestFocus() }
    }

    fun back() {
        val top = pages.lastOrNull()
        when {
            top == null -> leave()
            pages.size > 1 -> close(top)
            top.canGoBack() -> top.goBack()
            else -> leave()
        }
    }

    fun closeAll() = pages.toList().asReversed().forEach(::close)
}

@Composable
private fun Pages(url: String, prepare: () -> Unit, leave: () -> Unit, modifier: Modifier) {
    var problem by remember { mutableStateOf<String?>(null) }
    var pages by remember { mutableStateOf<HoyolabPages?>(null) }
    BackHandler { pages?.back() ?: leave() }
    Column(modifier) {
        problem?.let { Text(it, Modifier.padding(16.dp, 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        AndroidView(
            factory = { context ->
                forgetWebLogin(context)
                openMark(context).createNewFile()
                prepare()
                HoyolabPages(context, { problem = it }, leave).also { it.open(url); pages = it } },
            modifier = Modifier.weight(1f).fillMaxWidth(), onRelease = { it.closeAll(); forgetWebLogin(it.context) },
        )
    }
}

@Composable
private fun NoWebView() = Text(
    "This page needs Android System WebView. Install or update it in the Play Store, then try again.",
    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
)

@Composable
fun LoginScreen(app: AppViewModel, actions: Actions) = Column(Modifier.fillMaxSize()) {
    if (!remember { webViewWorks() }) return@Column NoWebView()
    var cookie by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            cookie = loginCookie(CookieManager.getInstance().getCookie(SITE))
            delay(COOKIE_CHECK_MS)
        }
    }
    Quiet(
        "This is HoYoLAB's own page. Log in with your email or username. Google's button may not work here. This app doesn't read your password.",
        Modifier.padding(16.dp, 4.dp, 16.dp, 8.dp),
    )
    Pages(LOGIN_PAGE, {}, actions.back, Modifier.weight(1f))
    Button(
        {
            cookie?.let { app.loggedIn(it) }
            actions.back()
        },
        Modifier.fillMaxWidth().padding(16.dp, 12.dp).heightIn(min = 52.dp), enabled = cookie != null,
    ) { Text(if (cookie == null) "Waiting for you to log in" else "Sync my account") }
}

@Composable
fun SecurityCheckScreen(app: AppViewModel, actions: Actions) = Column(Modifier.fillMaxSize()) {
    if (!remember { webViewWorks() }) return@Column NoWebView()
    Quiet("Complete the check if HoYoLAB shows one. If it doesn't, open your Battle Chronicle in the HoYoLAB app instead.", Modifier.padding(16.dp, 4.dp, 16.dp, 8.dp))
    Pages(
        BATTLE_CHRONICLE,
        {
            val cookies = CookieManager.getInstance()
            app.loginForCheck()?.split("; ")?.forEach { cookies.setCookie(SITE, "$it; Domain=.hoyolab.com; Path=/; Secure" + if (it.startsWith("ltoken")) "; HttpOnly" else "") }
        },
        actions.back, Modifier.weight(1f),
    )
    Button({ actions.back(); app.sync() }, Modifier.fillMaxWidth().padding(16.dp, 12.dp).heightIn(min = 52.dp)) { Text("Sync again") }
}

/** Log in or Sync, whichever comes next. */
@Composable
fun SyncButton(app: AppViewModel, hoyolab: HoyolabState, actions: Actions, modifier: Modifier = Modifier) =
    Button({ if (hoyolab.account == null && !hoyolab.unfinished) actions.open("login") else app.sync() }, modifier, enabled = !hoyolab.syncing) {
        Text(if (hoyolab.syncing) "Syncing" else if (hoyolab.unfinished) "Try again" else if (hoyolab.account == null) "Log in to HoYoLAB" else "Sync with HoYoLAB")
    }

fun syncStatus(hoyolab: HoyolabState): String? = if (hoyolab.unfinished) "Logged in, but your game account couldn't be loaded" else hoyolab.account?.let { account ->
    val last = hoyolab.lastSync
    val now = System.currentTimeMillis()
    val time = when {
        last == null -> "not synced yet"
        now - last < DateUtils.MINUTE_IN_MILLIS -> "synced just now"
        else -> "synced " + DateUtils.getRelativeTimeSpanString(last, now, DateUtils.MINUTE_IN_MILLIS).toString().replaceFirstChar(Char::lowercase)
    }
    "${account.nickname}, $time"
}

@Composable
fun HoyolabDialogs(app: AppViewModel, hoyolab: HoyolabState, actions: Actions) {
    if (hoyolab.choices.isNotEmpty() && !hoyolab.syncing) AlertDialog(
        onDismissRequest = app::logOut,
        title = { Text("Which account?") },
        text = {
            Column {
                hoyolab.choices.forEach { choice ->
                    TextButton({ app.chooseGameAccount(choice) }, Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                            Text(choice.nickname, style = MaterialTheme.typography.titleSmall)
                            Quiet("${choice.serverName}, level ${choice.level}, UID ${choice.uid}")
                        }
                    }
                }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(app::logOut) { Text("Cancel") } },
    )
    if (hoyolab.needsCheck) AlertDialog(
        onDismissRequest = app::checkDismissed,
        title = { Text("HoYoLAB wants a security check") },
        text = { Text("Open its page, complete the check, then sync again. Your account here hasn't changed.") },
        confirmButton = { TextButton({ app.checkDismissed(); actions.open("security-check") }) { Text("Open the page") } },
        dismissButton = { TextButton(app::checkDismissed) { Text("Not now") } },
    )
}
