package app.genshinteams.engine

import app.genshinteams.engine.gear.*
import app.genshinteams.engine.model.*
import kotlin.test.*

class ArtifactPickerTest {
    private val sucrose = miniPack.builds.getValue("Sucrose").first()       // wants EM, Viridescent, 160% energy
    private val xiangling = miniPack.builds.getValue("Xiangling").first()   // wants Emblem, else Crimson Witch or pairs
    private val vv = "ViridescentVenerer"

    private fun em(id: String, set: String, slot: Slot, rolls: Int = 1) =
        artifact(id, set, slot, if (slot < Slot.sands) "hp" else "eleMas", "eleMas" to 23.31 * rolls)

    private fun fullSet(prefix: String, set: String, rolls: Int = 1) = Slot.entries.map { em("$prefix-$it", set, it, rolls) }

    private fun pick(items: List<OwnedArtifact>) = pickArtifacts("Sucrose", sucrose, null, items, miniPack)

    @Test fun `complete good set beats slightly better loose pieces`() {
        val build = pick(fullSet("vv", vv, 1) + fullSet("nob", "NoblesseOblige", 2))
        assertTrue(build.pieces.values.count { it.setKey == vv } >= 4)
        assertEquals(listOf("4-piece Viridescent Venerer"), build.activeSets)
    }

    @Test fun `much better loose pieces beat the set`() {
        val build = pick(fullSet("vv", vv, 0) + fullSet("nob", "NoblesseOblige", 5))
        assertTrue(build.pieces.values.none { it.setKey == vv })
    }

    @Test fun `off-piece goes in the slot where the set piece is worst`() {
        val set = fullSet("vv", vv, 3).map { if (it.slot == Slot.goblet) em("weak", vv, Slot.goblet, 0) else it }
        val build = pick(set + fullSet("nob", "NoblesseOblige", 3))
        assertEquals("nob-goblet", build.pieces[Slot.goblet]?.id)
        assertEquals(4, build.pieces.values.count { it.setKey == vv })
    }

    @Test fun `two plus two works`() {
        val items = listOf(
            artifact("e1", "EmblemOfSeveredFate", Slot.flower, "hp"), artifact("e2", "EmblemOfSeveredFate", Slot.plume, "atk"),
            artifact("c1", "CrimsonWitchOfFlames", Slot.sands, "atk_"), artifact("c2", "CrimsonWitchOfFlames", Slot.goblet, "pyro_dmg_"),
            artifact("n1", "ViridescentVenerer", Slot.flower, "hp", "atk_" to 5.83), artifact("n2", "ViridescentVenerer", Slot.sands, "atk_", "atk_" to 5.83),
            artifact("n3", "ViridescentVenerer", Slot.circlet, "critRate_"),
        )
        val build = pickArtifacts("Xiangling", xiangling, null, items, miniPack)
        assertEquals(setOf("e1", "e2", "c1", "c2", "n3"), build.pieces.values.map { it.id }.toSet())
        assertEquals(2, build.activeSets.size)
    }

    @Test fun `wrong main stat loses to the right one`() {
        val right = artifact("right", "GildedDreams", Slot.sands, "eleMas")
        val wrong = artifact("wrong", "GildedDreams", Slot.sands, "def_", "eleMas" to 23.31 * 4)
        assertEquals("right", pick(listOf(wrong, right)).pieces[Slot.sands]?.id)
    }

    @Test fun `low energy changes the choice`() {
        val crit = artifact("crit", "GildedDreams", Slot.flower, "hp", "critRate_" to 3.89)
        val energy = artifact("energy", "GildedDreams", Slot.flower, "hp", "enerRech_" to 6.48)
        val hungry = xiangling
        val fine = xiangling.copy(energyTarget = 100)
        assertEquals("energy", pickArtifacts("Xiangling", hungry, null, listOf(crit, energy), miniPack).pieces[Slot.flower]?.id)
        assertEquals("crit", pickArtifacts("Xiangling", fine, null, listOf(crit, energy), miniPack).pieces[Slot.flower]?.id)
    }

    @Test fun `energy counts ascension, weapon and artifacts`() {
        val sands = artifact("s", "GildedDreams", Slot.sands, "enerRech_", "atk_" to 5.8)
        val build = pickArtifacts("Bennett", miniPack.builds.getValue("Bennett").first(), weapon("w", "SapwoodBlade"), listOf(sands), miniPack)
        assertEquals(100 + 26.7 + 30.6 + 51.8, build.energy, 0.1)
    }

    @Test fun `missing slots are left empty with a note`() {
        val build = pick(fullSet("vv", vv).filter { it.slot != Slot.goblet })
        assertNull(build.pieces[Slot.goblet])
        assertTrue("No goblet available" in build.notes)
    }

    @Test fun `no artifacts gives an empty build`() {
        val build = pick(emptyList())
        assertTrue(build.pieces.isEmpty())
        assertEquals(listOf("No artifacts available"), build.notes)
    }

    @Test fun `equal pieces stay where they are, and spares go before other people's`() {
        fun flower(id: String, at: String?) = artifact(id, "GildedDreams", Slot.flower, "hp", "critRate_" to 3.89, location = at)
        assertEquals("z", pick(listOf(flower("a", "Bennett"), flower("b", null), flower("z", "Sucrose"))).pieces[Slot.flower]?.id)
        assertEquals("b", pick(listOf(flower("a", "Bennett"), flower("b", null))).pieces[Slot.flower]?.id)
    }
}
