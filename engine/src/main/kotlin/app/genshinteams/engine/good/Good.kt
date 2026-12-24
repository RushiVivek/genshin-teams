package app.genshinteams.engine.good

import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.Pack
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Genshin Open Object Description: the format scanners and Genshin Optimizer share. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
private data class GoodFile(
    @EncodeDefault val format: String = "GOOD",
    @EncodeDefault val version: Int = 3,
    @EncodeDefault val source: String = "Genshin Teams",
    @EncodeDefault val characters: List<GoodCharacter> = emptyList(),
    @EncodeDefault val weapons: List<GoodWeapon> = emptyList(),
    @EncodeDefault val artifacts: List<GoodArtifact> = emptyList(),
)

@Serializable
private data class GoodTalent(val auto: Int, val skill: Int, val burst: Int)

@Serializable
private data class GoodCharacter(val key: String, val level: Int, val constellation: Int, val ascension: Int, val talent: GoodTalent)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
private data class GoodWeapon(
    val key: String, val level: Int, val ascension: Int, val refinement: Int,
    @EncodeDefault val location: String = "", @EncodeDefault val lock: Boolean = false,
)

@Serializable
private data class GoodSubstat(val key: String?, val value: Double)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
private data class GoodArtifact(
    val setKey: String, val slotKey: String, val level: Int, val rarity: Int, val mainStatKey: String,
    @EncodeDefault val location: String = "", @EncodeDefault val lock: Boolean = false,
    val substats: List<GoodSubstat>,
)

sealed interface ImportResult {
    /** [unknownKeys]: items newer than our data. They are in the account all the same. */
    data class Ok(val account: Account, val unknownKeys: Set<String>) : ImportResult
    data class Failed(val message: String) : ImportResult
}

private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
private val damaged = ImportResult.Failed("This file is damaged or incomplete.")
private val notGood = ImportResult.Failed("This isn't a GOOD file.")
private const val TRAVELER = "Traveler"

fun importGood(text: String, pack: Pack): ImportResult {
    if (!text.trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("{")) return notGood
    val file = try {
        val tree = json.parseToJsonElement(text.trimStart('\uFEFF')) as JsonObject
        if ((tree["format"] as? JsonPrimitive)?.contentOrNull != "GOOD") return notGood
        json.decodeFromJsonElement(GoodFile.serializer(), tree)
    } catch (e: IllegalArgumentException) { // includes SerializationException
        return damaged
    }

    val characters = file.characters.distinctBy { it.key }.map {
        OwnedCharacter(
            it.key, it.level, it.constellation.coerceIn(0, 6), it.ascension,
            it.talent.auto, it.talent.skill, it.talent.burst,
        )
    }
    // Characters are listed per element, gear only says "Traveler".
    val traveler = characters.filter { it.key.startsWith(TRAVELER) }.maxByOrNull { it.level }?.key
    fun wearer(location: String) = if (location.startsWith(TRAVELER)) traveler else location.ifEmpty { null }

    val slots = Slot.entries.associateBy { it.name }
    val weapons = file.weapons.mapIndexed { i, w ->
        OwnedWeapon("w$i", w.key, w.level, w.ascension, w.refinement, wearer(w.location))
    }
    val artifacts = file.artifacts.mapIndexed { i, a ->
        OwnedArtifact(
            "a$i", a.setKey, slots[a.slotKey] ?: return damaged, a.level, a.rarity, a.mainStatKey,
            a.substats.mapNotNull { s -> s.key?.ifEmpty { null }?.let { Substat(it, s.value) } },
            wearer(a.location),
        )
    }
    val unknown = characters.map { it.key }.filter { it !in pack.characters } +
        weapons.map { it.key }.filter { it !in pack.weapons } +
        artifacts.map { it.setKey }.filter { it !in pack.sets }
    return ImportResult.Ok(Account(characters, weapons, artifacts, spareArtifactsKnown = true), unknown.toSet())
}

fun exportGood(account: Account): String {
    fun location(key: String?) = if (key?.startsWith(TRAVELER) == true) TRAVELER else key.orEmpty()
    return json.encodeToString(
        GoodFile.serializer(),
        GoodFile(
            characters = account.characters.map {
                GoodCharacter(it.key, it.level, it.constellation, it.ascension, GoodTalent(it.auto, it.skill, it.burst))
            },
            weapons = account.weapons.map {
                GoodWeapon(it.key, it.level, it.ascension, it.refinement, location(it.location))
            },
            artifacts = account.artifacts.map { a ->
                GoodArtifact(
                    a.setKey, a.slot.name, a.level, a.rarity, a.mainStat, location(a.location),
                    substats = a.substats.map { GoodSubstat(it.key, it.value) },
                )
            },
        ),
    )
}
