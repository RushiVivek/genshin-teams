package app.genshinteams.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.genshinteams.AppState
import app.genshinteams.AppViewModel
import app.genshinteams.ascensionFor
import app.genshinteams.engine.model.OwnedCharacter
import app.genshinteams.engine.model.OwnedWeapon
import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.pack.hasTeamData

private const val MAX_LEVEL = 100

@Composable
fun AccountScreen(app: AppViewModel, state: AppState, actions: Actions) {
    val pack = app.pack
    var search by rememberSaveable { mutableStateOf("") }
    var weapons by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<OwnedWeapon?>(null) }
    val account = state.account
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp)) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(actions.importFile) { Text("Import a scan file") }
                if (account.characters.isNotEmpty() || account.weapons.isNotEmpty()) OutlinedButton(actions.exportFile) { Text("Export") }
            }
            Quiet("${account.artifacts.size} artifacts. They come from scan files.", Modifier.padding(vertical = 4.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                SegmentedButton(!weapons, { weapons = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Characters ${account.characters.size}") }
                SegmentedButton(weapons, { weapons = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Weapons ${account.weapons.size}") }
            }
            SearchField(search) { search = it }
            TextButton({ actions.open(if (weapons) "pick-weapon" else "pick-character") }) { Text(if (weapons) "Add a weapon" else "Add a character") }
        }
        if (weapons) items(
            account.weapons.filter { pack.weaponName(it.key).contains(search.trim(), true) }
                .sortedWith(compareByDescending<OwnedWeapon> { pack.weapons[it.key]?.rarity ?: 0 }.thenBy { pack.weaponName(it.key) }),
            key = { it.id },
        ) { w ->
            Entry(pack.weaponName(w.key), "Level ${w.level}, R${w.refinement}" + (w.location?.let { ", used by ${pack.characterName(it)}" } ?: ""), null) { removing = w }
        } else items(
            account.characters.filter { pack.characterName(it.key).contains(search.trim(), true) }.sortedBy { pack.characterName(it.key) },
            key = { it.key },
        ) { c ->
            val note = if (pack.hasTeamData(c.key)) "" else ", no team data yet"
            Entry(pack.characterName(c.key), "Level ${c.level}, C${c.constellation}$note", pack.characters[c.key]?.element) { actions.open("character:${c.key}") }
        }
    }
    removing?.let { w -> RemoveDialog(pack.weaponName(w.key), "It will no longer be used in suggestions.", { removing = null }) { app.removeWeapon(w.id) } }
}

@Composable
private fun SearchField(value: String, change: (String) -> Unit) =
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text("Search") }, singleLine = true)

@Composable
private fun Entry(title: String, detail: String, element: String?, open: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = open).heightIn(min = 56.dp).padding(vertical = 6.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    if (element != null) Box(Modifier.size(6.dp, 36.dp).clip(RoundedCornerShape(3.dp)).background(elementColor(element)))
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Quiet(detail)
    }
}

private fun LazyListScope.searchHeader(search: String, change: (String) -> Unit) = item { SearchField(search, change); Spacer(Modifier.height(8.dp)) }

@Composable
fun PickCharacterScreen(pack: Pack, state: AppState, actions: Actions) {
    var search by rememberSaveable { mutableStateOf("") }
    val have = state.account.characters.map { it.key }.toSet()
    val choices = pack.characters.filter { (key, info) -> key !in have && info.name.contains(search.trim(), true) }.entries.sortedBy { it.value.name }
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp)) {
        searchHeader(search) { search = it }
        if (choices.isEmpty()) item { Quiet("No match. You may already have this character on the Account tab.") }
        items(choices, key = { it.key }) { (key, info) ->
            Entry(info.name, "${info.rarity}-star ${info.element.replaceFirstChar(Char::uppercase)}, ${info.weaponType}", info.element) { actions.open("character:$key") }
        }
    }
}

@Composable
fun PickWeaponScreen(pack: Pack, actions: Actions) {
    var search by rememberSaveable { mutableStateOf("") }
    val choices = pack.weapons.filter { it.value.name.contains(search.trim(), true) }.entries.sortedWith(compareBy({ -it.value.rarity }, { it.value.name }))
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp)) {
        searchHeader(search) { search = it }
        if (choices.isEmpty()) item { Quiet("No weapon has that name.") }
        items(choices, key = { it.key }) { (key, info) -> Entry(info.name, "${info.rarity}-star ${info.weaponType}", null) { actions.open("weapon:$key") } }
    }
}

/** Digits only, so half-typed numbers are fine until saving. */
@Composable
private fun NumberField(label: String, value: String, max: Int, modifier: Modifier = Modifier, change: (String) -> Unit) {
    val bad = value.toIntOrNull()?.let { it !in 1..max } ?: true
    OutlinedTextField(
        value, { change(it.filter(Char::isDigit).take(3)) }, modifier, label = { Text(label) }, singleLine = true, isError = bad,
        supportingText = { if (bad) Text("1 to $max") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

private fun inRange(value: String, max: Int) = value.toIntOrNull()?.takeIf { it in 1..max }

@Composable
private fun ChoiceChips(labels: List<String>, chosen: Int, choose: (Int) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    labels.forEachIndexed { i, label -> FilterChip(chosen == i, { choose(i) }, { Text(label) }) }
}

@Composable
fun EditCharacterScreen(key: String, app: AppViewModel, state: AppState, actions: Actions) {
    val owned = state.account.characters.find { it.key == key }
    val info = app.pack.characters[key]
    var level by rememberSaveable { mutableStateOf("${owned?.level ?: 90}") }
    var constellation by rememberSaveable { mutableIntStateOf(owned?.constellation ?: 0) }
    var talents by rememberSaveable { mutableStateOf(arrayListOf("${owned?.auto ?: 6}", "${owned?.skill ?: 6}", "${owned?.burst ?: 6}")) }
    val numbers = talents.map { inRange(it, 15) }
    val chosenLevel = inRange(level, MAX_LEVEL)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 24.dp), Arrangement.spacedBy(12.dp)) {
        Text(
            app.pack.characterName(key), Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(elementColor(info?.element.orEmpty())).padding(12.dp),
            color = Color.White, style = MaterialTheme.typography.titleLarge,
        )
        NumberField("Level", level, MAX_LEVEL, Modifier.fillMaxWidth()) { level = it }
        Column {
            Text("Constellation", style = MaterialTheme.typography.titleSmall)
            ChoiceChips((0..6).map { "C$it" }, constellation) { constellation = it }
        }
        Text("Talent levels", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Normal", "Skill", "Burst").forEachIndexed { i, label ->
                NumberField(label, talents[i], 15, Modifier.weight(1f)) { talents = ArrayList(talents).apply { set(i, it) } }
            }
        }
        Button(
            {
                val old = owned?.takeIf { it.level == chosenLevel }
                app.upsertCharacter(OwnedCharacter(key, chosenLevel!!, constellation, old?.ascension ?: ascensionFor(chosenLevel), numbers[0]!!, numbers[1]!!, numbers[2]!!))
                actions.back()
            },
            Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = chosenLevel != null && numbers.none { it == null },
        ) { Text("Save") }
        if (owned != null) RemoveButton(app.pack.characterName(key), "Their weapon and artifacts stay in your account.") { app.removeCharacter(key); actions.back() }
    }
}

@Composable
private fun RemoveButton(name: String, detail: String, remove: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    TextButton({ asking = true }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Remove $name") }
    if (asking) RemoveDialog(name, detail, { asking = false }, remove)
}

@Composable
private fun RemoveDialog(name: String, detail: String, close: () -> Unit, remove: () -> Unit) = AlertDialog(
    onDismissRequest = close, title = { Text("Remove $name?") }, text = { Text(detail) },
    confirmButton = { TextButton({ close(); remove() }) { Text("Remove") } }, dismissButton = { TextButton(close) { Text("Keep") } },
)

@Composable
fun AddWeaponScreen(key: String, app: AppViewModel, actions: Actions) {
    var level by rememberSaveable { mutableStateOf("90") }
    var refinement by rememberSaveable { mutableIntStateOf(1) }
    val chosen = inRange(level, 90)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp, 4.dp, 16.dp, 24.dp), Arrangement.spacedBy(12.dp)) {
        ScreenTitle(app.pack.weaponName(key))
        NumberField("Level", level, 90, Modifier.fillMaxWidth()) { level = it }
        Column {
            Text("Refinement", style = MaterialTheme.typography.titleSmall)
            ChoiceChips((1..5).map { "R$it" }, refinement - 1) { refinement = it + 1 }
        }
        Button({ app.addWeapon(key, chosen!!, refinement); app.say("Added ${app.pack.weaponName(key)}."); actions.back() }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = chosen != null) { Text("Add") }
    }
}
