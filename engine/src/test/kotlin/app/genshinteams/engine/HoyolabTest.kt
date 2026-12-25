package app.genshinteams.engine

import app.genshinteams.engine.hoyolab.*
import app.genshinteams.engine.model.*
import java.io.IOException
import java.security.MessageDigest
import kotlin.test.*

/** Made-up replies in the shape HoYoLAB sends. */
private fun relic(pos: Int, set: String, main: Pair<Int, String>, vararg subs: Pair<Int, String>, level: Int = 20) =
    """{"id":1,"name":"x","pos":$pos,"rarity":5,"level":$level,"set":{"id":1,"name":"$set"},"main_property":{"property_type":${main.first},"value":"${main.second}","times":0},
    "sub_property_list":[${subs.joinToString { """{"property_type":${it.first},"value":"${it.second}","times":1}""" }}]}"""

private fun person(
    id: Int, name: String, element: String, level: Int, constellation: Int, weapon: String, talents: List<Int> = listOf(6, 9, 9),
    relics: List<String> = emptyList(), weaponLevel: Int = 90, refinement: Int = 1,
): String {
    val names = if (talents.size == 4) listOf("Hit", "Skill A", "Dash", "Burst B") else listOf("Hit", "Skill A", "Burst B")
    val skills = names.zip(talents).joinToString { (n, l) -> """{"skill_id":1,"skill_type":1,"level":$l,"name":"$n"}""" }
    val constellations = (1..6).joinToString {
        val effect = when (it) { 3 -> "Increases the Level of <color=#FFD780FF>Burst B</color> by 3."; 5 -> "Increases the Level of <color=#FFD780FF>Skill A</color> by 3."; else -> "Other" }
        """{"id":$it,"name":"c","pos":$it,"is_actived":${it <= constellation},"effect":"$effect"}"""
    }
    return """{"base":{"id":$id,"name":"$name","element":"$element","level":$level,"rarity":5,"actived_constellation_num":$constellation},
    "weapon":{"id":1,"name":"$weapon","type":1,"rarity":4,"level":$weaponLevel,"promote_level":6,"affix_level":$refinement},
    "relics":[${relics.joinToString()}],"constellations":[$constellations],"skills":[$skills]}"""
}

private fun detail(vararg people: String) = """{"list":[${people.joinToString()}],"property_map":{}}"""
private const val TWO_IDS = """{"list":[{"id":1},{"id":2}]}"""

class ConvertTest {
    private fun convert(vararg people: String) = convertCharacters(detail(*people), miniPack)

    @Test fun `a character comes with weapon, artifacts and stats`() {
        val synced = convert(person(10000032, "Bennett", "Pyro", 80, 1, "Aquila Favonia", weaponLevel = 70, refinement = 2,
            relics = listOf(relic(1, "Noblesse Oblige", 2 to "4,780", 23 to "11.7%", 3 to "5.8%", 28 to "40"), relic(4, "Noblesse Oblige", 40 to "46.6%"))))
        assertEquals(OwnedCharacter("Bennett", 80, 1, 5, 6, 9, 9), synced.characters.single())
        assertEquals(OwnedWeapon("h0", "AquilaFavonia", 70, 6, 2, "Bennett"), synced.weapons.single())
        val (flower, goblet) = synced.artifacts
        assertEquals(OwnedArtifact("h0", "NoblesseOblige", Slot.flower, 20, 5, "hp",
            listOf(Substat("enerRech_", 11.7), Substat("hp_", 5.8), Substat("eleMas", 40.0)), "Bennett"), flower)
        assertEquals(Slot.goblet to "pyro_dmg_", goblet.slot to goblet.mainStat)
        assertEquals("h1", goblet.id)
    }

    @Test fun `constellation bonuses are taken off talents`() {
        val levels = { c: Int, t: List<Int> -> convert(person(1, "Bennett", "Pyro", 90, c, "X", t)).characters.single().run { listOf(auto, skill, burst) } }
        assertEquals(listOf(6, 9, 9), levels(2, listOf(6, 9, 9)))
        assertEquals(listOf(6, 9, 9), levels(3, listOf(6, 9, 12)))
        assertEquals(listOf(6, 9, 9), levels(6, listOf(6, 12, 12)))
    }

    @Test fun `a fourth talent such as a special sprint is not the burst`() =
        assertEquals(listOf(9, 8, 7), convert(person(1, "Bennett", "Pyro", 90, 0, "X", listOf(9, 8, 1, 7))).characters.single().run { listOf(auto, skill, burst) })

    @Test fun `the Traveler is named by element`() {
        val synced = convert(person(10000007, "Made Up Name", "Geo", 90, 0, "Dull Blade"))
        assertEquals("TravelerGeo", synced.characters.single().key)
        assertEquals("TravelerGeo", synced.weapons.single().location)
    }

    @Test fun `items newer than our data get a proper key and are reported`() {
        val synced = convert(person(1, "Brand New-Person", "Cryo", 90, 0, "Hunter's Future Blade", relics = listOf(relic(1, "Set of Tomorrow", 2 to "1", 999 to "3"))))
        assertEquals("BrandNewPerson", synced.characters.single().key)
        assertEquals("HuntersFutureBlade", synced.weapons.single().key)
        assertEquals("SetOfTomorrow", synced.artifacts.single().setKey)
        assertEquals(emptyList(), synced.artifacts.single().substats)
        assertEquals(setOf("BrandNewPerson", "HuntersFutureBlade", "SetOfTomorrow"), synced.unknownKeys)
    }

    @Test fun `dolls from Wonderland are left out`() {
        val doll = person(10000118, "Manekina", "Pyro", 90, 0, "Dull Blade").replace(Regex(""""constellations":\[.*?],"skills""""), """"constellations":[],"skills"""")
        assertTrue("\"constellations\":[]" in doll)
        assertEquals(emptyList(), convert(doll).characters)
        assertEquals(emptyList(), convert(doll).weapons)
    }
}

class MergeTest {
    private fun synced(characters: List<OwnedCharacter>, weapons: List<OwnedWeapon> = emptyList(), artifacts: List<OwnedArtifact> = emptyList()) =
        SyncedAccount(characters, weapons, artifacts, emptySet())
    private val bennett = char("Bennett", 3)
    private fun flower(id: String, level: Int = 20, at: String? = null, vararg subs: Pair<String, Double>) =
        OwnedArtifact(id, "NoblesseOblige", Slot.flower, level, 5, "hp", subs.map { Substat(it.first, it.second) }, at)

    @Test fun `characters are updated, others kept`() {
        val merged = mergeSync(account(listOf(char("Bennett", 0), char("Xingqiu", 6))), synced(listOf(bennett, char("Nahida"))))
        assertEquals(mapOf("Bennett" to 3, "Xingqiu" to 6, "Nahida" to 0), merged.characters.associate { it.key to it.constellation })
    }

    @Test fun `syncing twice changes nothing`() {
        val sync = synced(listOf(bennett, char("Xingqiu")),
            listOf(weapon("h0", "AquilaFavonia", location = "Bennett"), weapon("h1", "AquilaFavonia", location = "Xingqiu")),
            listOf(flower("h0", 20, "Bennett", "atk_" to 5.8), flower("h1", 20, "Xingqiu", "atk_" to 5.8)))
        val once = mergeSync(Account(), sync)
        assertEquals(once, mergeSync(once, sync))
        assertEquals(2, once.weapons.size)
    }

    @Test fun `gear taken off becomes spare`() {
        val old = account(listOf(bennett), listOf(weapon("w1", "AquilaFavonia", location = "Bennett")), listOf(flower("a1", 20, "Bennett", "atk_" to 5.8)))
        val merged = mergeSync(old, synced(listOf(bennett), listOf(weapon("h0", "SapwoodBlade", location = "Bennett")), listOf(flower("h0", 20, "Bennett", "hp_" to 9.9))))
        assertEquals(mapOf("AquilaFavonia" to null, "SapwoodBlade" to "Bennett"), merged.weapons.associate { it.key to it.location })
        assertNull(merged.artifacts.single { it.id == "a1" }.location)
        assertEquals(merged.artifacts.size, merged.artifacts.map { it.id }.toSet().size)
    }

    @Test fun `known gear is recognised after it moved or was levelled`() {
        val old = account(listOf(bennett, char("Xingqiu")), listOf(weapon("w1", "AquilaFavonia", level = 80, location = "Xingqiu")),
            listOf(flower("a1", 4, null, "atk_" to 5.8, "hp_" to 4.1, "def_" to 5.0)))
        val merged = mergeSync(old, synced(listOf(bennett, char("Xingqiu")), listOf(weapon("h0", "AquilaFavonia", level = 90, location = "Bennett")),
            listOf(flower("h0", 20, "Bennett", "atk_" to 11.7, "hp_" to 4.1, "def_" to 5.0, "critRate_" to 3.9))))
        assertEquals(listOf("w1" to 90), merged.weapons.map { it.id to it.level })
        assertEquals("Bennett", merged.weapons.single().location)
        assertEquals(listOf("a1" to 20), merged.artifacts.map { it.id to it.level })
    }

    @Test fun `a better spare copy is not replaced by a worse new one`() {
        val old = account(listOf(bennett), listOf(weapon("w1", "AquilaFavonia", level = 90)))
        val merged = mergeSync(old, synced(listOf(bennett), listOf(weapon("h0", "AquilaFavonia", level = 1, location = "Bennett"))))
        assertEquals(setOf(90, 1), merged.weapons.map { it.level }.toSet())
    }

    @Test fun `swapping two copies of a weapon does not make a third`() {
        val people = listOf(bennett, char("Xingqiu"))
        val old = account(people, listOf(weapon("w0", "AquilaFavonia", 90, "Bennett"), weapon("w1", "AquilaFavonia", 20, "Xingqiu")))
        val merged = mergeSync(old, synced(people, listOf(weapon("h0", "AquilaFavonia", 20, "Bennett"), weapon("h1", "AquilaFavonia", 90, "Xingqiu"))))
        assertEquals(setOf(90 to "Xingqiu", 20 to "Bennett"), merged.weapons.map { it.level to it.location }.toSet())
        assertEquals(2, merged.weapons.size)
    }

    @Test fun `a weapon typed in with an older version is corrected too`() {
        val old = account(listOf(bennett), listOf(weapon("0b7c9a52-5a0e-4c43-9d5c-3f1f0f3f1a11", "AquilaFavonia", level = 90)))
        assertEquals(listOf(70), mergeSync(old, synced(listOf(bennett), listOf(weapon("h0", "AquilaFavonia", 70, "Bennett")))).weapons.map { it.level })
    }

    @Test fun `a weapon typed in by hand is corrected, not doubled`() {
        val old = account(listOf(bennett), listOf(weapon("w1", "AquilaFavonia", level = 90).copy(byHand = true)))
        val merged = mergeSync(old, synced(listOf(bennett), listOf(weapon("h0", "AquilaFavonia", level = 70, location = "Bennett"))))
        assertEquals(70, merged.weapons.single().level)
        assertFalse(merged.weapons.single().byHand)
    }

    @Test fun `rerolled substats are the same artifact`() {
        val old = account(listOf(bennett), emptyList(), listOf(flower("a1", 20, "Bennett", "atk_" to 15.0, "hp_" to 4.1)))
        val merged = mergeSync(old, synced(listOf(bennett), artifacts = listOf(flower("h0", 20, "Bennett", "atk_" to 5.8, "hp_" to 13.0))))
        assertEquals(5.8, merged.artifacts.single().substats.first().value)
    }

    @Test fun `gear follows the Traveler to another element`() {
        val old = account(listOf(char("TravelerGeo")), listOf(weapon("w1", "DullBlade", location = "TravelerGeo")))
        val merged = mergeSync(old, synced(listOf(char("TravelerPyro")), listOf(weapon("h0", "SapwoodBlade", location = "TravelerPyro"))))
        assertEquals(mapOf("DullBlade" to null, "SapwoodBlade" to "TravelerPyro"), merged.weapons.associate { it.key to it.location })
    }

    @Test fun `gear on characters HoYoLAB did not list stays put`() {
        val old = account(listOf(char("Xingqiu")), listOf(weapon("w1", "SapwoodBlade", location = "Xingqiu")))
        assertEquals("Xingqiu", mergeSync(old, synced(listOf(bennett))).weapons.single().location)
    }
}

class HoyolabClientTest {
    private val cookie = "ltuid_v2=123; ltmid_v2=m; ltoken_v2=t"
    private val sent = mutableListOf<HttpRequest>()
    private val replies = mutableMapOf<String, String>()
    private val client = HoyolabClient({ request ->
        sent += request
        replies.entries.firstOrNull { it.key in request.url }?.value ?: throw IOException("offline")
    }, now = { 1_700_000_000 })
    private fun ok(data: String) = """{"retcode":0,"message":"OK","data":$data}"""
    private fun bad(code: Int) = """{"retcode":$code,"message":"no","data":null}"""
    private fun failure(block: () -> Unit) = assertFailsWith<HoyolabException> { block() }.problem

    @Test fun `game accounts on global servers are listed`() {
        replies["getUserGameRolesByCookie"] = ok("""{"list":[
            {"game_biz":"hk4e_global","region":"os_asia","game_uid":"800000001","nickname":"Me","level":60,"region_name":"Asia Server"},
            {"game_biz":"hkrpg_global","region":"prod","game_uid":"1","nickname":"Rail","level":1,"region_name":"x"}]}""")
        assertEquals(listOf(GameAccount("800000001", "os_asia", "Me", 60, "Asia Server")), client.gameAccounts(cookie))
        assertEquals(cookie, sent.single().headers["Cookie"])
    }

    @Test fun `the profile card is used when the account list fails`() {
        replies["getUserGameRolesByCookie"] = bad(-100)
        replies["getUserGameRolesByLtoken"] = bad(-100)
        replies["getGameRecordCard?uid=123"] = ok("""{"list":[{"game_id":6,"game_role_id":"1","region":"x","nickname":"r","level":1,"region_name":"x"},
            {"game_id":2,"game_role_id":"600000001","region":"os_usa","nickname":"Me","level":55,"region_name":"America"}]}""")
        assertEquals("600000001", client.gameAccounts(cookie).single().uid)
    }

    @Test fun `characters are requested in English and signed`() {
        replies["character/list"] = ok(TWO_IDS)
        replies["character/detail"] = ok(detail(person(10000032, "Bennett", "Pyro", 90, 6, "Aquila Favonia")))
        val synced = client.characters(cookie, "800000001", "os_asia", miniPack)
        assertEquals("Bennett", synced.characters.single().key)
        val (list, detail) = sent
        assertEquals("""{"role_id":"800000001","server":"os_asia"}""", list.body)
        assertEquals("""{"role_id":"800000001","server":"os_asia","character_ids":[1,2]}""", detail.body)
        assertEquals("en-us", list.headers["x-rpc-language"])
        val (t, r, hash) = list.headers.getValue("DS").split(",")
        assertEquals("1700000000", t)
        assertTrue(Regex("[A-Za-z]{6}").matches(r))
        assertEquals(MessageDigest.getInstance("MD5").digest("salt=6s25p5ox5y14umn1p61aqyyvbvvl3lrt&t=$t&r=$r".toByteArray()).joinToString("") { "%02x".format(it) }, hash)
        assertTrue(sent.all { it.url.startsWith("https://") })
    }

    @Test fun `problems are told apart`() {
        val expected = mapOf(-100 to Problem.LoggedOut, 10001 to Problem.LoggedOut, -1071 to Problem.LoggedOut, 10103 to Problem.Other, 1034 to Problem.SecurityCheck, 5003 to Problem.SecurityCheck,
            10102 to Problem.Private, -110 to Problem.TooOften, 10101 to Problem.TooOften, -1 to Problem.Other)
        for ((code, problem) in expected) {
            replies["character/list"] = bad(code)
            assertEquals(problem, failure { client.characters(cookie, "1", "os_asia", miniPack) }, "$code")
        }
        replies.clear()
        assertEquals(Problem.Offline, failure { client.characters(cookie, "1", "os_asia", miniPack) })
        replies["character/list"] = "<html>Down for maintenance</html>"
        assertEquals(Problem.Other, failure { client.characters(cookie, "1", "os_asia", miniPack) })
        replies["character/list"] = ok("""{"list":[]}""")
        assertEquals(Problem.Other, failure { client.characters(cookie, "1", "os_asia", miniPack) })
    }

    @Test fun `only the needed cookies are kept`() {
        assertEquals("ltuid_v2=1; ltmid_v2=a; ltoken_v2=b=c", loginCookie("mi18nLang=en-us; ltoken_v2=b=c; cookie_token_v2=z; ltuid_v2=1; ltmid_v2=a"))
        assertEquals("ltuid=1; ltoken=b", loginCookie("ltoken=b; ltuid=1"))
        assertNull(loginCookie("ltuid_v2=1; ltmid_v2=a"))
        assertNull(loginCookie("ltoken_v2=; ltuid_v2=1; ltmid_v2=a"))
        assertNull(loginCookie(null))
    }
}

class WebHttpTest {
    @Test fun `redirects are not followed and errors still give their text`() {
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        val seen = mutableListOf<String>()
        server.createContext("/") { exchange ->
            seen += "${exchange.requestMethod} ${exchange.requestURI} ${exchange.requestHeaders.getFirst("Cookie")} ${exchange.requestBody.readBytes().decodeToString()}"
            if (exchange.requestURI.path == "/moved") exchange.responseHeaders.add("Location", "/elsewhere")
            val text = "reply".toByteArray()
            exchange.sendResponseHeaders(when (exchange.requestURI.path) { "/moved" -> 302; "/broken" -> 500; else -> 200 }, text.size.toLong())
            exchange.responseBody.use { it.write(text) }
        }
        server.start()
        try {
            val http = WebHttp("Test")
            val base = "http://127.0.0.1:${server.address.port}"
            for (path in listOf("/ok", "/moved", "/broken")) assertEquals("reply", http.send(HttpRequest(base + path, mapOf("Cookie" to "a=b"), "{}")))
            assertEquals(listOf("POST /ok a=b {}", "POST /moved a=b {}", "POST /broken a=b {}"), seen)
        } finally {
            server.stop(0)
        }
    }
}
