package mattecarra.accapp.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import mattecarra.accapp.Preferences
import mattecarra.accapp.acc.Acc
import mattecarra.accapp.djs.Djs

class AccBootReceiver: BroadcastReceiver() {
    private val LOG_TAG = "AccBootReceiver"

    override fun onReceive(context: Context, intent: Intent) {
        if (Intent.ACTION_BOOT_COMPLETED != intent.action) return
        // Root commands may take seconds; onReceive runs on the main thread.
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { startServices(context.applicationContext) }
            catch (ex: Exception) { Log.e(LOG_TAG, "Boot initialisation failed", ex) }
            finally { pending.finish() }
        }
    }

    private fun startServices(context: Context) {
        if (!Shell.rootAccess()) return
        val accInitResult = Acc.initAcc(context.filesDir)
        Log.d(LOG_TAG, "Acc deamon init. Success=$accInitResult")

        if (Preferences(context).djsEnabled) {
            val djsInitResult = Djs.initDjs(context.filesDir)
            Log.d(LOG_TAG, "DJS deamon init. Success=$djsInitResult")
        }
    }
}
