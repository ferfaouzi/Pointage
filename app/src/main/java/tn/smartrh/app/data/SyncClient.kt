package tn.smartrh.app.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import tn.smartrh.core.store.Cols
import tn.smartrh.core.store.DeviceSettings
import tn.smartrh.core.store.DocStore
import tn.smartrh.core.sync.PullResponse
import tn.smartrh.core.sync.PushRequest
import tn.smartrh.core.sync.PushResponse
import tn.smartrh.core.sync.SyncClientCore
import tn.smartrh.core.util.BusinessException
import tn.smartrh.core.util.SmartJson
import java.net.HttpURLConnection
import java.net.URL

/** Client de synchronisation HTTPS (mode multi-utilisateurs). Ne transmet jamais les collections locales. */
class SyncClient(private val store: DocStore) {

    private fun call(url: String, method: String, body: String?, token: String?): String {
        if (!url.startsWith("https://")) throw BusinessException("Le serveur doit être en HTTPS.")
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 15000; c.readTimeout = 60000
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) } }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { String(it.readBytes(), Charsets.UTF_8) }.orEmpty()
        if (code !in 200..299) throw BusinessException("Serveur ($code) : $text")
        return text
    }

    private fun token(json: String) = (SmartJson.parseToJsonElement(json) as JsonObject)["token"]!!.jsonPrimitive.content

    fun pair(server: String, code: String, deviceId: String) =
        token(call("$server/api/pair", "POST", """{"pairingCode":${JsonPrimitive(code)},"deviceId":${JsonPrimitive(deviceId)}}""", null))

    fun login(server: String, login: String, password: String, deviceId: String): String {
        return token(call("$server/api/login", "POST", """{"login":${JsonPrimitive(login)},"password":${JsonPrimitive(password)},"deviceId":${JsonPrimitive(deviceId)}}""", null))
    }

    data class Report(val sent: Int, val received: Int, val conflicts: Int, val rejected: List<String>)

    fun synchronize(server: String, token: String): Report {
        val dev = store.get(Cols.DEVICE, "device") ?: throw BusinessException("Appareil non initialisé")
        val core = SyncClientCore(store, dev.deviceId)
        val out = core.outgoing(dev.lastPushSeq)
        val push = SmartJson.decodeFromString(PushResponse.serializer(), call("$server/api/sync/push", "POST",
            SmartJson.encodeToString(PushRequest.serializer(), PushRequest(dev.deviceId, out)), token))
        val pull = SmartJson.decodeFromString(PullResponse.serializer(), call("$server/api/sync/pull?since=${dev.lastPullSeq}&deviceId=${java.net.URLEncoder.encode(dev.deviceId, "UTF-8")}", "GET", null, token))
        val received = core.applyIncoming(pull.docs + push.conflicts)
        val updated: DeviceSettings = dev.copy(lastPushSeq = store.maxSeq(), lastPullSeq = pull.serverSeq)
        store.put(Cols.DEVICE, updated, "sync", dev.deviceId)
        return Report(out.size, received, push.conflicts.size, push.rejected)
    }
}
