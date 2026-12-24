package app.genshinteams.engine

import app.genshinteams.engine.model.Slot
import app.genshinteams.engine.score.*
import kotlin.test.*

class MemberRatingTest {
    private fun rating(key: String, c: Int) = rateMember(char(key, c), miniPack)

    @Test fun `C6 rates higher than C0`() = assertTrue(rating("Sucrose", 6).rating > rating("Sucrose", 0).rating)

    @Test fun `defaults add up`() = assertEquals(60 + 5 + 10 + 3 + 5 + 3 + 14, rating("Sucrose", 6).rating)

    @Test fun `only met constellations give reasons`() =
        assertEquals(listOf("C1: Sucrose C1", "C2: Sucrose C2"), rating("Sucrose", 2).reasons)

    @Test fun `our entry replaces the default`() {
        assertEquals(60 + 12, rating("Bennett", 1).rating)
        assertEquals(listOf("C1: His attack buff no longer needs low HP"), rating("Bennett", 1).reasons)
    }

    @Test fun `below the recommended constellation costs 20`() = assertEquals(40, rating("Bennett", 0).rating)

    @Test fun `weapon score follows the list, then rarity`() {
        val build = miniPack.builds.getValue("Bennett").first()
        assertEquals(100.0, weaponScore(weapon("1", "AquilaFavonia"), build, "Bennett", miniPack))
        assertEquals(95.0, weaponScore(weapon("2", "SapwoodBlade"), build, "Bennett", miniPack))
        assertEquals(8.0, weaponScore(weapon("3", "DullBlade"), build, "Bennett", miniPack))
        assertEquals(0.0, weaponScore(weapon("4", "TheCatch"), build, "Bennett", miniPack))
        assertTrue(weaponScore(weapon("5", "AquilaFavonia", level = 1), build, "Bennett", miniPack) < 75)
    }

    @Test fun `level 1 without gear is near zero`() =
        assertTrue(buildLevel(char("Bennett", level = 1, talents = 1), account(), miniPack) < 5.0)

    @Test fun `better equipped gear raises the build`() {
        val bennett = char("Bennett")
        val bare = buildLevel(bennett, account(listOf(bennett)), miniPack)
        val armed = account(
            listOf(bennett), listOf(weapon("w", "AquilaFavonia", location = "Bennett")),
            listOf(artifact("a", "NoblesseOblige", Slot.sands, "hp_", location = "Bennett")),
        )
        assertTrue(buildLevel(bennett, armed, miniPack) > bare + 19)
    }

    @Test fun `someone else's gear does not count`() {
        val armed = account(weapons = listOf(weapon("w", "AquilaFavonia", location = "Xingqiu")))
        assertEquals(buildLevel(char("Bennett"), account(), miniPack), buildLevel(char("Bennett"), armed, miniPack))
    }

    @Test fun `unknown character has no build`() = assertEquals(0.0, buildLevel(char("BrandNew"), account(), miniPack))
}
