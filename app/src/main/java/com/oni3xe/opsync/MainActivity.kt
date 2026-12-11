package com.oni3xe.opsync

import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import com.oni3xe.chromekit.theme.ChromekitThemeState
import com.oni3xe.opsync.data.IcsFiles
import com.oni3xe.opsync.ui.MainViewModel
import com.oni3xe.opsync.ui.OpSyncApp

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var observing = false

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = vm.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Backdrop runs edge to edge behind transparent bars with light icons; the frame keeps insets.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        // Before any Compose read. Debug builds may trust the box debug launcher cert; release stays fail-closed.
        ChromekitThemeState.get(applicationContext, allowDebug = BuildConfig.DEBUG || BuildConfig.TRUST_BOX_SIGNED_LAUNCHER)
        setContent { OpSyncApp(vm, onPermissionResult = ::syncWithSystem) }
        takeShare(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeShare(intent)
    }

    /** ACTION_VIEW / ACTION_SEND of an .ics. The URI is read later via ContentResolver. */
    private fun takeShare(intent: Intent?) {
        if (intent == null || intent.getBooleanExtra(EXTRA_CONSUMED, false)) return
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            else -> null
        } ?: return
        intent.putExtra(EXTRA_CONSUMED, true)
        val rejected = IcsFiles.rejectScheme(uri.scheme)
        if (rejected != null) vm.failImport(rejected) else vm.stageImport(uri)
    }

    override fun onStart() {
        super.onStart()
        syncWithSystem()
    }

    override fun onStop() {
        super.onStop()
        if (observing) {
            contentResolver.unregisterContentObserver(observer)
            observing = false
        }
    }

    /** Re-query on resume and watch Events for outside changes while visible. */
    private fun syncWithSystem() {
        if (vm.checkPermission() && !observing) {
            contentResolver.registerContentObserver(CalendarContract.Events.CONTENT_URI, true, observer)
            observing = true
        }
        vm.refresh()
    }

    private companion object {
        const val EXTRA_CONSUMED = "com.oni3xe.opsync.SHARE_CONSUMED"
    }
}
