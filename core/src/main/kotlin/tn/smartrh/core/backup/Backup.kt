package tn.smartrh.core.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import tn.smartrh.core.security.Crypto
import tn.smartrh.core.store.DocStore
import tn.smartrh.core.store.StoredDoc
import tn.smartrh.core.util.BusinessException
import tn.smartrh.core.util.Hash
import tn.smartrh.core.util.SmartJson
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.time.LocalDateTime
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Serializable
data class BackupManifest(val app: String, val formatVersion: Int, val createdAt: String, val deviceId: String, val documents: Int, val sha256: String)

/**
 * Sauvegarde chiffrée : JSON → GZIP → AES-256-GCM (clé dérivée du mot de passe par PBKDF2, 120 000 itérations).
 * Format : "SRHB" | version(1) | sel(16) | longueur manifeste(4) | manifeste JSON | données chiffrées.
 * Le manifeste est authentifié (AAD) : toute modification du fichier est détectée.
 */
object BackupService {
    private val MAGIC = "SRHB".toByteArray()
    private const val VERSION: Byte = 1

    fun create(store: DocStore, password: String, deviceId: String, excludeCollections: Set<String> = emptySet()): ByteArray {
        if (password.length < 8) throw BusinessException("Mot de passe de sauvegarde : 8 caractères minimum.")
        val docs = store.allDocs().filter { it.collection !in excludeCollections }
        val json = SmartJson.encodeToString(ListSerializer(StoredDoc.serializer()), docs).toByteArray(Charsets.UTF_8)
        val gz = ByteArrayOutputStream().also { GZIPOutputStream(it).use { g -> g.write(json) } }.toByteArray()
        val manifest = BackupManifest("Smart RH & Payroll 2027", 1, LocalDateTime.now().toString(), deviceId, docs.size, Hash.sha256(json))
        val mBytes = SmartJson.encodeToString(BackupManifest.serializer(), manifest).toByteArray(Charsets.UTF_8)
        val salt = Crypto.randomBytes(16)
        val key = Crypto.deriveKey(password.toCharArray(), salt)
        val enc = Crypto.encrypt(key, gz, aad = mBytes)
        return ByteArrayOutputStream().apply {
            write(MAGIC); write(VERSION.toInt()); write(salt); write(ByteBuffer.allocate(4).putInt(mBytes.size).array()); write(mBytes); write(enc)
        }.toByteArray()
    }

    fun readManifest(data: ByteArray): BackupManifest {
        check(data)
        val len = ByteBuffer.wrap(data, 21, 4).int
        return SmartJson.decodeFromString(BackupManifest.serializer(), String(data, 25, len, Charsets.UTF_8))
    }

    private fun check(data: ByteArray) {
        if (data.size < 25 || !data.copyOfRange(0, 4).contentEquals(MAGIC)) throw BusinessException("Ce fichier n'est pas une sauvegarde Smart RH.")
        if (data[4] != VERSION) throw BusinessException("Version de sauvegarde non prise en charge.")
    }

    fun decrypt(data: ByteArray, password: String): List<StoredDoc> {
        check(data)
        val salt = data.copyOfRange(5, 21)
        val len = ByteBuffer.wrap(data, 21, 4).int
        val mBytes = data.copyOfRange(25, 25 + len)
        val manifest = SmartJson.decodeFromString(BackupManifest.serializer(), String(mBytes, Charsets.UTF_8))
        val key = Crypto.deriveKey(password.toCharArray(), salt)
        val gz = try { Crypto.decrypt(key, data.copyOfRange(25 + len, data.size), aad = mBytes) }
            catch (e: Exception) { throw BusinessException("Mot de passe incorrect ou sauvegarde altérée.") }
        val json = GZIPInputStream(ByteArrayInputStream(gz)).use { it.readBytes() }
        if (Hash.sha256(json) != manifest.sha256) throw BusinessException("Empreinte de la sauvegarde invalide.")
        return SmartJson.decodeFromString(ListSerializer(StoredDoc.serializer()), String(json, Charsets.UTF_8))
    }

    /** Restauration complète : vérifie d'abord tout le fichier, puis remplace le contenu de la base. */
    fun restore(store: DocStore, data: ByteArray, password: String): Int {
        val docs = decrypt(data, password)
        store.clearAll()
        docs.sortedBy { it.seq }.forEach { store.upsertRaw(it) }
        return docs.size
    }
}
