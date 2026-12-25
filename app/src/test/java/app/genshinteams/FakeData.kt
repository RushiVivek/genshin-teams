package app.genshinteams

import app.genshinteams.engine.pack.Pack
import app.genshinteams.engine.update.Found
import java.io.IOException

/** The shipped data with one more character, who plays like Bennett. */
val newerPack: Pack = realPack.copy(
    version = "new", built = realPack.built + 1,
    characters = realPack.characters + ("Danica" to realPack.characters.getValue("Bennett").copy(name = "Danica")),
    builds = realPack.builds + ("Danica" to realPack.builds.getValue("Bennett")),
    pairScores = realPack.pairScores + ("Danica" to realPack.pairScores.getValue("Bennett")),
)

class FakeData : DataCheck {
    /** Null means offline. */
    var found: Found? = Found(null, null, false)
    val asked = mutableListOf<String>()

    override fun check(current: Pack): Found {
        asked += current.version
        return found ?: throw IOException("offline")
    }
}
