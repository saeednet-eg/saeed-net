package com.saeed.idscan
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
/**
 * Small encrypted store for the card text (names, mobiles, national ids).
 *
 * The key lives in the Android keystore and never leaves it, so a copy of the app's files
 * is not readable on its own. If the keystore is unavailable the data is still written, in
 * plain text inside app-private storage, so the app never loses the user's records.
 */
object SecureStore {
    private const val ALIAS = "idscan_data_key"
    private const val PREFIX = "enc1:"
    /** The keystore key, fetched once per process: a keystore hit on every read was freezing the UI. */
    @Volatile private var cachedKey: SecretKey? = null

    private fun key(): SecretKey? {
        cachedKey?.let { return it }
        synchronized(this) {
            cachedKey?.let { return it }
            val k = try {
                val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: run {
                    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                    generator.init(
                        KeyGenParameterSpec.Builder(
                            ALIAS,
                            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                        )
                            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                            .setKeySize(256)
                            .build()
                    )
                    generator.generateKey()
                }
            } catch (t: Throwable) {
                null
            }
            if (k != null) cachedKey = k
            return k
        }
    }

    fun write(context: Context, file: File, text: String) {
        file.parentFile?.mkdirs()
        val secret = key()
        if (secret == null) {
            file.writeText(text)
            return
        }
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secret)
            val body = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
            val packed = ByteArray(cipher.iv.size + body.size)
            System.arraycopy(cipher.iv, 0, packed, 0, cipher.iv.size)
            System.arraycopy(body, 0, packed, cipher.iv.size, body.size)
            file.writeText(PREFIX + Base64.encodeToString(packed, Base64.NO_WRAP))
        } catch (t: Throwable) {
            file.writeText(text)
        }
    }
    fun read(file: File): String? {
        if (!file.exists()) return null
        return try {
            val raw = file.readText()
            if (!raw.startsWith(PREFIX)) return raw
            val secret = key() ?: return null
            val packed = Base64.decode(raw.removePrefix(PREFIX), Base64.NO_WRAP)
            if (packed.size <= 12) return null
            val iv = packed.copyOfRange(0, 12)
            val body = packed.copyOfRange(12, packed.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        } catch (t: Throwable) {
            null
        }
    }
}
