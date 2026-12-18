package vn.aio.core.storage

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts/decrypts small secrets. Output = IV (12 bytes) + ciphertext with GCM tag. */
interface Crypto {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(data: ByteArray): ByteArray
}

/**
 * AES-256-GCM with a non-exportable key held by Android Keystore (hardware-backed where the TV box
 * has a TEE). The key never leaves the Keystore, so tokens copied out of app storage are useless.
 */
class KeystoreCrypto(private val alias: String = "aio_tv_tokens") : Crypto {
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    override fun encrypt(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(plain)
    }

    override fun decrypt(data: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        return c.doFinal(data, 12, data.size - 12)
    }
}

/**
 * Key-value store for provider sessions and tokens. Values are encrypted with [Crypto] before they
 * reach disk; nothing is stored in plaintext and nothing is synced to any AIO TV server.
 * Passwords are never stored: providers keep only the tokens their login returns.
 */
class SecureStore(private val backing: Backing, private val crypto: Crypto) {

    /** Persistence of the encrypted strings (SharedPreferences on device, a map in tests). */
    interface Backing {
        fun get(key: String): String?
        fun put(key: String, value: String?)
        fun keys(): Set<String>
    }

    class PrefsBacking(private val sp: SharedPreferences) : Backing {
        override fun get(key: String) = sp.getString(key, null)
        override fun put(key: String, value: String?) {
            sp.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
        }
        override fun keys(): Set<String> = sp.all.keys
    }

    fun put(key: String, value: String?) {
        if (value == null) { backing.put(key, null); return }
        backing.put(key, hex(crypto.encrypt(value.toByteArray())))
    }

    /** Returns null when missing or when it can no longer be decrypted (e.g. Keystore key reset). */
    fun get(key: String): String? = backing.get(key)?.let { s ->
        runCatching { String(crypto.decrypt(unhex(s))) }.getOrNull()
    }

    fun remove(prefix: String) = backing.keys().filter { it.startsWith(prefix) }.forEach { backing.put(it, null) }

    companion object {
        internal fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        internal fun unhex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

        fun create(ctx: Context) = SecureStore(
            PrefsBacking(ctx.getSharedPreferences("aio_secure", Context.MODE_PRIVATE)), KeystoreCrypto()
        )
    }
}
