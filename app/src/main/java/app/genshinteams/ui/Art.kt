package app.genshinteams.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import app.genshinteams.engine.model.Slot
import app.genshinteams.engine.pack.Pack
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

/** Where game data newer than the app is kept. It can be downloaded again, so it stays out of backups. */
fun downloadedData(context: Context) = File(context.noBackupFilesDir, "data")

/** The pictures shipped with the app, and downloaded ones for what came later. They are small enough to read while drawing. */
private object Art {
    private val kept = object : LruCache<String, ImageBitmap>(32 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024
    }

    fun load(context: Context, path: String): ImageBitmap? = kept[path] ?: try {
        open(context, path)?.use(BitmapFactory::decodeStream)?.asImageBitmap()?.also { kept.put(path, it) }
    } catch (e: IOException) { null }

    private fun open(context: Context, path: String): InputStream? = try {
        context.assets.open("art/$path.webp")
    } catch (e: FileNotFoundException) {
        File(downloadedData(context), "art/$path.webp").takeIf { it.exists() }?.inputStream()
    }
}

@Composable
private fun art(path: String): ImageBitmap? {
    val context = LocalContext.current
    return remember(path) { Art.load(context, path) }
}

/** A character on their element's colour. Names are always written next to it, so it has no description. */
@Composable
fun Portrait(key: String, pack: Pack, modifier: Modifier = Modifier) {
    val info = pack.characters[key]
    Box(modifier.background(elementColor(info?.element.orEmpty())), Alignment.Center) {
        val picture = art("character/$key")
        if (picture != null) Image(picture, null, Modifier.fillMaxSize(), Alignment.TopCenter, ContentScale.Crop)
        else Text(pack.characterName(key).take(1), color = Color.White, style = MaterialTheme.typography.titleLarge)
    }
}

/** The character's name card art. Nothing is drawn when there is none. */
@Composable
fun NameCard(key: String, modifier: Modifier = Modifier) {
    art("card/$key")?.let { Image(it, null, modifier, contentScale = ContentScale.Crop) }
}

@Composable
fun WeaponPicture(key: String, modifier: Modifier = Modifier) = Picture("item/$key", modifier)

@Composable
fun ArtifactPicture(set: String, slot: Slot, modifier: Modifier = Modifier) = Picture("item/$set-${slot.name}", modifier)

@Composable
private fun Picture(path: String, modifier: Modifier) =
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) { art(path)?.let { Image(it, null, Modifier.fillMaxSize()) } }
