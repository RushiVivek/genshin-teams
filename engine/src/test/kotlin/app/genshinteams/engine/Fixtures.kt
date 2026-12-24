package app.genshinteams.engine

import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.*

fun resource(name: String): String = object {}.javaClass.getResource("/$name")!!.readText()

val miniPackJson: String by lazy { resource("mini-pack.json") }
val miniPack: Pack by lazy { (loadPack(miniPackJson) as PackResult.Ok).pack }

fun char(key: String, constellation: Int = 0, level: Int = 90, talents: Int = 9) =
    OwnedCharacter(key, level, constellation, 6, talents, talents, talents)

fun weapon(id: String, key: String, level: Int = 90, location: String? = null) = OwnedWeapon(id, key, level, 6, 1, location)

fun artifact(
    id: String, set: String, slot: Slot, main: String, vararg subs: Pair<String, Double>,
    level: Int = 20, location: String? = null,
) = OwnedArtifact(id, set, slot, level, 5, main, subs.map { Substat(it.first, it.second) }, location)

fun account(
    characters: List<OwnedCharacter> = emptyList(), weapons: List<OwnedWeapon> = emptyList(),
    artifacts: List<OwnedArtifact> = emptyList(), spare: Boolean = true,
) = Account(characters, weapons, artifacts, spare)
