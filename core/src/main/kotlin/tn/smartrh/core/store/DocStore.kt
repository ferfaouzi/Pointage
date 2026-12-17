package tn.smartrh.core.store

import kotlinx.serialization.Contextual
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import tn.smartrh.core.util.SmartJson
import java.time.LocalDateTime

/** Document stocké : toutes les données métier sont des documents JSON versionnés (base locale, serveur, sauvegarde). */
@Serializable
data class StoredDoc(
    val collection: String,
    val id: String,
    val json: String,
    val version: Long = 1,
    @Contextual val updatedAt: LocalDateTime = LocalDateTime.now(),
    val updatedBy: String = "",
    val deviceId: String = "",
    val deleted: Boolean = false,
    /** Numéro de séquence local (ordre des changements, pour la synchronisation). */
    val seq: Long = 0,
)

class Col<T>(val name: String, val serializer: KSerializer<T>, val idOf: (T) -> String, val syncable: Boolean = true) {
    fun encode(v: T): String = SmartJson.encodeToString(serializer, v)
    fun decode(s: String): T = SmartJson.decodeFromString(serializer, s)
}

interface DocStore {
    fun raw(collection: String): List<StoredDoc>
    fun rawGet(collection: String, id: String): StoredDoc?
    /** Écrit un document en incrémentant sa version ; retourne le document stocké. */
    fun write(collection: String, id: String, json: String, user: String, deviceId: String, deleted: Boolean = false): StoredDoc
    /** Écrit un document tel quel (restauration, réception de synchronisation). */
    fun upsertRaw(doc: StoredDoc)
    fun changesSince(seq: Long): List<StoredDoc>
    fun maxSeq(): Long
    fun clearAll()
    fun allDocs(): List<StoredDoc>

    fun <T> list(c: Col<T>): List<T> = raw(c.name).filter { !it.deleted }.map { c.decode(it.json) }
    fun <T> get(c: Col<T>, id: String): T? = rawGet(c.name, id)?.takeIf { !it.deleted }?.let { c.decode(it.json) }
    fun <T> put(c: Col<T>, v: T, user: String, deviceId: String): StoredDoc = write(c.name, c.idOf(v), c.encode(v), user, deviceId)
    fun <T> remove(c: Col<T>, id: String, user: String, deviceId: String) {
        val cur = rawGet(c.name, id) ?: return
        write(c.name, id, cur.json, user, deviceId, deleted = true)
    }
}

class InMemoryDocStore : DocStore {
    private val docs = LinkedHashMap<Pair<String, String>, StoredDoc>()
    private var seq = 0L

    @Synchronized override fun raw(collection: String) = docs.values.filter { it.collection == collection }
    @Synchronized override fun rawGet(collection: String, id: String) = docs[collection to id]
    @Synchronized override fun write(collection: String, id: String, json: String, user: String, deviceId: String, deleted: Boolean): StoredDoc {
        val cur = docs[collection to id]
        val d = StoredDoc(collection, id, json, (cur?.version ?: 0) + 1, LocalDateTime.now(), user, deviceId, deleted, ++seq)
        docs[collection to id] = d
        return d
    }
    @Synchronized override fun upsertRaw(doc: StoredDoc) { docs[doc.collection to doc.id] = doc.copy(seq = ++seq) }
    @Synchronized override fun changesSince(seq: Long) = docs.values.filter { it.seq > seq }.sortedBy { it.seq }
    @Synchronized override fun maxSeq() = seq
    @Synchronized override fun clearAll() { docs.clear() }
    @Synchronized override fun allDocs() = docs.values.toList()
}
