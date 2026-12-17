package tn.smartrh.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Clé de chiffrement des données (DEK, AES-256) générée aléatoirement, elle-même chiffrée par une clé
 * matérielle non exportable de l'Android Keystore (KEK). La DEK n'est jamais écrite en clair.
 */
object KeyManager {
    private const val KEK_ALIAS = "smart_rh_kek_v1"
    private const val PREFS = "smart_rh_keys"
    private const val WRAPPED = "dek_wrapped"

    @Volatile private var dek: ByteArray? = null

    private fun kek(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEK_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(KEK_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        return gen.generateKey()
    }

    @Synchronized
    fun dataKey(ctx: Context): ByteArray {
        dek?.let { return it }
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(WRAPPED, null)
        val key = if (stored != null) {
            val data = Base64.decode(stored, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, kek(), GCMParameterSpec(128, data, 0, 12))
            c.doFinal(data, 12, data.size - 12)
        } else {
            val k = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, kek())
            val wrapped = c.iv + c.doFinal(k)
            prefs.edit().putString(WRAPPED, Base64.encodeToString(wrapped, Base64.NO_WRAP)).apply()
            k
        }
        dek = key
        return key
    }
}
