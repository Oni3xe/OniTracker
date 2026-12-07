package com.oni3xe.opsync.backup

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.app.backup.FullBackupDataOutput
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import com.oni3xe.opsync.data.OpSyncDb
import com.oni3xe.opsync.data.Prefs

/**
 * Local by default, cloud only on opt-in.
 *
 * - Device-to-device transfer: always backs up (the files allowed by the XML rules: the Room DB and prefs).
 * - Cloud backup: only when the user turned on "Cloud backup" AND the transport is client-side encrypted.
 * - API 26-27 do not report transport flags, so nothing is backed up there.
 *
 * `super.onFullBackup` applies data_extraction_rules.xml (API 31+) / backup_rules.xml (API <= 30),
 * which limit the content to opsync.db (WAL checkpointed first; -wal/-shm excluded) and opsync_prefs.xml.
 * The cloud opt-in lives in opsync_device_prefs.xml, which is never backed up.
 */
class OpSyncBackupAgent : BackupAgent() {
    override fun onFullBackup(data: FullBackupDataOutput) {
        if (!shouldBackUp(data)) return
        // Skip this backup entirely rather than writing an inconsistent database.
        if (!checkpointWal()) return
        super.onFullBackup(data)
    }

    /**
     * Folds the WAL into opsync.db so the backup (which excludes -wal/-shm) is complete.
     * False when the checkpoint failed or reported busy (first result column != 0).
     */
    private fun checkpointWal(): Boolean = try {
        OpSyncDb.get(this).openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { c ->
            c.moveToFirst() && c.getInt(0) == 0
        }.also { if (!it) Log.w("OpSync", "WAL checkpoint busy; backup skipped") }
    } catch (e: Exception) {
        Log.w("OpSync", "WAL checkpoint before backup failed; backup skipped", e)
        false
    }

    private fun shouldBackUp(data: FullBackupDataOutput): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return allowed(data.transportFlags, Prefs(this).cloudBackupOptIn)
    }

    /**
     * Restored or transferred data carries the old device's calendar/event ids. Mark it so the app
     * detaches every event from the system calendar at its next start (see EventRepository).
     */
    override fun onRestoreFinished() {
        // The restored opsync.db must not be paired with this device's old WAL/SHM files.
        for (suffix in listOf("-wal", "-shm")) getDatabasePath("opsync.db$suffix").delete()
        Prefs(this).restorePending = true
    }

    // Key/value backup is not used (fullBackupOnly="true").
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit
    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit

    companion object {
        // Mirrors BackupAgent.FLAG_* (API 28) so the decision is unit-testable on the JVM.
        const val FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED = 1
        const val FLAG_DEVICE_TO_DEVICE_TRANSFER = 2

        fun allowed(transportFlags: Int, cloudOptIn: Boolean): Boolean {
            if (transportFlags and FLAG_DEVICE_TO_DEVICE_TRANSFER != 0) return true
            return cloudOptIn && (transportFlags and FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED != 0)
        }
    }
}
