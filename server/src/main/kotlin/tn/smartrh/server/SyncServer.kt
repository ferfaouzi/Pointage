package tn.smartrh.server

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.Serializable
import tn.smartrh.core.security.AppUser
import tn.smartrh.core.security.Crypto
import tn.smartrh.core.store.Cols
import tn.smartrh.core.store.DocStore
import tn.smartrh.core.sync.PushRequest
import tn.smartrh.core.sync.SyncServerCore
import tn.smartrh.core.util.SmartJson
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.Executors
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

@Serializable data class LoginRequest(val login: String, val password: String, val deviceId: String)
@Serializable data class PairRequest(val pairingCode: String, val deviceId: String)
@Serializable data class TokenResponse(val token: String, val userId: String, val expiresAt: Long)
@Serializable data class ErrorResponse(val error: String)

/**
 * Serveur central de synchronisation (mode 2). À exposer uniquement derrière un proxy HTTPS (nginx, Caddy…).
 * - /api/pair  : premier appareil (base vide), protégé par un code d'appairage à usage unique.
 * - /api/login : jeton signé HMAC-SHA256 (12 h).
 * - /api/sync/push, /api/sync/pull : échange des documents ; les données biométriques et locales sont refusées.
 */
class SyncServer(private val store: DocStore, private val secret: ByteArray, private val pairingCode: String?, port: Int) {
    private val core = SyncServerCore(store)
    private val http: HttpServer = HttpServer.create(InetSocketAddress(port), 0)
    private var pairingUsed = false
    private val failures = HashMap<String, MutableList<Long>>()
    val port: Int get() = http.address.port

    init {
        http.executor = Executors.newFixedThreadPool(8)
        http.createContext("/api/health") { ex -> respond(ex, 200, """{"status":"ok","seq":${store.maxSeq()}}""") }
        http.createContext("/api/pair") { ex -> handle(ex) { pair(ex) } }
        http.createContext("/api/login") { ex -> handle(ex) { login(ex) } }
        http.createContext("/api/sync/push") { ex -> handle(ex) {
            val uid = auth(ex)
            val req = SmartJson.decodeFromString(PushRequest.serializer(), body(ex))
            val res = core.push(req.copy(docs = req.docs.map { it.copy(updatedBy = it.updatedBy.ifBlank { uid }) }))
            200 to SmartJson.encodeToString(tn.smartrh.core.sync.PushResponse.serializer(), res)
        } }
        http.createContext("/api/sync/pull") { ex -> handle(ex) {
            auth(ex)
            val q = ex.requestURI.query.orEmpty().split('&').mapNotNull { it.split('=').takeIf { p -> p.size == 2 }?.let { p -> p[0] to p[1] } }.toMap()
            val res = core.pull(q["since"]?.toLongOrNull() ?: 0, q["deviceId"].orEmpty())
            200 to SmartJson.encodeToString(tn.smartrh.core.sync.PullResponse.serializer(), res)
        } }
    }

    fun start() = http.start()
    fun stop() = http.stop(0)

    private fun body(ex: HttpExchange): String {
        val bytes = ex.requestBody.readNBytes(50 * 1024 * 1024 + 1)
        if (bytes.size > 50 * 1024 * 1024) throw HttpError(413, "Requête trop volumineuse")
        return String(bytes, Charsets.UTF_8)
    }

    private class HttpError(val code: Int, msg: String) : RuntimeException(msg)

    private fun handle(ex: HttpExchange, block: () -> Pair<Int, String>) {
        try {
            if (ex.requestMethod != "POST" && ex.requestMethod != "GET") throw HttpError(405, "Méthode non autorisée")
            val (c, b) = block(); respond(ex, c, b)
        } catch (e: HttpError) { respond(ex, e.code, SmartJson.encodeToString(ErrorResponse.serializer(), ErrorResponse(e.message ?: ""))) }
        catch (e: Exception) { respond(ex, 400, SmartJson.encodeToString(ErrorResponse.serializer(), ErrorResponse(e.message ?: "Erreur"))) }
    }

    private fun respond(ex: HttpExchange, code: Int, body: String) {
        val b = body.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        ex.responseHeaders.add("Cache-Control", "no-store")
        ex.sendResponseHeaders(code, b.size.toLong()); ex.responseBody.use { it.write(b) }
    }

    @Synchronized private fun throttle(key: String) {
        val now = System.currentTimeMillis()
        val l = failures.getOrPut(key) { mutableListOf() }; l.removeIf { now - it > 15 * 60_000 }
        if (l.size >= 5) throw HttpError(429, "Trop de tentatives : réessayez dans 15 minutes")
    }
    @Synchronized private fun fail(key: String) { failures.getOrPut(key) { mutableListOf() }.add(System.currentTimeMillis()) }

    private fun pair(ex: HttpExchange): Pair<Int, String> {
        val r = SmartJson.decodeFromString(PairRequest.serializer(), body(ex))
        throttle("pair")
        val users = store.list(Cols.USERS)
        if (pairingCode == null || pairingUsed || users.isNotEmpty()) throw HttpError(403, "Appairage fermé : utilisez /api/login")
        if (!MessageDigest.isEqual(r.pairingCode.toByteArray(), pairingCode.toByteArray())) { fail("pair"); throw HttpError(401, "Code d'appairage invalide") }
        pairingUsed = true
        return 200 to SmartJson.encodeToString(TokenResponse.serializer(), issue("pairing:${r.deviceId}"))
    }

    private fun login(ex: HttpExchange): Pair<Int, String> {
        val r = SmartJson.decodeFromString(LoginRequest.serializer(), body(ex))
        throttle(r.login.lowercase())
        val u: AppUser? = store.list(Cols.USERS).firstOrNull { it.login.equals(r.login, true) && it.active }
        if (u == null || !Crypto.verifyPassword(r.password, u.passwordHash)) { fail(r.login.lowercase()); throw HttpError(401, "Identifiants invalides") }
        return 200 to SmartJson.encodeToString(TokenResponse.serializer(), issue(u.id))
    }

    private fun sign(s: String): String = Base64.getUrlEncoder().withoutPadding().encodeToString(
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret, "HmacSHA256")) }.doFinal(s.toByteArray()))

    private fun issue(uid: String): TokenResponse {
        val exp = System.currentTimeMillis() + 12 * 3600_000
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString("$uid|$exp".toByteArray())
        return TokenResponse("$payload.${sign(payload)}", uid, exp)
    }

    fun auth(ex: HttpExchange): String {
        val h = ex.requestHeaders.getFirst("Authorization")?.removePrefix("Bearer ")?.trim() ?: throw HttpError(401, "Jeton manquant")
        val parts = h.split('.')
        if (parts.size != 2 || !MessageDigest.isEqual(sign(parts[0]).toByteArray(), parts[1].toByteArray())) throw HttpError(401, "Jeton invalide")
        val (uid, exp) = String(Base64.getUrlDecoder().decode(parts[0])).split('|')
        if (exp.toLong() < System.currentTimeMillis()) throw HttpError(401, "Jeton expiré")
        if (!uid.startsWith("pairing:") && store.get(Cols.USERS, uid)?.active != true) throw HttpError(401, "Utilisateur désactivé")
        return uid
    }
}
