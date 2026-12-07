package com.oni3xe.opsync.data

import android.content.Context
import androidx.core.content.edit

/**
 * Two files: `opsync_prefs.xml` (app settings, included in backups: the accent choices) and
 * `opsync_device_prefs.xml` (device-local state, never backed up: the cloud-backup opt-in and the
 * restore marker, so a new phone starts with cloud backup off and asks again).
 */
class Prefs(context: Context) {
    private val device = context.applicationContext.getSharedPreferences(DEVICE_FILE, Context.MODE_PRIVATE)
    private val app = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Now-line, special, important and critical colours. Backed up with the other app settings. */
    var accents: AccentChoices
        get() = AccentChoices(
            nowLine = AccentId.parse(app.getString(KEY_NOW, null), AccentDefaults.nowLine),
            special = AccentId.parse(app.getString(KEY_SPECIAL, null), AccentDefaults.special),
            important = AccentId.parse(app.getString(KEY_IMPORTANT, null), AccentDefaults.important),
            critical = AccentId.parse(app.getString(KEY_CRITICAL, null), AccentDefaults.critical),
        )
        set(value) {
            app.edit {
                putString(KEY_NOW, value.nowLine.name)
                putString(KEY_SPECIAL, value.special.name)
                putString(KEY_IMPORTANT, value.important.name)
                putString(KEY_CRITICAL, value.critical.name)
            }
        }

    /** Cloud backup opt-in. Default off: only device-to-device transfer runs. */
    var cloudBackupOptIn: Boolean
        get() = device.getBoolean(KEY_CLOUD_BACKUP, false)
        set(v) = device.edit { putBoolean(KEY_CLOUD_BACKUP, v) }

    /**
     * Set by OpSyncBackupAgent.onRestoreFinished; the repository detaches all events from the system
     * calendar before its next operation, then clears it. Written with commit() so it survives a kill.
     */
    var restorePending: Boolean
        get() = device.getBoolean(KEY_RESTORE_PENDING, false)
        set(v) = device.edit(commit = true) { putBoolean(KEY_RESTORE_PENDING, v) }

    companion object {
        const val KEY_RESTORE_PENDING = "restore_pending"
        const val FILE = "opsync_prefs"
        const val DEVICE_FILE = "opsync_device_prefs"
        const val KEY_CLOUD_BACKUP = "cloud_backup_opt_in"
        const val KEY_NOW = "accent_now"
        const val KEY_SPECIAL = "accent_special"
        const val KEY_IMPORTANT = "accent_important"
        const val KEY_CRITICAL = "accent_critical"
    }
}
