package app.genshinteams

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.genshinteams.engine.hoyolab.GameAccount
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Who is logged in to HoYoLAB. [cookie] is as good as a password, so it must never be logged or exported. */
@Serializable
class Session(val cookie: String, val account: GameAccount, val lastSync: Long? = null)

interface Vault {
    fun lock(data: ByteArray): ByteArray
    fun unlock(data: ByteArray): ByteArray
}

/** Encrypts with a key that Android never lets out of the phone's keystore. */
object KeystoreVault : Vault {
    private const val STORE = "AndroidKeyStore"
    private const val ALIAS = "hoyolab-session"
    private const val CIPHER = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec) }.generateKey()
    }

    override fun lock(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return cipher.iv + cipher.doFinal(data)
    }

    override fun unlock(data: ByteArray): ByteArray {
        if (data.size <= IV_BYTES) throw GeneralSecurityException("Too short")
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES)) }
        return cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
    }
}

/** Keeps the login in [dir], which must stay out of backups. */
class SessionStore(dir: File, private val vault: Vault) {
    private val file = File(dir, "hoyolab-session")
    private val json = Json { ignoreUnknownKeys = true }

    /** Null when nobody is logged in, or when the saved login can't be read any more. */
    fun load(): Session? = try {
        if (file.exists()) json.decodeFromString(Session.serializer(), vault.unlock(file.readBytes()).decodeToString()) else null
    } catch (e: GeneralSecurityException) { null } catch (e: ProviderException) { null } catch (e: IOException) { null } catch (e: IllegalArgumentException) { null }

    /** Throws IOException when it can't be saved. */
    fun save(session: Session) {
        val locked = try {
            vault.lock(json.encodeToString(Session.serializer(), session).encodeToByteArray())
        } catch (e: GeneralSecurityException) { throw IOException(e) } catch (e: ProviderException) { throw IOException(e) }
        file.writeBytes(locked)
    }

    fun clear() {
        if (!file.delete() && file.exists()) throw IOException("Couldn't erase the login")
    }
}
