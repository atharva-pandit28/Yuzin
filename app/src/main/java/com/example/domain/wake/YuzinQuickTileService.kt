package com.example.domain.wake

import android.app.PendingIntent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Android Quick Settings tile ("Talk to Yuzin").
 *
 * Truthfully reflects active microphone/wake state and opens Yuzin in the foreground
 * to respect Android microphone permission and background FGS restrictions.
 */
class YuzinQuickTileService : TileService() {

    override fun onTileAdded() {
        super.onTileAdded()
        refreshTileState()
    }

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        if (WakePhraseManager.isActivelyListening()) {
            WakePhraseManager.stopWakeService(this, explicitUserStop = true)
            refreshTileState()
            val appCtx = applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val repo = com.example.data.repository.YuzinRepository(
                        com.example.data.local.AppDatabase.getInstance(appCtx)
                    )
                    val current = repo.getUserProfileSync()
                    val updated = current.copy(
                        wakeWordEnabled = false,
                        backgroundListeningEnabled = false
                    )
                    repo.saveUserProfile(updated)
                    QuickActivationHelper.syncShortcutNotification(appCtx, updated)
                } catch (_: Exception) {}
            }
            return
        }

        val launchIntent = QuickActivationHelper.createTalkToYuzinIntent(this)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    4201,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pendingIntent)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(launchIntent)
            }
        } catch (_: NullPointerException) {
            // Unbound TileService (e.g., local unit test harness without SystemUI binder)
            startActivity(launchIntent)
        }
    }

    internal fun refreshTileState() {
        val tile = qsTile ?: return
        val hasMicPermission = WakePhraseManager.hasRecordAudioPermission(this)
        val isActive = hasMicPermission && WakePhraseManager.isActivelyListening()

        tile.state = if (isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (isActive) "Yuzin Listening" else getString(R.string.tile_talk_to_yuzin)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_shortcut_voice)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                isActive -> "Mic active • Tap to stop"
                !hasMicPermission -> "Tap • Mic permission needed"
                else -> "Tap for voice mode"
            }
        }
        tile.contentDescription = if (isActive) {
            "Yuzin is listening. Tap to stop listening."
        } else {
            "Talk to Yuzin. Tap to open voice conversation."
        }
        tile.updateTile()
    }
}
