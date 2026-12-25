package app.genshinteams.engine

import app.genshinteams.engine.gear.planGear
import app.genshinteams.engine.model.*
import app.genshinteams.engine.pack.*
import app.genshinteams.engine.score.*
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import kotlin.test.*

/** The share of teamwork data that has to survive an update. */
private const val KEPT = 0.9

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
            val (before, now) = listOf(old, pack).map { p -> p.pairScores.values.sumOf { it.size } }
            if (now < before * KEPT) add("Pair scores fell from $before to $now")
            if (pack.guideTeams.size < old.guideTeams.size * KEPT) add("Guide teams fell from ${old.guideTeams.size} to ${pack.guideTeams.size}")
            fun thin(p: Pack, key: String) = p.builds[key].orEmpty().let { b -> b.all { it.weapons.isEmpty() } || b.all { it.sets.isEmpty() && it.altSets.isEmpty() } || b.all { it.mainStats.isEmpty() } || b.all { it.substats.isEmpty() } }
            val thinned = old.builds.keys.filter { it in pack.builds && !thin(old, it) && thin(pack, it) }
            if (thinned.isNotEmpty()) add("Builds emptied: $thinned")
        }
        val nameless = pack.characters.filterValues { it.name.isBlank() }.keys + pack.weapons.filterValues { it.name.isBlank() }.keys + pack.sets.filterValues { it.name.isBlank() }.keys
        if (nameless.isNotEmpty()) add("No name: $nameless")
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

    @Test fun `emptied data is noticed`() {
        fun found(new: Pack) = problems(old, PackResult.Ok(new), false)
        assertTrue(found(old.copy(pairScores = emptyMap())).any { "Pair scores" in it })
        assertTrue(found(old.copy(pairScores = old.pairScores.mapValues { (_, row) -> row.filterKeys { it < "K" } })).any { "Pair scores" in it })
        assertTrue(found(old.copy(guideTeams = old.guideTeams.take(3))).any { "Guide teams" in it })
        val bare = old.builds.mapValues { (_, builds) -> builds.map { it.copy(weapons = emptyList()) } }
        assertTrue(found(old.copy(builds = bare)).any { "Builds" in it })
        assertTrue(found(old.copy(builds = old.builds.mapValues { (_, b) -> b.map { it.copy(mainStats = emptyMap()) } })).any { "Builds" in it })
        val nameless = old.copy(characters = old.characters.mapValues { it.value.copy(name = " ") })
        assertTrue(problems(old, PackResult.Ok(nameless), true).any { "name" in it })
    }

    @Test fun `a pack without usable teams is noticed`() =
        assertTrue(problems(old, PackResult.Ok(old.copy(pairScores = emptyMap(), guideTeams = emptyList(), builds = emptyMap())), true).isNotEmpty())
}
