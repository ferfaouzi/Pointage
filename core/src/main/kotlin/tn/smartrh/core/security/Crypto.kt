package tn.smartrh.core.security

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Chiffrement AES-256-GCM (authentifié) et dérivation de clé PBKDF2-HMAC-SHA256.
 * Utilisé pour les sauvegardes, les champs sensibles et les mots de passe.
 */
object Crypto {
    private val rnd = SecureRandom()
    const val PBKDF2_ITERATIONS = 120_000
    private const val GCM_TAG_BITS = 128

    fun randomBytes(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }

    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    /** Résultat : IV(12) || chiffré+tag. */
    fun encrypt(key: ByteArray, plain: ByteArray, aad: ByteArray? = null): ByteArray {
        val iv = randomBytes(12)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad != null) c.updateAAD(aad)
        return iv + c.doFinal(plain)
    }

    fun decrypt(key: ByteArray, data: ByteArray, aad: ByteArray? = null): ByteArray {
        require(data.size > 12 + 16) { "Données chiffrées invalides" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, data, 0, 12))
        if (aad != null) c.updateAAD(aad)
        return c.doFinal(data, 12, data.size - 12)
    }

    fun encryptString(key: ByteArray, text: String): String =
        Base64.getEncoder().encodeToString(encrypt(key, text.toByteArray(Charsets.UTF_8)))

    fun decryptString(key: ByteArray, b64: String): String =
        String(decrypt(key, Base64.getDecoder().decode(b64)), Charsets.UTF_8)

    /** Format : pbkdf2$iterations$saltB64$hashB64 */
    fun hashPassword(password: String, iterations: Int = PBKDF2_ITERATIONS): String {
        val salt = randomBytes(16)
        val h = deriveKey(password.toCharArray(), salt, iterations)
        val e = Base64.getEncoder()
        return "pbkdf2$$iterations$${e.encodeToString(salt)}$${e.encodeToString(h)}"
    }

    fun verifyPassword(password: String, stored: String): Boolean {
        val parts = stored.split('$')
        if (parts.size != 4 || parts[0] != "pbkdf2") return false
        val d = Base64.getDecoder()
        val h = deriveKey(password.toCharArray(), d.decode(parts[2]), parts[1].toInt())
        return java.security.MessageDigest.isEqual(h, d.decode(parts[3]))
    }
}
