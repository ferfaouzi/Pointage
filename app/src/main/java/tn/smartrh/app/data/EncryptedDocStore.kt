package tn.smartrh.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import tn.smartrh.core.security.Crypto
import tn.smartrh.core.store.DocStore
import tn.smartrh.core.store.StoredDoc
import java.time.LocalDateTime

/**
 * Base locale SQLite dont le contenu de chaque document est chiffré en AES-256-GCM (clé protégée par le Keystore).
 * Un cache mémoire déchiffré accélère la lecture ; il est vidé à chaque écriture.
 */
class EncryptedDocStore(ctx: Context) : DocStore {
    private val key = KeyManager.dataKey(ctx)
    private val helper = object : SQLiteOpenHelper(ctx, "smart_rh.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("""CREATE TABLE docs(collection TEXT NOT NULL, id TEXT NOT NULL, payload BLOB NOT NULL, version INTEGER NOT NULL,
                updated_at TEXT NOT NULL, updated_by TEXT NOT NULL, device_id TEXT NOT NULL, deleted INTEGER NOT NULL, seq INTEGER NOT NULL,
                PRIMARY KEY(collection, id))""")
            db.execSQL("CREATE INDEX docs_seq ON docs(seq)")
            db.execSQL("CREATE INDEX docs_col ON docs(collection)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    }
    private val db get() = helper.writableDatabase
    private val cache = HashMap<String, List<StoredDoc>>()
    private var seqCache: Long = -1

    private fun aad(c: String, id: String) = "$c/$id".toByteArray()

    private fun read(sql: String, args: Array<String>): List<StoredDoc> = db.rawQuery(sql, args).use { c ->
        buildList {
            while (c.moveToNext()) {
                val col = c.getString(0); val id = c.getString(1)
                val json = String(Crypto.decrypt(key, c.getBlob(2), aad(col, id)), Charsets.UTF_8)
                add(StoredDoc(col, id, json, c.getLong(3), LocalDateTime.parse(c.getString(4)), c.getString(5), c.getString(6), c.getInt(7) == 1, c.getLong(8)))
            }
        }
    }

    private val cols = "collection,id,payload,version,updated_at,updated_by,device_id,deleted,seq"

    @Synchronized override fun raw(collection: String): List<StoredDoc> =
        cache.getOrPut(collection) { read("SELECT $cols FROM docs WHERE collection=?", arrayOf(collection)) }

    @Synchronized override fun rawGet(collection: String, id: String): StoredDoc? = raw(collection).firstOrNull { it.id == id }

    @Synchronized override fun maxSeq(): Long {
        if (seqCache < 0) seqCache = db.rawQuery("SELECT COALESCE(MAX(seq),0) FROM docs", null).use { it.moveToFirst(); it.getLong(0) }
        return seqCache
    }

    private fun save(d: StoredDoc) {
        val v = ContentValues().apply {
            put("collection", d.collection); put("id", d.id); put("payload", Crypto.encrypt(key, d.json.toByteArray(Charsets.UTF_8), aad(d.collection, d.id)))
            put("version", d.version); put("updated_at", d.updatedAt.toString()); put("updated_by", d.updatedBy); put("device_id", d.deviceId)
            put("deleted", if (d.deleted) 1 else 0); put("seq", d.seq)
        }
        db.insertWithOnConflict("docs", null, v, SQLiteDatabase.CONFLICT_REPLACE)
        cache.remove(d.collection)
        seqCache = maxOf(seqCache, d.seq)
    }

    @Synchronized override fun write(collection: String, id: String, json: String, user: String, deviceId: String, deleted: Boolean): StoredDoc {
        val cur = rawGet(collection, id)
        val d = StoredDoc(collection, id, json, (cur?.version ?: 0) + 1, LocalDateTime.now(), user, deviceId, deleted, maxSeq() + 1)
        save(d); return d
    }

    @Synchronized override fun upsertRaw(doc: StoredDoc) = save(doc.copy(seq = maxSeq() + 1))

    @Synchronized override fun changesSince(seq: Long) = read("SELECT $cols FROM docs WHERE seq>? ORDER BY seq", arrayOf(seq.toString()))

    @Synchronized override fun clearAll() { db.delete("docs", null, null); cache.clear(); seqCache = -1 }

    @Synchronized override fun allDocs() = read("SELECT $cols FROM docs", emptyArray())

    @Synchronized fun <T> transaction(block: () -> T): T {
        db.beginTransaction()
        try { val r = block(); db.setTransactionSuccessful(); return r } finally { db.endTransaction() }
    }
}
