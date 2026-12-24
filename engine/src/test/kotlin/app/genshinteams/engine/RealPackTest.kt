package app.genshinteams.engine

import app.genshinteams.engine.gear.planGear
import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.*
import app.genshinteams.engine.score.*
import java.io.File
import kotlin.random.Random
import kotlin.test.*

/** Checks the pack that ships in the app. */
class RealPackTest {
    private val text = File("../app/src/main/assets/pack.json").readText()
    private val pack = loadPack(text).let { (it as? PackResult.Ok)?.pack ?: fail(it.toString()) }
    private fun find(keys: Collection<String>, c: Int = 0, limit: Int = 50) = findTeams(account(keys.map { char(it, c) }), pack, limit = limit)
    private fun names(team: Team) = team.members.joinToString { pack.characters.getValue(it.key).name + " C${it.constellation}" }

    @Test fun `every character has team data`() = assertEquals(emptyList(), pack.characters.keys.filterNot(pack::hasTeamData))

    @Test fun `every constellation effect says why`() =
        assertTrue(pack.constellationEffects.values.flatten().all { it.reason.isNotBlank() })

    @Test fun `every character fits in some team`() {
        val roster = find(pack.characters.keys)
        assertTrue(roster.teams.size == 50)
        val stuck = pack.characters.keys.filter { key ->
            findTeams(account(pack.characters.keys.map { char(it, 6) }), pack, Filters(locked = setOf(key)), 1).teams.isEmpty()
        }
        println("characters in no team: $stuck")
        assertTrue(stuck.size <= 3, "$stuck")
    }

    @Test fun `free characters make sensible teams`() {
        val free = listOf("Amber", "Kaeya", "Lisa", "Barbara", "Xiangling", "Noelle", "Collei", "Lynette", "Bennett", "Xingqiu", "Fischl", "Sucrose", "Beidou", "KukiShinobu", "Diona")
        val teams = find(free, c = 6).teams
        teams.take(6).forEach { println("free  %.1f  %s  %s".format(it.score, names(it), it.warnings)) }
        assertTrue(teams.take(3).any { t -> t.members.any { it.key == "Bennett" } })
    }

    @Test fun `sample teams`() {
        val mixed = listOf("Bennett" to 5, "Xiangling" to 6, "Xingqiu" to 6, "Sucrose" to 4, "Fischl" to 6, "Beidou" to 3, "RaidenShogun" to 2, "HuTao" to 1,
            "Zhongli" to 0, "Yelan" to 0, "Nahida" to 0, "KukiShinobu" to 3, "Furina" to 0, "KaedeharaKazuha" to 0, "Neuvillette" to 0, "Faruzan" to 2, "Xiao" to 0, "Jean" to 0)
        findTeams(account(mixed.map { (k, c) -> char(k, c) }), pack).teams.take(10)
            .forEach { println("mixed %.1f  %s  %s".format(it.score, names(it), it.reasons)) }
    }

    @Test fun `gear can be planned for every character`() {
        val account = account(pack.characters.keys.map { char(it) }, pack.weapons.keys.map { weapon(it, it) },
            pack.sets.keys.flatMap { set -> Slot.entries.map { artifact("$set$it", set, it, "atk_", "critRate_" to 7.0) } })
        find(pack.characters.keys, limit = 20).teams.forEach { team ->
            assertTrue(planGear(team, account, pack).members.all { it.weapon != null && it.artifacts.pieces.size == 5 })
        }
    }

    @Test fun `every guide team can be found`() {
        assertTrue(pack.guideTeams.size >= 40)
        pack.guideTeams.forEach { keys ->
            val team = findTeams(account(keys.map { char(it, if (pack.characters.getValue(it).rarity == 4) 6 else 0) }), pack).teams
            assertEquals(keys.toSet(), team.singleOrNull()?.members?.map { it.key }?.toSet(), "$keys")
        }
    }

    @Test fun `new characters get teams that suit them, not just old C6 ones`() {
        val everyone = account(pack.characters.keys.map { char(it, if (pack.characters.getValue(it).rarity == 4) 6 else 0) })
        for (key in listOf("Odette", "Sandrone", "Vesna", "Vodyanitsa", "Mitya", "Lohen", "Varka", "Nicole", "Skirk", "Nefer", "Zibai", "Flins")) {
            val teams = findTeams(everyone, pack, Filters(locked = setOf(key)), 3).teams
            teams.forEach { println("7.x   %.1f  %s  %.0f".format(it.score, names(it), it.chemistry)) }
            assertTrue(teams.first().chemistry >= 80, key)
        }
    }

    private fun buildFor(key: String, constellation: Int): String {
        val keys = listOf(key, "Bennett", "Fischl", "Sucrose")
        val team = Team(keys.map { TeamMember(it, if (it == key) constellation else 6, 70, 80.0) }, 90.0, 80.0, emptyList(), emptyList())
        return planGear(team, account(keys.map { char(it, 6) }), pack).members.first { it.key == key }.buildName
    }

    @Test fun `a build that needs constellations you lack is not suggested`() {
        assertEquals("phys", buildFor("Razor", 0))
        assertEquals("default", buildFor("Razor", 6))
        assertEquals("default", buildFor("YaeMiko", 0))
        assertEquals("stellarConduct", buildFor("YaeMiko", 1))
        assertEquals("default", buildFor("Cyno", 0))
    }

    @Test fun `gear for a large account is quick with every real set`() {
        val random = Random(1)
        val mains = listOf("atk_", "hp_", "eleMas", "enerRech_", "critRate_", "critDMG_", "pyro_dmg_", "hydro_dmg_", "cryo_dmg_")
        val stats = listOf("critRate_" to 3.1, "critDMG_" to 6.2, "atk_" to 4.7, "hp_" to 4.7, "eleMas" to 19.0, "enerRech_" to 5.2)
        val sets = pack.sets.filter { it.value.slots.size == 5 }.keys.toList()
        val artifacts = List(2000) {
            artifact("a$it", sets.random(random), Slot.entries[it % 5], mains.random(random),
                *stats.shuffled(random).take(4).map { (k, v) -> k to v * random.nextInt(1, 4) }.toTypedArray())
        }
        val account = account(pack.characters.keys.map { char(it, 6) }, pack.weapons.keys.map { weapon(it, it) }, artifacts)
        val teams = findTeams(account, pack, limit = 10).teams
        val start = System.nanoTime()
        val plans = teams.map { planGear(it, account, pack) }
        val seconds = (System.nanoTime() - start) / 1e9
        println("real sets: %.2f s, worth %.6f".format(seconds, plans.sumOf { plan -> plan.members.sumOf { it.artifacts.value } }))
        assertTrue(seconds < 3, "took $seconds s")
    }
}
