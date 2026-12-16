package tn.smartrh.core.security

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import tn.smartrh.core.util.Hash
import java.time.LocalDateTime

@Serializable
data class AuditEntry(
    val seq: Long,
    @Contextual val at: LocalDateTime,
    val userId: String,
    val userName: String,
    val action: String,
    val entity: String,
    val entityId: String,
    val details: String,
    val deviceId: String,
    val prevHash: String,
    val hash: String,
) {
    fun computeHash(): String = Hash.sha256("$seq|$at|$userId|$action|$entity|$entityId|$details|$deviceId|$prevHash")
}

/**
 * Journal d'audit en ajout seul, chaîné par hachage SHA-256.
 * Chaîne indépendante par appareil (mode multi-appareils). Aucune méthode de modification ou de suppression n'est exposée ; toute altération
 * de la base est détectée par [verify].
 */
class AuditLog(private val sink: AuditSink, private val deviceId: String) {
    @Synchronized
    fun record(user: AppUser, action: String, entity: String, entityId: String, details: String = "", at: LocalDateTime = LocalDateTime.now()): AuditEntry {
        val last = sink.last(deviceId)
        val seq = (last?.seq ?: 0) + 1
        val prev = last?.hash ?: "GENESIS"
        val draft = AuditEntry(seq, at, user.id, user.displayName, action, entity, entityId, details, deviceId, prev, "")
        val entry = draft.copy(hash = draft.computeHash())
        sink.append(entry)
        return entry
    }

    fun entries(viewer: AppUser): List<AuditEntry> {
        AccessControl.require(viewer, Permission.VOIR_AUDIT)
        return sink.all()
    }

    /** Retourne la liste des numéros d'entrées corrompues (vide = journal intègre). */
    fun verify(): List<String> {
        val bad = mutableListOf<String>()
        for ((dev, list) in sink.all().groupBy { it.deviceId }) {
            var prev = "GENESIS"
            var expectedSeq = 1L
            for (e in list.sortedBy { it.seq }) {
                if (e.seq != expectedSeq || e.prevHash != prev || e.computeHash() != e.hash) bad += "$dev#${e.seq}"
                prev = e.hash
                expectedSeq = e.seq + 1
            }
        }
        return bad
    }
}

interface AuditSink {
    fun append(e: AuditEntry)
    fun last(deviceId: String): AuditEntry?
    fun all(): List<AuditEntry>
}

class InMemoryAuditSink : AuditSink {
    val list = mutableListOf<AuditEntry>()
    override fun append(e: AuditEntry) { list += e }
    override fun last(deviceId: String) = list.lastOrNull { it.deviceId == deviceId }
    override fun all() = list.toList()
}
