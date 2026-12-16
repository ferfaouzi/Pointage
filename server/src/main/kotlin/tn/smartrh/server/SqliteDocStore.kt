package tn.smartrh.server

import tn.smartrh.core.store.DocStore
import tn.smartrh.core.store.StoredDoc
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.time.LocalDateTime

/** Base documentaire centrale (SQLite, mode WAL). Pour une forte volumétrie, la même table se porte sur PostgreSQL. */
class SqliteDocStore(path: String) : DocStore {
    private val conn: Connection = DriverManager.getConnection("jdbc:sqlite:$path").apply {
        createStatement().use {
            it.execute("PRAGMA journal_mode=WAL")
            it.execute("""CREATE TABLE IF NOT EXISTS docs(collection TEXT NOT NULL, id TEXT NOT NULL, json TEXT NOT NULL, version INTEGER NOT NULL,
                updated_at TEXT NOT NULL, updated_by TEXT NOT NULL, device_id TEXT NOT NULL, deleted INTEGER NOT NULL, seq INTEGER NOT NULL,
                PRIMARY KEY(collection, id))""")
            it.execute("CREATE INDEX IF NOT EXISTS docs_seq ON docs(seq)")
        }
    }

    private fun map(r: ResultSet) = StoredDoc(r.getString(1), r.getString(2), r.getString(3), r.getLong(4), LocalDateTime.parse(r.getString(5)),
        r.getString(6), r.getString(7), r.getInt(8) == 1, r.getLong(9))

    private fun query(sql: String, vararg args: Any): List<StoredDoc> = conn.prepareStatement(sql).use { st ->
        args.forEachIndexed { i, a -> st.setObject(i + 1, a) }
        st.executeQuery().use { r -> buildList { while (r.next()) add(map(r)) } }
    }

    private val cols = "collection,id,json,version,updated_at,updated_by,device_id,deleted,seq"

    @Synchronized override fun raw(collection: String) = query("SELECT $cols FROM docs WHERE collection=?", collection)
    @Synchronized override fun rawGet(collection: String, id: String) = query("SELECT $cols FROM docs WHERE collection=? AND id=?", collection, id).firstOrNull()
    @Synchronized override fun maxSeq(): Long = conn.createStatement().use { s -> s.executeQuery("SELECT COALESCE(MAX(seq),0) FROM docs").use { it.next(); it.getLong(1) } }

    @Synchronized override fun write(collection: String, id: String, json: String, user: String, deviceId: String, deleted: Boolean): StoredDoc {
        val cur = rawGet(collection, id)
        val d = StoredDoc(collection, id, json, (cur?.version ?: 0) + 1, LocalDateTime.now(), user, deviceId, deleted, maxSeq() + 1)
        save(d); return d
    }

    @Synchronized override fun upsertRaw(doc: StoredDoc) = save(doc.copy(seq = maxSeq() + 1))

    private fun save(d: StoredDoc) {
        conn.prepareStatement("INSERT OR REPLACE INTO docs($cols) VALUES(?,?,?,?,?,?,?,?,?)").use { st ->
            st.setString(1, d.collection); st.setString(2, d.id); st.setString(3, d.json); st.setLong(4, d.version)
            st.setString(5, d.updatedAt.toString()); st.setString(6, d.updatedBy); st.setString(7, d.deviceId); st.setInt(8, if (d.deleted) 1 else 0); st.setLong(9, d.seq)
            st.executeUpdate()
        }
    }

    @Synchronized override fun changesSince(seq: Long) = query("SELECT $cols FROM docs WHERE seq>? ORDER BY seq", seq)
    @Synchronized override fun clearAll() { conn.createStatement().use { it.execute("DELETE FROM docs") } }
    @Synchronized override fun allDocs() = query("SELECT $cols FROM docs")
    fun close() = conn.close()
}
