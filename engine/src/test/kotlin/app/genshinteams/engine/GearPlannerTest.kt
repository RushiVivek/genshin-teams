package app.genshinteams.engine

import app.genshinteams.engine.gear.*
import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.score.*
import kotlin.random.Random
import kotlin.test.*

class GearPlannerTest {
    private val national = listOf("Bennett", "Xiangling", "Xingqiu", "RaidenShogun")
    private fun team(account: Account, vararg keys: String) =
        findTeams(account, miniPack).teams.single { t -> t.members.map { it.key }.toSet() == keys.toSet() }
    private fun GearPlan.of(key: String) = members.single { it.key == key }
    private fun GearPlan.ids() = members.flatMap { m -> listOfNotNull(m.weapon?.id) + m.artifacts.pieces.values.map { it.id } }

    private fun plan(weapons: List<OwnedWeapon>, artifacts: List<OwnedArtifact> = emptyList(), used: Set<String> = emptySet(), keys: List<String> = national, spare: Boolean = true): GearPlan {
        val account = account(keys.map { char(it) }, weapons, artifacts, spare)
        return planGear(team(account, *keys.toTypedArray()), account, miniPack, used)
    }

    @Test fun `an equal weapon stays with its owner`() {
        val keys = listOf("Bennett", "Xiangling", "Xingqiu", "RaidenShogun")
        val account = account(keys.map { char(it) }, listOf(weapon("a", "TheCatch", location = "Xiangling"), weapon("b", "TheCatch", location = "RaidenShogun")))
        val plan = planGear(findTeams(account, miniPack).teams.first(), account, miniPack)
        assertTrue(plan.members.all { it.takenFrom.isEmpty() }, plan.members.map { it.takenFrom }.toString())
    }

    @Test fun `nothing is used twice`() {
        val artifacts = Slot.entries.flatMap { s -> (1..3).map { artifact("$s$it", "EmblemOfSeveredFate", s, "atk_", "critRate_" to it * 3.0) } }
        val ids = plan(listOf(weapon("a", "AquilaFavonia"), weapon("c", "TheCatch")), artifacts).ids()
        assertEquals(ids.toSet().size, ids.size)
        assertEquals(2 + 15, ids.size)
    }

    @Test fun `one good weapon wanted by two goes where the total is best`() {
        // Bennett: Aquila 100, Sapwood 95. Xingqiu: Sapwood 100, Aquila 95.
        val plan = plan(listOf(weapon("sap", "SapwoodBlade"), weapon("aq", "AquilaFavonia")))
        assertEquals("aq", plan.of("Bennett").weapon?.id)
        assertEquals("sap", plan.of("Xingqiu").weapon?.id)
        val scarce = plan(listOf(weapon("sap", "SapwoodBlade"), weapon("dull", "DullBlade")))
        assertEquals("sap", scarce.of("Xingqiu").weapon?.id)
    }

    @Test fun `usedIds are avoided`() {
        val weapons = listOf(weapon("aq", "AquilaFavonia"))
        assertNull(plan(weapons, used = setOf("aq")).of("Bennett").weapon)
    }

    @Test fun `takenFrom names the current wearer`() {
        val plan = plan(listOf(weapon("aq", "AquilaFavonia", location = "KaedeharaKazuha"), weapon("sap", "SapwoodBlade", location = "Xingqiu")))
        assertEquals(mapOf("aq" to "KaedeharaKazuha"), plan.of("Bennett").takenFrom)
        assertTrue(plan.of("Xingqiu").takenFrom.isEmpty())
    }

    @Test fun `equipped-only accounts carry the spare artifacts note`() {
        assertTrue("Spare artifacts are not included" in plan(emptyList(), spare = false).notes)
        assertFalse("Spare artifacts are not included" in plan(emptyList(), spare = true).notes)
    }

    @Test fun `hyperbloom teams use the mastery build`() {
        val bloom = listOf("Nahida", "Xingqiu", "RaidenShogun", "Zhongli")
        assertEquals("shogunHyperbloom", plan(emptyList(), keys = bloom).of("RaidenShogun").buildName)
        assertEquals("default", plan(emptyList()).of("RaidenShogun").buildName)
    }

    @Test fun `missing set is wanted, a complete one is not`() {
        assertEquals("NoblesseOblige", plan(emptyList()).of("Bennett").wantedSet)
        val set = Slot.entries.map { artifact("$it", "NoblesseOblige", it, "hp_", "hp_" to 5.0) }
        assertNull(plan(emptyList(), set).of("Bennett").wantedSet)
    }

    @Test fun `large account finishes in under 3 seconds`() {
        val (pack, account) = largeAccount()
        findTeams(account, pack, limit = 1) // warm up
        val start = System.nanoTime()
        val teams = findTeams(account, pack, limit = 10).teams
        teams.forEach { planGear(it, account, pack) }
        val seconds = (System.nanoTime() - start) / 1e9
        assertEquals(10, teams.size)
        println("large account: %.2f s".format(seconds))
        assertTrue(seconds < 3, "took $seconds s")
    }
}

/** 120 characters and 2,000 artifacts, all made up. */
fun largeAccount(): Pair<Pack, Account> {
    val random = Random(1)
    val models = miniPack.characters.keys.filter { it != "Newcomer" && !it.startsWith("Traveler") }
    val keys = (0 until 120).map { "${models[it % models.size]}$it" }
    fun model(key: String) = key.trimEnd { it.isDigit() }
    val pack = miniPack.copy(
        characters = keys.associateWith { miniPack.characters.getValue(model(it)) },
        builds = keys.associateWith { miniPack.builds.getValue(model(it)) },
        pairScores = keys.withIndex().associate { (i, a) -> a to keys.drop(i + 1).associateWith { random.nextInt(3, 11) } },
        rules = emptyList(), constellationEffects = emptyMap(),
    )
    val sets = pack.sets.keys.toList()
    val stats = listOf("critRate_" to 3.1, "critDMG_" to 6.2, "atk_" to 4.7, "hp_" to 4.7, "eleMas" to 19.0, "enerRech_" to 5.2)
    val mains = listOf("atk_", "hp_", "eleMas", "enerRech_", "critRate_", "pyro_dmg_")
    val artifacts = List(2000) {
        artifact("a$it", sets.random(random), Slot.entries[it % 5], mains.random(random),
            *stats.shuffled(random).take(4).map { (k, v) -> k to v * random.nextInt(1, 4) }.toTypedArray())
    }
    val weapons = List(300) { weapon("w$it", pack.weapons.keys.random(random)) }
    return pack to account(keys.map { char(it, random.nextInt(7)) }, weapons, artifacts)
}
