package tn.smartrh.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import tn.smartrh.core.security.Crypto
import java.io.File

/** Fichiers du dossier numérique, chiffrés sur l'appareil ; exports partagés via FileProvider. */
class FileVault(private val ctx: Context) {
    private val dir = File(ctx.filesDir, "vault").apply { mkdirs() }
    private val key get() = KeyManager.dataKey(ctx)

    fun put(id: String, bytes: ByteArray) = File(dir, id).writeBytes(Crypto.encrypt(key, bytes, id.toByteArray()))
    fun get(id: String): ByteArray? = File(dir, id).takeIf { it.exists() }?.let { Crypto.decrypt(key, it.readBytes(), id.toByteArray()) }
    fun delete(id: String) = File(dir, id).delete()

    fun exportFile(name: String, bytes: ByteArray): File {
        val d = File(ctx.cacheDir, "exports").apply { mkdirs() }
        d.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3600_000 }?.forEach { it.delete() }
        return File(d, name).apply { writeBytes(bytes) }
    }

    fun uriFor(f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)

    fun share(name: String, bytes: ByteArray, mime: String) {
        val uri = uriFor(exportFile(name, bytes))
        val send = Intent(Intent.ACTION_SEND).apply { type = mime; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        ctx.startActivity(Intent.createChooser(send, "Partager $name").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun open(name: String, bytes: ByteArray, mime: String) {
        val uri = uriFor(exportFile(name, bytes))
        val view = Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, mime); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK) }
        try { ctx.startActivity(view) } catch (e: Exception) { share(name, bytes, mime) }
    }

    fun cameraTarget(): Pair<File, Uri> {
        val d = File(ctx.cacheDir, "camera").apply { mkdirs() }
        val f = File(d, "scan_${System.currentTimeMillis()}.jpg")
        return f to uriFor(f)
    }
}
