package tn.smartrh.app

import android.app.Application
import tn.smartrh.app.data.EncryptedDocStore
import tn.smartrh.app.data.FileVault
import tn.smartrh.app.work.BackupWorker
import tn.smartrh.core.app.HrService
import tn.smartrh.core.security.Crypto
import tn.smartrh.core.store.Cols
import tn.smartrh.core.store.DeviceSettings
import tn.smartrh.core.util.Ids

class SmartRhApp : Application() {
    lateinit var store: EncryptedDocStore
    lateinit var hr: HrService
    lateinit var vault: FileVault
    lateinit var deviceId: String

    override fun onCreate() {
        super.onCreate()
        store = EncryptedDocStore(this)
        val dev = store.get(Cols.DEVICE, "device") ?: DeviceSettings(deviceId = "AND-" + Ids.new().take(8).uppercase()).also { store.put(Cols.DEVICE, it, "system", it.deviceId) }
        deviceId = dev.deviceId
        hr = HrService(store, deviceId)
        vault = FileVault(this)
        if (hr.isInitialized()) BackupWorker.schedule(this, hr.settings().autoBackupDays)
    }

    fun device(): DeviceSettings = store.get(Cols.DEVICE, "device")!!
    fun saveDevice(d: DeviceSettings) { store.put(Cols.DEVICE, d, "system", deviceId) }

    /** Mot de passe de sauvegarde automatique, chiffré dans la base locale (jamais synchronisé ni sauvegardé). */
    fun autoBackupPassword(): String? = getSharedPreferences("smart_rh_local", MODE_PRIVATE).getString("auto_backup", null)
        ?.let { runCatching { Crypto.decryptString(tn.smartrh.app.data.KeyManager.dataKey(this), it) }.getOrNull() }

    fun setAutoBackupPassword(p: String) {
        getSharedPreferences("smart_rh_local", MODE_PRIVATE).edit()
            .putString("auto_backup", Crypto.encryptString(tn.smartrh.app.data.KeyManager.dataKey(this), p)).apply()
    }
}
