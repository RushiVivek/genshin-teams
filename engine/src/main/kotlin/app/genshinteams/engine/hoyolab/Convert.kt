package app.genshinteams.engine.hoyolab

import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.Pack
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What HoYoLAB shows: every character and what they wear. Spare gear isn't in it. */
data class SyncedAccount(
    val characters: List<OwnedCharacter>, val weapons: List<OwnedWeapon>, val artifacts: List<OwnedArtifact>,
    /** Items newer than our data. They are in the lists all the same. */
    val unknownKeys: Set<String>,
)

@Serializable internal data class DetailReply(val list: List<Person> = emptyList())
@Serializable internal data class Person(
    val base: Base, val weapon: Weapon? = null, val relics: List<Relic> = emptyList(),
    val constellations: List<Constellation> = emptyList(), val skills: List<Skill> = emptyList(),
)
@Serializable internal data class Base(
    val id: Int, val name: String, val element: String = "", val level: Int,
    @SerialName("actived_constellation_num") val constellation: Int = 0,
)
@Serializable internal data class Weapon(
    val name: String, val level: Int, @SerialName("promote_level") val ascension: Int = 0, @SerialName("affix_level") val refinement: Int = 1,
)
@Serializable internal data class Relic(
    val pos: Int, val rarity: Int, val level: Int, val set: Named,
    @SerialName("main_property") val main: Property, @SerialName("sub_property_list") val subs: List<Property> = emptyList(),
)
@Serializable internal data class Named(val name: String)
@Serializable internal data class Property(@SerialName("property_type") val type: Int, val value: String = "")
@Serializable internal data class Constellation(val pos: Int, @SerialName("is_actived") val active: Boolean = false, val effect: String = "")
@Serializable internal data class Skill(@SerialName("skill_type") val type: Int = 1, val name: String = "", val level: Int = 1)

internal val lenient = Json { ignoreUnknownKeys = true; coerceInputValues = true }

private val TRAVELERS = setOf(10000005, 10000007)
private const val ACTIVE_SKILL = 1
private const val CONSTELLATION_BONUS = 3

/** The game's own numbers for stats. */
private val stats = mapOf(
    2 to "hp", 3 to "hp_", 5 to "atk", 6 to "atk_", 8 to "def", 9 to "def_", 20 to "critRate_", 22 to "critDMG_", 23 to "enerRech_",
    26 to "heal_", 28 to "eleMas", 30 to "physical_dmg_", 40 to "pyro_dmg_", 41 to "electro_dmg_", 42 to "hydro_dmg_",
    43 to "dendro_dmg_", 44 to "anemo_dmg_", 45 to "geo_dmg_", 46 to "cryo_dmg_",
)

private fun plain(name: String) = name.lowercase().filter { it.isLetterOrDigit() }

/** The key GOOD gives a name: "Hunter's Path" is "HuntersPath". */
private fun goodKey(name: String) = name.split(' ', '-').joinToString("") { word ->
    word.filter { it.isLetterOrDigit() }.replaceFirstChar(Char::uppercase)
}

fun ascensionFor(level: Int): Int = listOf(20, 40, 50, 60, 70, 80).count { level > it }

/** Reads a "character/detail" reply in English. Throws IllegalArgumentException when it isn't one. */
fun convertCharacters(json: String, pack: Pack): SyncedAccount = convert(lenient.decodeFromString(DetailReply.serializer(), json), pack)

internal fun convert(reply: DetailReply, pack: Pack): SyncedAccount {
    val unknown = mutableSetOf<String>()
    fun finder(names: Map<String, String>): (String) -> String {
        val byName = names.entries.associate { (key, name) -> plain(name) to key }
        return { name -> byName[plain(name)] ?: goodKey(name).also { unknown += it } }
    }
    val character = finder(pack.characters.mapValues { it.value.name })
    val weapon = finder(pack.weapons.mapValues { it.value.name })
    val set = finder(pack.sets.mapValues { it.value.name })

    val characters = mutableListOf<OwnedCharacter>()
    val weapons = mutableListOf<OwnedWeapon>()
    val artifacts = mutableListOf<OwnedArtifact>()
    // Wonderland dolls are listed too, but have no constellations and can't join teams.
    for (person in reply.list.filter { it.constellations.isNotEmpty() }) {
        val base = person.base
        val key = if (base.id in TRAVELERS) "Traveler" + base.element.lowercase().replaceFirstChar(Char::uppercase) else character(base.name)
        val talents = talents(person)
        characters += OwnedCharacter(key, base.level, base.constellation.coerceIn(0, 6), ascensionFor(base.level), talents[0], talents[1], talents[2])
        person.weapon?.let { weapons += OwnedWeapon("h${weapons.size}", weapon(it.name), it.level, it.ascension, it.refinement, key) }
        for (relic in person.relics) {
            val slot = Slot.entries.getOrNull(relic.pos - 1) ?: continue
            artifacts += OwnedArtifact(
                "h${artifacts.size}", set(relic.set.name), slot, relic.level, relic.rarity, stats[relic.main.type] ?: "unknown",
                relic.subs.mapNotNull { sub -> stats[sub.type]?.let { stat -> number(sub.value)?.let { Substat(stat, it) } } }, key,
            )
        }
    }
    return SyncedAccount(characters, weapons, artifacts, unknown)
}

private fun number(text: String) = text.filter { it.isDigit() || it == '.' }.toDoubleOrNull()

/** Normal attack, skill and burst without the levels constellations add. Each such constellation names the talent it raises. */
private fun talents(person: Person): List<Int> {
    val active = person.skills.filter { it.type == ACTIVE_SKILL }
    if (active.size < 3) return listOf(1, 1, 1)
    val raising = person.constellations.filter { it.active && (it.pos == 3 || it.pos == 5) }
    // A special sprint comes between skill and burst.
    return listOf(active[0], active[1], active.last()).map { skill ->
        val bonus = raising.count { skill.name.isNotEmpty() && skill.name in it.effect } * CONSTELLATION_BONUS
        (skill.level - bonus).coerceAtLeast(1)
    }
}
