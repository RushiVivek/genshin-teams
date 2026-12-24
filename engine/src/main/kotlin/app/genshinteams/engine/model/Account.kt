package app.genshinteams.engine.model

import kotlinx.serialization.Serializable

@Serializable
enum class Slot { flower, plume, sands, goblet, circlet }

@Serializable
data class OwnedCharacter(
    val key: String, val level: Int, val constellation: Int, val ascension: Int,
    val auto: Int, val skill: Int, val burst: Int,
)

@Serializable
data class OwnedWeapon(
    val id: String, val key: String, val level: Int, val ascension: Int, val refinement: Int, val location: String? = null,
    /** Typed in by the player, so the level may be off. */
    val byHand: Boolean = false,
)

@Serializable
data class Substat(val key: String, val value: Double)

@Serializable
data class OwnedArtifact(
    val id: String, val setKey: String, val slot: Slot, val level: Int, val rarity: Int,
    val mainStat: String, val substats: List<Substat>, val location: String? = null,
)

/** Everything the player owns, as far as we know. */
@Serializable
data class Account(
    val characters: List<OwnedCharacter> = emptyList(),
    val weapons: List<OwnedWeapon> = emptyList(),
    val artifacts: List<OwnedArtifact> = emptyList(),
    /** False when only equipped artifacts are known. */
    val spareArtifactsKnown: Boolean = false,
    /** The game account last synced into this one. Null when it was only typed in or imported. */
    val syncedUid: String? = null,
)
