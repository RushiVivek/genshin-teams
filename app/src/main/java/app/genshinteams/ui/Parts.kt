package app.genshinteams.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import app.genshinteams.engine.model.Slot
import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.score.TeamMember

/** Text this large no longer fits four names side by side. */
private const val STACK_AT = 1.4f

/** The party as the game shows it: four panels side by side, each in its element's colour. */
@Composable
fun PartyStrip(members: List<TeamMember>, pack: Pack, modifier: Modifier = Modifier, missing: String? = null) {
    val perRow = if (LocalDensity.current.fontScale >= STACK_AT) 2 else 4
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)), Arrangement.spacedBy(2.dp)) {
        members.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), Arrangement.spacedBy(2.dp)) {
                row.forEach { member ->
                    val info = pack.characters.getValue(member.key)
                    Column(
                        Modifier.weight(1f).fillMaxHeight().heightIn(min = 92.dp).background(elementColor(info.element)).padding(8.dp),
                        Arrangement.SpaceBetween,
                    ) {
                        Text(
                            info.name, color = Color.White,
                            style = MaterialTheme.typography.titleSmall.copy(lineBreak = LineBreak.Heading, hyphens = Hyphens.Auto),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            info.element.replaceFirstChar(Char::uppercase) + if (member.key == missing) "\nNot owned" else " C${member.constellation}",
                            color = Color.White, style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)

@Composable
fun Quiet(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A label on the left, its value on the right. Wraps under the label when text is large. */
@Composable
fun LabelledLine(label: String, value: String, note: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), Arrangement.spacedBy(12.dp), Alignment.Top) {
        Text(label, Modifier.width(76.dp * LocalDensity.current.fontScale.coerceAtMost(1.4f)),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(value, style = MaterialTheme.typography.bodyMedium)
            if (note != null) Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

fun statName(key: String): String = when (key) {
    "hp" -> "Flat HP"; "hp_" -> "HP"; "atk" -> "Flat ATK"; "atk_" -> "ATK"; "def" -> "Flat DEF"; "def_" -> "DEF"
    "eleMas" -> "Elemental Mastery"; "enerRech_" -> "Energy Recharge"; "heal_" -> "Healing"
    "critRate_" -> "Crit rate"; "critDMG_" -> "Crit damage"
    else -> key.removeSuffix("_dmg_").replaceFirstChar(Char::uppercase) + " damage"
}

fun slotName(slot: Slot): String = slot.name.replaceFirstChar(Char::uppercase)
fun Pack.characterName(key: String): String = characters[key]?.name ?: key
fun Pack.weaponName(key: String): String = weapons[key]?.name ?: key
fun Pack.setName(key: String): String = sets[key]?.name ?: key
