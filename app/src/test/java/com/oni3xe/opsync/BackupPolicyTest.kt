package com.oni3xe.opsync

import com.oni3xe.opsync.backup.OpSyncBackupAgent.Companion.FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED as ENC
import com.oni3xe.opsync.backup.OpSyncBackupAgent.Companion.FLAG_DEVICE_TO_DEVICE_TRANSFER as D2D
import com.oni3xe.opsync.backup.OpSyncBackupAgent.Companion.allowed
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupPolicyTest {
    @Test fun deviceTransferAlwaysAllowed() {
        assertTrue(allowed(D2D, cloudOptIn = false))
        assertTrue(allowed(D2D or ENC, cloudOptIn = false))
    }

    @Test fun cloudNeedsOptInAndEncryption() {
        assertFalse(allowed(0, cloudOptIn = false))
        assertFalse(allowed(ENC, cloudOptIn = false))
        assertFalse(allowed(0, cloudOptIn = true))
        assertTrue(allowed(ENC, cloudOptIn = true))
    }

    @Test fun flagValuesMatchPlatform() {
        // android.app.backup.BackupAgent constants (API 28).
        assertTrue(ENC == android.app.backup.BackupAgent.FLAG_CLIENT_SIDE_ENCRYPTION_ENABLED)
        assertTrue(D2D == android.app.backup.BackupAgent.FLAG_DEVICE_TO_DEVICE_TRANSFER)
    }
}
