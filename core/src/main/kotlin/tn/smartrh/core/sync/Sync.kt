package tn.smartrh.core.sync

import kotlinx.serialization.Serializable
import tn.smartrh.core.store.DocStore
import tn.smartrh.core.store.StoredDoc

/**
 * Mode 2 : synchronisation multi-appareils. Chaque appareil reste autonome (mode 1) et échange
 * périodiquement ses changements avec le serveur central.
 * Les collections locales (biométrie, secrets de l'appareil) ne quittent JAMAIS l'appareil.
 */
object SyncPolicy {
    /** Collections jamais synchronisées. */
    val LOCAL_ONLY = setOf("device_biometric", "device_secrets", "device_settings")
    /** Collections immuables une fois écrites côté serveur si clôturées. */
    const val PAYSLIPS = "payslips"
    const val PERIODS = "periods"
    fun syncable(collection: String) = collection !in LOCAL_ONLY
}

@Serializable
data class PushRequest(val deviceId: String, val docs: List<StoredDoc>)

@Serializable
data class PushResponse(val accepted: Int, val conflicts: List<StoredDoc>, val rejected: List<String>, val serverSeq: Long)

@Serializable
data class PullResponse(val docs: List<StoredDoc>, val serverSeq: Long)

/** Logique serveur indépendante du transport (testable). */
class SyncServerCore(private val store: DocStore) {

    private fun isLocked(existing: StoredDoc?): Boolean {
        if (existing == null) return false
        if (existing.collection == SyncPolicy.PAYSLIPS && existing.json.contains("\"status\":\"CLOTURE\"")) return true
        if (existing.collection == SyncPolicy.PERIODS && existing.json.contains("\"status\":\"CLOTUREE\"")) return true
        return false
    }

    @Synchronized
    fun push(req: PushRequest): PushResponse {
        var accepted = 0
        val conflicts = mutableListOf<StoredDoc>()
        val rejected = mutableListOf<String>()
        for (d in req.docs) {
            if (!SyncPolicy.syncable(d.collection)) { rejected += "${d.collection}/${d.id} : donnée locale non synchronisable"; continue }
            val cur = store.rawGet(d.collection, d.id)
            when {
                isLocked(cur) && cur!!.json != d.json -> { rejected += "${d.collection}/${d.id} : période clôturée, modification refusée"; conflicts += cur }
                cur != null && cur.version > d.version -> conflicts += cur
                cur != null && cur.version == d.version && cur.json != d.json && cur.deviceId != d.deviceId -> conflicts += cur
                else -> { store.upsertRaw(d.copy(version = maxOf(d.version, (cur?.version ?: 0) + if (cur != null && cur.version == d.version) 1 else 0))); accepted++ }
            }
        }
        return PushResponse(accepted, conflicts, rejected, store.maxSeq())
    }

    fun pull(since: Long, deviceId: String): PullResponse =
        PullResponse(store.changesSince(since).filter { SyncPolicy.syncable(it.collection) && it.deviceId != deviceId }, store.maxSeq())
}

/** Côté appareil : prépare les envois et applique les réceptions. Le transport HTTP est fourni par l'application. */
class SyncClientCore(private val store: DocStore, private val deviceId: String) {
    fun outgoing(sinceLocalSeq: Long): List<StoredDoc> =
        store.changesSince(sinceLocalSeq).filter { SyncPolicy.syncable(it.collection) }

    /** Applique les documents reçus du serveur (le serveur fait foi en cas de conflit). */
    fun applyIncoming(docs: List<StoredDoc>): Int {
        var n = 0
        for (d in docs) {
            if (!SyncPolicy.syncable(d.collection)) continue
            val cur = store.rawGet(d.collection, d.id)
            if (cur == null || cur.version <= d.version) { store.upsertRaw(d); n++ }
        }
        return n
    }
}
