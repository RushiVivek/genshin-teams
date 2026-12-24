package app.genshinteams

import app.genshinteams.engine.hoyolab.Http
import app.genshinteams.engine.hoyolab.HttpRequest
import java.io.IOException

const val LOGIN = "ltuid_v2=1; ltmid_v2=m; ltoken_v2=made-up"

object PlainVault : Vault {
    override fun lock(data: ByteArray) = data.reversedArray()
    override fun unlock(data: ByteArray) = data.reversedArray()
}

/** Answers like HoYoLAB, with a made-up account. */
class FakeHoyolab : Http {
    var accounts = listOf("800000001" to "os_asia")
    var constellation = 1
    var code = 0
    /** Only addresses with this in them fail with [code]. */
    var failFrom = ""
    var offline = false
    /** Runs while a request is on its way. */
    var during: (String) -> Unit = {}
    /** Runs once a failing reply is ready. */
    var after: () -> Unit = {}
    val bodies = mutableListOf<String>()

    override fun send(request: HttpRequest): String {
        bodies += request.body.orEmpty()
        during(request.url)
        if (offline) throw IOException("offline")
        if (code != 0 && failFrom in request.url) return """{"retcode":$code,"message":"","data":null}""".also { after() }
        val data = when {
            "getUserGameRoles" in request.url -> accounts.joinToString(",", "{\"list\":[", "]}") { (uid, server) ->
                """{"game_biz":"hk4e_global","region":"$server","game_uid":"$uid","nickname":"Tester","level":60,"region_name":"Server $server"}"""
            }
            "character/list" in request.url -> """{"list":[{"id":1},{"id":2}]}"""
            else -> """{"list":[${person("Bennett", "Pyro", constellation, "Aquila Favonia")},${person("Odette", "Cryo", 0, "Dull Blade")}]}"""
        }
        return """{"retcode":0,"message":"OK","data":$data}"""
    }

    private fun person(name: String, element: String, constellation: Int, weapon: String) = """{"base":{"id":1,"name":"$name","element":"$element","level":90,
        "actived_constellation_num":$constellation},"weapon":{"name":"$weapon","level":90,"promote_level":6,"affix_level":1},"relics":[],
        "constellations":[{"pos":1,"is_actived":true,"effect":""}],"skills":[{"skill_type":1,"name":"a","level":9},{"skill_type":1,"name":"b","level":9},{"skill_type":1,"name":"c","level":9}]}"""
}
