package tn.smartrh.server

import tn.smartrh.core.app.HrService
import tn.smartrh.core.store.InMemoryDocStore
import tn.smartrh.core.sync.PullResponse
import tn.smartrh.core.sync.PushRequest
import tn.smartrh.core.sync.PushResponse
import tn.smartrh.core.sync.SyncClientCore
import tn.smartrh.core.util.SmartJson
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SyncServerTest {
    private val client = HttpClient.newBuilder().proxy(java.net.ProxySelector.of(null)).build()
    private fun post(port: Int, path: String, body: String, token: String? = null): HttpResponse<String> {
        val b = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).POST(HttpRequest.BodyPublishers.ofString(body)).header("Content-Type", "application/json")
        if (token != null) b.header("Authorization", "Bearer $token")
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString())
    }
    private fun get(port: Int, path: String, token: String?) = client.send(HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).GET()
        .apply { if (token != null) header("Authorization", "Bearer $token") }.build(), HttpResponse.BodyHandlers.ofString())

    @Test fun `appairage, connexion, push et pull de bout en bout`() {
        val db = File.createTempFile("srh", ".db").apply { deleteOnExit() }
        val server = SyncServer(SqliteDocStore(db.path), ByteArray(32) { it.toByte() }, "CODE-APPAIRAGE-1", 0)
        server.start()
        try {
            val port = server.port
            assertEquals(401, post(port, "/api/sync/push", "{}").statusCode())
            assertEquals(401, post(port, "/api/pair", """{"pairingCode":"faux-code","deviceId":"A"}""").statusCode())
            val pair = post(port, "/api/pair", """{"pairingCode":"CODE-APPAIRAGE-1","deviceId":"A"}""")
            assertEquals(200, pair.statusCode())
            val token = SmartJson.parseToJsonElement(pair.body()).let { (it as kotlinx.serialization.json.JsonObject)["token"].toString().trim('"') }

            // Appareil A : base locale initialisée, envoi complet
            val storeA = InMemoryDocStore(); val hrA = HrService(storeA, "A"); hrA.initialize("admin", "Admin", "secret123")
            storeA.write("device_biometric", "x", "{}", "t", "A")
            val out = SyncClientCore(storeA, "A").outgoing(0)
            val pr = SmartJson.decodeFromString(PushResponse.serializer(), post(port, "/api/sync/push", SmartJson.encodeToString(PushRequest.serializer(), PushRequest("A", out)), token).body())
            assertEquals(out.size, pr.accepted)
            // L'appairage est ensuite fermé
            assertEquals(403, post(port, "/api/pair", """{"pairingCode":"CODE-APPAIRAGE-1","deviceId":"B"}""").statusCode())
            // Appareil B se connecte avec le compte administrateur synchronisé et récupère tout
            val login = post(port, "/api/login", """{"login":"admin","password":"secret123","deviceId":"B"}""")
            assertEquals(200, login.statusCode())
            val tokenB = SmartJson.parseToJsonElement(login.body()).let { (it as kotlinx.serialization.json.JsonObject)["token"].toString().trim('"') }
            val pull = SmartJson.decodeFromString(PullResponse.serializer(), get(port, "/api/sync/pull?since=0&deviceId=B", tokenB).body())
            val storeB = InMemoryDocStore()
            SyncClientCore(storeB, "B").applyIncoming(pull.docs)
            val hrB = HrService(storeB, "B")
            assertTrue(hrB.isInitialized()); assertEquals(hrA.rules.all().size, hrB.rules.all().size)
            assertTrue(storeB.raw("device_biometric").isEmpty())
            assertEquals(401, post(port, "/api/login", """{"login":"admin","password":"faux","deviceId":"B"}""").statusCode())
        } finally { server.stop() }
    }
}
