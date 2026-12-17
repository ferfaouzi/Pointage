package tn.smartrh.server

import java.io.File
import java.security.SecureRandom

/**
 * Lancement :
 *   SMART_RH_SECRET=<32+ caractères> SMART_RH_PAIRING_CODE=<code> java -jar smart-rh-server.jar [port] [fichier.db]
 * Le secret signe les jetons ; le code d'appairage n'est utile qu'au premier appareil (base vide).
 */
fun main(args: Array<String>) {
    val port = args.getOrNull(0)?.toIntOrNull() ?: 8443
    val db = args.getOrNull(1) ?: "smart-rh-central.db"
    val secret = System.getenv("SMART_RH_SECRET")?.takeIf { it.length >= 32 }?.toByteArray()
        ?: run {
            val f = File("$db.secret")
            if (!f.exists()) { f.writeBytes(ByteArray(48).also { SecureRandom().nextBytes(it) }); f.setReadable(false, false); f.setReadable(true, true) }
            f.readBytes()
        }
    val pairing = System.getenv("SMART_RH_PAIRING_CODE")?.takeIf { it.length >= 8 }
    val server = SyncServer(SqliteDocStore(db), secret, pairing, port)
    server.start()
    println("Smart RH — serveur de synchronisation démarré sur le port ${server.port} (base : $db)")
    println("Exposez-le uniquement derrière un proxy HTTPS. Appairage du premier appareil : ${if (pairing != null) "ACTIF" else "désactivé (définir SMART_RH_PAIRING_CODE)"}")
}
