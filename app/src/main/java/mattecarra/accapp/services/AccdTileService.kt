package mattecarra.accapp.services

import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.os.BatteryManager
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mattecarra.accapp.utils.AppLanguages
import mattecarra.accapp.R
import mattecarra.accapp.acc.Acc
import mattecarra.accapp.utils.LogExt

class AccdTileService: TileService()
{
    private val LOG_TAG = "AccdTileService"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var changing = false

    override fun onDestroy()
    {
        scope.cancel()
        super.onDestroy()
    }

    override fun onStartListening()
    {
        super.onStartListening()
        if (!changing) scope.launch { showCurrentState() }
    }

    override fun onClick()
    {
        super.onClick()
        // Stopping charge control is not something to allow from a locked phone.
        if (isLocked) unlockAndRun(::toggleDaemon) else toggleDaemon()
    }

    private fun toggleDaemon()
    {
        if (changing) return
        changing = true
        scope.launch {
            try {
                show(R.string.wait, Tile.STATE_ACTIVE)
                try {
                    // Closing the panel must not interrupt a stop or start halfway.
                    withContext(Dispatchers.IO + NonCancellable) {
                        val acc = Acc.instance
                        if (acc.isAccdRunning()) acc.abcStopDaemon() else acc.abcStartDaemon()
                    }
                } catch (ex: CancellationException) { throw ex
                } catch (ex: Exception) { LogExt().e(LOG_TAG, "Unable to change the daemon: $ex") }
                // Show what is really running, whatever the command reported.
                showCurrentState()
            } finally { changing = false }
        }
    }

    private suspend fun showCurrentState()
    {
        val running = try {
            withContext(Dispatchers.IO) {
                if (Shell.rootAccess()) Acc.instance.isAccdRunning() else null
            }
        } catch (ex: CancellationException) { throw ex
        } catch (ex: Exception) {
            LogExt().e(LOG_TAG, "Unable to read the daemon state: $ex")
            show(R.string.error_occurred, Tile.STATE_INACTIVE)
            return
        }
        when (running) {
            null -> show(R.string.tile_acc_no_root, Tile.STATE_UNAVAILABLE)
            true -> show(R.string.tile_acc_enabled, Tile.STATE_ACTIVE)
            false -> show(R.string.tile_acc_disabled, Tile.STATE_INACTIVE)
        }
    }

    private fun isCharging() = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_CHARGING

    private fun show(label: Int, state: Int)
    {
        val tile = qsTile ?: return // null once the panel is no longer listening
        val charging = isCharging()
        tile.label = AppLanguages.localizedContext(this).getString(label)
        tile.state = state
        tile.icon = Icon.createWithResource(this, when {
            state == Tile.STATE_ACTIVE && charging -> R.drawable.ic_battery_charging_80
            state == Tile.STATE_ACTIVE -> R.drawable.ic_battery_80
            charging -> R.drawable.ic_battery_charging_full
            else -> R.drawable.ic_battery_full
        })
        tile.updateTile()
    }
}
