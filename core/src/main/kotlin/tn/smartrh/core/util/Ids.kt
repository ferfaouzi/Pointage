package tn.smartrh.core.util

import java.security.MessageDigest
import java.util.UUID

object Ids {
    fun new(): String = UUID.randomUUID().toString()
}

object Hash {
    fun sha256(text: String): String = sha256(text.toByteArray(Charsets.UTF_8))
    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

/** Erreur métier affichable à l'utilisateur (message en français). */
open class BusinessException(message: String) : RuntimeException(message)
class AccessDeniedException(message: String) : BusinessException(message)
class PeriodLockedException(message: String) : BusinessException(message)
