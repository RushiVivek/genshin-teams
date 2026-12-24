package app.genshinteams

import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.*
import java.io.File

val realPack: Pack = (loadPack(File("src/main/assets/pack.json").readText()) as PackResult.Ok).pack

fun owned(key: String, c: Int = 0, level: Int = 90) = OwnedCharacter(key, level, c, 6, 9, 9, 9)

/** A made-up account. */
val sampleAccount = Account(
    characters = listOf(
        owned("Bennett", 5), owned("Xiangling", 6), owned("Xingqiu", 6), owned("RaidenShogun", 2), owned("Sucrose", 4), owned("Fischl", 6),
        owned("HuTao", 1), owned("Yelan"), owned("Zhongli"), owned("Nahida"), owned("KukiShinobu", 3, 70), owned("Furina"),
    ),
    weapons = listOf("TheCatch" to "RaidenShogun", "SkywardBlade" to "Bennett", "SacrificialSword" to "Xingqiu", "StaffOfHoma" to "HuTao",
        "FavoniusWarbow" to "Yelan", "DragonsBane" to null, "SacrificialFragments" to "Sucrose", "BlackTassel" to "Zhongli", "TheStringless" to "Fischl", "PrototypeAmber" to "Nahida")
        .mapIndexed { i, (key, at) -> OwnedWeapon("w$i", key, 90, 6, if (key == "StaffOfHoma") 1 else 5, at) },
    artifacts = listOf("EmblemOfSeveredFate" to "RaidenShogun", "NoblesseOblige" to "Bennett", "EmblemOfSeveredFate" to "Xiangling", "HeartOfDepth" to "Xingqiu", "CrimsonWitchOfFlames" to "HuTao")
        .flatMapIndexed { i, (set, at) ->
            Slot.entries.mapIndexed { s, slot ->
                val main = mapOf(Slot.flower to "hp", Slot.plume to "atk", Slot.sands to "enerRech_", Slot.goblet to "electro_dmg_", Slot.circlet to "critRate_").getValue(slot)
                OwnedArtifact("a$i$s", set, slot, 20, 5, main, listOf(Substat("critDMG_", 14.0), Substat("enerRech_", 11.0)), at)
            }
        },
    spareArtifactsKnown = true,
)

/** Made up, with characters from recent patches. Used for pictures. */
val recentAccount = Account(
    characters = listOf(
        owned("Varka"), owned("Durin"), owned("Nicole"), owned("Prune", 6), owned("Skirk"), owned("Escoffier", 1), owned("Furina", 2), owned("Vodyanitsa"),
        owned("Odette"), owned("Mitya"), owned("Valeriy", 4), owned("YaeMiko"), owned("Sandrone"), owned("Bennett", 6), owned("Columbina"), owned("Ineffa"),
        owned("Flins", 0, 80), owned("Sucrose", 6), owned("Mavuika"), owned("Citlali"),
    ),
    weapons = realPack.builds.filterKeys { it in listOf("Varka", "Durin", "Nicole", "Skirk", "Escoffier", "Furina", "Vodyanitsa", "Odette", "Mitya") }
        .entries.mapIndexed { i, (key, builds) -> OwnedWeapon("w$i", builds.first().weapons.first(), 90, 6, 1, key) }
        + listOf("FavoniusSword", "FavoniusCodex", "SacrificialFragments", "FavoniusLance", "SacrificialSword", "TheWidsith", "FavoniusGreatsword").mapIndexed { i, key -> OwnedWeapon("s$i", key, 90, 6, 5) },
    artifacts = realPack.builds.filterKeys { it in listOf("Varka", "Durin", "Nicole", "Skirk", "Escoffier", "Furina", "Vodyanitsa", "Mitya") }.entries.flatMapIndexed { i, (key, builds) ->
        val build = builds.first()
        Slot.entries.map { slot ->
            val main = build.mainStats[slot]?.firstOrNull() ?: if (slot == Slot.flower) "hp" else "atk"
            // One loose piece each, so some gear has to move.
            val at = if (slot == Slot.goblet && i % 2 == 0) "Bennett" else key
            OwnedArtifact("a$i$slot", build.sets.first(), slot, 20, 5, main, listOf(Substat("critDMG_", 14.0), Substat("enerRech_", 11.0)), at)
        }
    },
    spareArtifactsKnown = true,
)
