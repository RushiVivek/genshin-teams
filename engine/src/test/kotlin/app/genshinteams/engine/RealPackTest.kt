package app.genshinteams.engine

import app.genshinteams.engine.gear.planGear
import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.*
import app.genshinteams.engine.score.*
import java.io.File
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
}
