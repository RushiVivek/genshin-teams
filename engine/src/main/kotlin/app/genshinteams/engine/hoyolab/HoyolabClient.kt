package app.genshinteams.engine.hoyolab

import app.genshinteams.engine.pack.Pack
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom

class HttpRequest(val url: String, val headers: Map<String, String>, val body: String?)

/** Sends one request and returns the reply's text. Throws IOException when there is none. */
fun interface Http { fun send(request: HttpRequest): String }

/** [Other] is explained by the exception's message. */
enum class Problem { LoggedOut, SecurityCheck, Private, TooOften, Offline, Other }

class HoyolabException(val problem: Problem, message: String) : Exception(message)

@Serializable
data class GameAccount(val uid: String, val server: String, val nickname: String, val level: Int, val serverName: String)

private const val ROLES = "https://api-os-takumi.mihoyo.com/binding/api/getUserGameRolesByCookie?game_biz=hk4e_global"
private const val ROLES_BY_LTOKEN = "https://api-account-os.hoyolab.com/binding/api/getUserGameRolesByLtoken?game_biz=hk4e_global"
private const val CARD = "https://bbs-api-os.hoyolab.com/game_record/card/wapi/getGameRecordCard?uid="
private const val RECORD = "https://sg-public-api.hoyolab.com/event/game_record/genshin/api/character/"
private val GLOBAL_SERVERS = setOf("os_usa", "os_euro", "os_asia", "os_cht")
private const val GENSHIN = 2

/** HoYoLAB's web pages sign their requests with this. It is the same for everyone. */
private const val SALT = "6s25p5ox5y14umn1p61aqyyvbvvl3lrt"

@Serializable private data class Reply(val retcode: Int, val message: String = "", val data: JsonElement? = null)
@Serializable private data class Role(
    @SerialName("game_uid") val uid: String, val region: String, val nickname: String = "", val level: Int = 0, @SerialName("region_name") val regionName: String = "",
)
@Serializable private data class Card(
    @SerialName("game_id") val game: Int, @SerialName("game_role_id") val uid: String, val region: String, val nickname: String = "", val level: Int = 0,
    @SerialName("region_name") val regionName: String = "",
)
@Serializable private data class Listed<T>(val list: List<T> = emptyList())
@Serializable private data class Id(val id: Int)

private fun cookies(header: String) = header.split(';').mapNotNull { part ->
    val name = part.substringBefore('=').trim()
    part.substringAfter('=', "").trim().ifEmpty { null }?.let { name to it }
}.toMap()

/** The part of the browser's cookies that shows who is logged in, or null while nobody is. Nothing else is kept. */
fun loginCookie(header: String?): String? {
    val all = cookies(header ?: return null)
    val names = listOf(listOf("ltuid_v2", "ltmid_v2", "ltoken_v2"), listOf("ltuid", "ltoken")).firstOrNull { all.keys.containsAll(it) } ?: return null
    return names.joinToString("; ") { "$it=${all[it]}" }
}

/** Requests follow genshin.py. All calls block. */
class HoyolabClient(private val http: Http, private val pack: Pack, private val now: () -> Long = { System.currentTimeMillis() / 1000 }) {
    private val random = SecureRandom()

    /** HoYoLAB has several lists, and which one accepts a login varies. The card comes last because it shows one account per game. */
    fun gameAccounts(cookie: String): List<GameAccount> {
        val roles = { url: String -> read(call(url, cookie), Role.serializer()).map { GameAccount(it.uid, it.region, it.nickname, it.level, it.regionName) } }
        val id = cookies(cookie).let { it["ltuid_v2"] ?: it["ltuid"] }
        val lists = listOf(
            { roles(ROLES) }, { roles(ROLES_BY_LTOKEN) },
            { read(call(CARD + id, cookie), Card.serializer()).filter { it.game == GENSHIN }.map { GameAccount(it.uid, it.region, it.nickname, it.level, it.regionName) } },
        )
        lists.forEachIndexed { i, list ->
            try {
                return list().filter { it.server in GLOBAL_SERVERS }
            } catch (e: HoyolabException) {
                if (e.problem == Problem.Offline || i == lists.lastIndex) throw e
            }
        }
        error("The last list returns or throws")
    }

    fun characters(cookie: String, uid: String, server: String): SyncedAccount {
        val who = mapOf("role_id" to JsonPrimitive(uid), "server" to JsonPrimitive(server))
        val ids = read(call(RECORD + "list", cookie, JsonObject(who)), Id.serializer()).map { JsonPrimitive(it.id) }
        if (ids.isEmpty()) throw HoyolabException(Problem.Other, "HoYoLAB didn't list any characters.")
        val detail = call(RECORD + "detail", cookie, JsonObject(who + ("character_ids" to JsonArray(ids))))
        val synced = readable { convert(lenient.decodeFromJsonElement(DetailReply.serializer(), detail), pack) }
        if (synced.characters.isEmpty()) throw HoyolabException(Problem.Other, "HoYoLAB didn't list any characters.")
        return synced
    }

    private fun <T> read(data: JsonElement, item: kotlinx.serialization.KSerializer<T>): List<T> =
        readable { lenient.decodeFromJsonElement(Listed.serializer(item), data).list }

    private fun call(url: String, cookie: String, body: JsonObject? = null): JsonElement {
        val headers = mapOf(
            "Cookie" to cookie, "DS" to signature(), "x-rpc-app_version" to "1.5.0", "x-rpc-client_type" to "5",
            "x-rpc-language" to "en-us", "x-rpc-lang" to "en-us", "Origin" to "https://act.hoyolab.com", "Referer" to "https://act.hoyolab.com/",
        )
        val text = try {
            http.send(HttpRequest(url, headers, body?.toString()))
        } catch (e: IOException) {
            throw HoyolabException(Problem.Offline, "Couldn't reach HoYoLAB. Check your connection and try again.")
        }
        val reply = readable { lenient.decodeFromString(Reply.serializer(), text) }
        if (reply.retcode != 0) throw problem(reply)
        return reply.data ?: JsonObject(emptyMap())
    }

    private fun <T> readable(read: () -> T): T = try {
        read()
    } catch (e: IllegalArgumentException) { // includes SerializationException
        throw HoyolabException(Problem.Other, "HoYoLAB sent something this app can't read. It may be down, or the app may need an update.")
    }

    private fun problem(reply: Reply) = when (reply.retcode) {
        -100, -1071, 10001 -> HoyolabException(Problem.LoggedOut, "Your HoYoLAB login has expired. Log in again.")
        1034, 5003, 10035, 10041 -> HoyolabException(Problem.SecurityCheck, "HoYoLAB wants a security check. Open your Battle Chronicle in the HoYoLAB app, then sync again.")
        10103 -> HoyolabException(Problem.Other, "This login has no HoYoLAB profile yet. Open HoYoLAB once to set it up, then try again.")
        10102 -> HoyolabException(Problem.Private, "Your Battle Chronicle is private. Turn on character details in HoYoLAB's settings, then sync again.")
        -110, 1028, 10101 -> HoyolabException(Problem.TooOften, "HoYoLAB is getting too many requests. Wait a while, then sync again.")
        else -> HoyolabException(Problem.Other, "HoYoLAB couldn't do that right now (code ${reply.retcode}). Try again later.")
    }

    private fun signature(): String {
        val time = now()
        val letters = String(CharArray(6) { LETTERS[random.nextInt(LETTERS.length)] })
        val hash = MessageDigest.getInstance("MD5").digest("salt=$SALT&t=$time&r=$letters".toByteArray())
        return "$time,$letters,${hash.joinToString("") { "%02x".format(it) }}"
    }

    private companion object { const val LETTERS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ" }
}

/** The real thing. Redirects aren't followed, so the login only goes where it was meant to. */
class WebHttp(private val userAgent: String) : Http {
    override fun send(request: HttpRequest): String {
        val connection = URI(request.url).toURL().openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", userAgent)
            connection.setRequestProperty("Accept", "application/json")
            request.headers.forEach(connection::setRequestProperty)
            request.body?.let { body ->
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val stream = if (connection.responseCode >= 400) connection.errorStream else connection.inputStream
            return stream?.use { it.readBytes().decodeToString() }.orEmpty()
        } finally {
            connection.disconnect()
        }
    }
}
