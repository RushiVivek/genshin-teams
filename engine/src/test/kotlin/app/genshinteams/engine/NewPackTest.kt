package app.genshinteams.engine

import app.genshinteams.engine.gear.planGear
import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.*
import app.genshinteams.engine.score.*
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.*

/** What stops new data from being published. Empty means it is fine. */
private fun problems(old: Pack, new: PackResult, allowRemovals: Boolean): List<String> = when (new) {
    is PackResult.Bad -> new.problems
    is PackResult.Ok -> buildList {
        val pack = new.pack
        if (!allowRemovals) {
            for ((what, gone) in mapOf("Characters" to old.characters.keys - pack.characters.keys, "Weapons" to old.weapons.keys - pack.weapons.keys, "Sets" to old.sets.keys - pack.sets.keys))
                if (gone.isNotEmpty()) add("$what gone: $gone")
            val lost = old.characters.keys.filter { it in pack.characters && old.hasTeamData(it) && !pack.hasTeamData(it) }
            if (lost.isNotEmpty()) add("Team data gone: $lost")
        }
        val account = account(pack.characters.keys.map { char(it) }, pack.weapons.keys.map { weapon(it, it) })
        val teams = findTeams(account, pack, limit = 20).teams
        if (teams.size < 20) add("Only ${teams.size} teams found")
        if (teams.any { team -> planGear(team, account, pack).members.any { it.weapon == null } }) add("Some teams get no weapons")
    }
}

class NewPackTest {
    private val shipped = File("../app/src/main/assets/pack.json").readText()
    private val old = (loadPack(shipped) as PackResult.Ok).pack

    /** The data job runs this with the pack it built. */
    @Test fun `the new pack can be published`() {
        val new = System.getenv("NEW_PACK")
        assumeTrue(new != null)
        val before = System.getenv("OLD_PACK")?.takeIf(String::isNotEmpty)?.let { (loadPack(File(it).readText()) as? PackResult.Ok)?.pack } ?: old
        assertEquals(emptyList(), problems(before, loadPack(File(new).readText()), System.getenv("ALLOW_REMOVALS") == "true"))
    }

    @Test fun `the shipped pack passes`() = assertEquals(emptyList(), problems(old, PackResult.Ok(old), false))

    @Test fun `missing things are noticed`() {
        val less = old.copy(characters = old.characters - "Bennett" + ("Amber" to old.characters.getValue("Amber").copy(team = null)), weapons = old.weapons - "DullBlade")
        val found = problems(old, PackResult.Ok(less), false)
        assertEquals(listOf("Characters gone: [Bennett]", "Weapons gone: [DullBlade]", "Team data gone: [Amber]"), found)
        assertEquals(emptyList(), problems(old, PackResult.Ok(old.copy(weapons = old.weapons - "DullBlade")), true))
    }

    @Test fun `a pack without usable teams is noticed`() =
        assertTrue(problems(old, PackResult.Ok(old.copy(pairScores = emptyMap(), guideTeams = emptyList(), builds = emptyMap())), true).isNotEmpty())
}
