package app.genshinteams.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.genshinteams.AppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

enum class Tab { Teams, Abyss, Upgrades, Account }

/** What a screen can ask for. Places above the tabs are plain text so they survive rotation. */
class Actions(val open: (String) -> Unit, val back: () -> Unit, val importFile: () -> Unit, val exportFile: () -> Unit)

private const val MAX_FILE = 30_000_000

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUi(app: AppViewModel) {
    val state by app.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Teams) }
    var places by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val snackbar = remember { SnackbarHostState() }
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = try {
                withContext(Dispatchers.IO) { resolver.openInputStream(uri)?.use { it.readNBytesUpTo(MAX_FILE) } }
            } catch (e: IOException) { null } catch (e: SecurityException) { null }
            if (text == null) app.say("That file couldn't be opened, or it's too large.") else app.importFile(text)
        }
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val saved = try {
                withContext(Dispatchers.IO) { resolver.openOutputStream(uri, "wt")?.use { it.write(app.exportFile().toByteArray()) } }
            } catch (e: IOException) { null } catch (e: SecurityException) { null }
            app.say(if (saved == null) "The file couldn't be saved there. Try another folder." else "Account exported.")
        }
    }
    fun withPicker(launch: () -> Unit) = try { launch() } catch (e: ActivityNotFoundException) { app.say("This phone has no app for choosing files.") }

    val holder = rememberSaveableStateHolder()
    val actions = Actions(
        open = { places = ArrayList(places + it) },
        back = {
            // A closed place starts fresh next time. Otherwise the editor could show, and save, old values.
            places.lastOrNull()?.let(holder::removeState)
            places = ArrayList(places.dropLast(1))
        },
        importFile = { withPicker { pick.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) } },
        exportFile = { withPicker { create.launch("genshin-account.json") } },
    )
    BackHandler(places.isNotEmpty()) { actions.back() }
    BackHandler(places.isEmpty() && tab != Tab.Teams) { tab = Tab.Teams }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it, withDismissAction = true, duration = SnackbarDuration.Long)
            app.messageShown()
        }
    }

    val place = places.lastOrNull()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(place?.let(::placeTitle) ?: tab.name) },
                navigationIcon = { if (place != null) IconButton(actions.back) { Icon(AppIcons.Back, "Back") } },
                actions = { if (place == null) TextButton({ actions.open("settings") }) { Text("Settings") } },
            )
        },
        bottomBar = {
            if (place == null) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Tab.entries.forEach {
                    NavigationBarItem(
                        tab == it, { tab = it }, label = { TabLabel(it.name) },
                        icon = {
                            Icon(when (it) { Tab.Teams -> AppIcons.Teams; Tab.Abyss -> AppIcons.Abyss; Tab.Upgrades -> AppIcons.Upgrades; Tab.Account -> AppIcons.Account }, null)
                        },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize()) {
            // Keeps its height so the list doesn't jump.
            if (state.working || state.loading || state.hoyolab.syncing) LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp)) else Spacer(Modifier.height(3.dp))
            if (!state.loading) holder.SaveableStateProvider(place ?: tab.name) {
                if (place != null) Place(place, app, state, actions)
                else when (tab) {
                    Tab.Teams -> TeamsScreen(app, state, actions)
                    Tab.Abyss -> AbyssScreen(app, state, actions)
                    Tab.Upgrades -> UpgradesScreen(app, state, actions)
                    Tab.Account -> AccountScreen(app, state, actions)
                }
            }
        }
    }

    HoyolabDialogs(app, state.hoyolab, actions)

    state.pendingSync?.let { incoming ->
        AlertDialog(
            onDismissRequest = app::cancelSync,
            title = { Text("Replace your current account?") },
            text = {
                Text("What's here came from another game account, UID ${state.account.syncedUid}. The one you just synced has " +
                    "${incoming.characters.size} characters. Replacing removes the other account's characters, weapons and artifacts from this app.")
            },
            confirmButton = { TextButton(app::confirmSync) { Text("Replace") } },
            dismissButton = { TextButton(app::cancelSync) { Text("Keep current") } },
        )
    }

    state.pendingImport?.let { incoming ->
        AlertDialog(
            onDismissRequest = app::cancelImport,
            title = { Text("Replace your current account?") },
            text = {
                Text("The file has ${incoming.characters.size} characters, ${incoming.weapons.size} weapons and ${incoming.artifacts.size} artifacts. " +
                    "Anything you added by hand will be replaced.")
            },
            confirmButton = { TextButton(app::confirmImport) { Text("Replace") } },
            dismissButton = { TextButton(app::cancelImport) { Text("Keep current") } },
        )
    }
}

/** Four labels share the width, so they stop growing before they would break. */
@Composable
private fun TabLabel(text: String) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) { Text(text, maxLines = 1) }
}

private fun placeTitle(place: String) = when (place.substringBefore(':')) {
    "filters" -> "Choose characters"; "settings" -> "Settings"; "login" -> "HoYoLAB login"; "security-check" -> "Security check"; "license" -> "License"; "team", "abyss" -> "Team"
    "pick-character" -> "Add a character"; "pick-weapon" -> "Add a weapon"; "character" -> "Character"; else -> "Weapon"
}

@Composable
private fun Place(place: String, app: AppViewModel, state: app.genshinteams.AppState, actions: Actions) {
    val detail = place.substringAfter(':', "")
    when (place.substringBefore(':')) {
        "filters" -> FiltersScreen(app, state)
        "settings" -> SettingsScreen(app, state, actions)
        "login" -> LoginScreen(app, actions)
        "security-check" -> SecurityCheckScreen(app, actions)
        "license" -> LicenseScreen(detail)
        "team" -> TeamScreen(app, state, state.search?.teams?.find { teamId(it) == detail }, null)
        "abyss" -> state.abyss.let { plan ->
            if (detail == "1") TeamScreen(app, state, plan?.first, plan?.firstGear) else TeamScreen(app, state, plan?.second, plan?.secondGear)
        }
        "pick-character" -> PickCharacterScreen(app.pack, state, actions)
        "character" -> EditCharacterScreen(detail, app, state, actions)
        "pick-weapon" -> PickWeaponScreen(app.pack, actions)
        "weapon" -> AddWeaponScreen(detail, app, actions)
    }
}

/** Null when the stream is longer than [limit]. */
private fun java.io.InputStream.readNBytesUpTo(limit: Int): String? {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val n = read(buffer)
        if (n < 0) return out.toString("UTF-8")
        out.write(buffer, 0, n)
        if (out.size() > limit) return null
    }
}
