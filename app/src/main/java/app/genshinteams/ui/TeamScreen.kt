package app.genshinteams.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.genshinteams.AppState
import app.genshinteams.AppViewModel
import app.genshinteams.engine.gear.GearPlan
import app.genshinteams.engine.gear.MemberGear
import app.genshinteams.engine.model.Slot
import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.score.Team
import kotlin.math.roundToInt

/** [planned] is given for Abyss, where the gear depends on the other half. */
@Composable
fun TeamScreen(app: AppViewModel, state: AppState, team: Team?, planned: GearPlan?) {
    if (team == null) {
        if (!state.working) Quiet("This team is no longer in your results. Go back to see the new ones.", Modifier.padding(16.dp))
        return
    }
    val gear by produceState(planned, team, planned, state.account, app.pack) { value = planned ?: app.gearFor(team, state.account) }
    var all by rememberSaveable { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        item { PartyStrip(team.members, app.pack) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("${team.score.roundToInt()}", style = MaterialTheme.typography.displaySmall)
                Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                    team.reasons.take(if (all) Int.MAX_VALUE else SHORT_REASONS).forEachIndexed { i, reason ->
                        Text(reason, style = if (i == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
                    }
                    team.warnings.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                    if (!all && team.reasons.size > SHORT_REASONS) TextButton({ all = true }, contentPadding = PaddingValues()) { Text("Show all reasons") }
                    if (all)
                    Quiet("The score out of 100 weighs teamwork, constellations and how built everyone is. It isn't a damage number.")
                }
            }
        }
        if (gear == null) item { Quiet("Choosing weapons and artifacts…") }
        gear?.let { plan ->
            items(plan.notes) { Quiet("$it.") }
            items(plan.members, key = { it.key }) { MemberGearCard(it, app.pack, state) }
        }
    }
}

@Composable
private fun MemberGearCard(gear: MemberGear, pack: Pack, state: AppState) {
    val build = pack.builds[gear.key]?.find { it.name == gear.buildName }
    val pieces = gear.artifacts.pieces
    Column(Modifier.fillMaxWidth().testTag("gear").clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
        // "(R)" only marks the author's recommended build.
        CharacterBanner(gear.key, pack, build?.label?.removePrefix("(R)")?.trim()?.ifEmpty { null })
        Column(Modifier.padding(12.dp), Arrangement.spacedBy(12.dp)) {
            WeaponRow(gear, pack)
            if (state.account.artifacts.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Slot.entries.forEach { ArtifactTile(it, gear, pack, Modifier.weight(1f)) } }
                if (gear.artifacts.activeSets.isNotEmpty()) Text(gear.artifacts.activeSets.joinToString(", "), style = MaterialTheme.typography.titleSmall)
            }
            // Pieces from the same person go on one line.
            Slot.entries.mapNotNull { slot -> pieces[slot]?.let { piece -> gear.takenFrom[piece.id]?.let { it to slot } } }.groupBy({ it.first }, { it.second }).forEach { (from, slots) ->
                Text("Take the ${slots.joinToString { it.name }} from ${pack.characterName(from)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column {
                gear.wantedSet?.let { LabelledLine("Farm", "4-piece ${pack.setName(it)}") }
                listOf(Slot.sands, Slot.goblet, Slot.circlet).forEach { slot ->
                    gear.targetStats[slot]?.takeIf { it.isNotEmpty() }?.let { LabelledLine(slotName(slot), it.joinToString(" or ", transform = ::statName)) }
                }
                build?.energyTarget?.takeIf { it > 100 }?.let {
                    LabelledLine("Energy", "Aim for $it% Energy Recharge" + if (state.account.artifacts.isEmpty()) "" else ". This gear gives ${gear.artifacts.energy.roundToInt()}%")
                }
            }
        }
    }
}

@Composable
private fun WeaponRow(gear: MemberGear, pack: Pack) {
    val weapon = gear.weapon
    if (weapon == null) return Quiet("No free ${pack.characters.getValue(gear.key).weaponType} for this character.")
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val from = gear.takenFrom[weapon.id]
        Worn(from, pack) { WeaponPicture(weapon.key, Modifier.size(60.dp).clip(RoundedCornerShape(10.dp))) }
        Column(Modifier.weight(1f)) {
            Text(pack.weaponName(weapon.key), style = MaterialTheme.typography.titleSmall)
            Quiet("Level ${weapon.level}, R${weapon.refinement}")
            if (from != null) Text("Take from ${pack.characterName(from)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ArtifactTile(slot: Slot, gear: MemberGear, pack: Pack, modifier: Modifier) {
    val piece = gear.artifacts.pieces[slot]
    val what = if (piece == null) "No free ${slot.name}" else "${slotName(slot)}: ${pack.setName(piece.setKey)}, level ${piece.level}, ${statName(piece.mainStat)}"
    Column(modifier.clearAndSetSemantics { contentDescription = what }, horizontalAlignment = Alignment.CenterHorizontally) {
        val shape = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp))
        if (piece == null) Box(shape.background(MaterialTheme.colorScheme.surfaceVariant))
        else Worn(gear.takenFrom[piece.id], pack) {
            ArtifactPicture(piece.setKey, slot, shape)
            Pill("+${piece.level}", Modifier.align(Alignment.BottomEnd).padding(3.dp))
        }
        Text(
            piece?.let { shortStat(it.mainStat) } ?: "None", Modifier.padding(top = 3.dp), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Puts a small portrait of whoever wears the item now in its corner. */
@Composable
private fun Worn(by: String?, pack: Pack, item: @Composable BoxScope.() -> Unit) = Box {
    item()
    if (by != null) Portrait(by, pack, Modifier.align(Alignment.TopStart).size(24.dp).clip(CircleShape).border(1.5.dp, MaterialTheme.colorScheme.surfaceContainer, CircleShape))
}
