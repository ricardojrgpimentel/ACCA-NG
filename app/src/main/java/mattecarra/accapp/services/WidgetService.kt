package mattecarra.accapp.services

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.*
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.os.HandlerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import mattecarra.accapp.R
import mattecarra.accapp.receivers.AdvWidgetReceiver
import mattecarra.accapp.utils.LogExt
import mattecarra.accapp.utils.RootShell
import xml.*

interface OnAdvWidgetInterface
{
    fun onScreen(screenOn: Boolean)
    fun onPowerState(connectOn: Boolean)
}

class WidgetService : Service(), OnAdvWidgetInterface
{
    private var mAdvWidgetReceiver: AdvWidgetReceiver? = null
    private lateinit var mScreenService: PowerManager
    private lateinit var mWidgetHandler: Handler
    private var isPowerConnected = false
    private var isScreenOn = false
    private var isInForeground = false

    private companion object
    {
        const val CHARGING_UPDATE_MS = 10_000L
        const val POWER_CHANGE_DELAY_MS = 2_000L
    }

    override fun onBind(intent: Intent?): IBinder?
    {
        return null
    }

    override fun onCreate()
    {
        super.onCreate()

        LogExt().d(javaClass.simpleName, ".onCreate()")
        // Android 8+ kills background services started from widget
        // broadcasts; run as a low-profile foreground service instead.
        startAsForeground()
        mScreenService = getSystemService(POWER_SERVICE) as PowerManager
        mWidgetHandler = HandlerCompat.createAsync(Looper.getMainLooper())
        isScreenOn = mScreenService.isInteractive
        isPowerConnected = (registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        registerWidgetReceiver()
    }

    private fun startAsForeground()
    {
        try {
            val channelId = "acca_widget_updates"
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    getString(R.string.widget_batteryInfo_name),
                    NotificationManager.IMPORTANCE_MIN
                )
            )
            val notification = NotificationCompat.Builder(this, channelId)
                .setSmallIcon(R.drawable.ic_battery_charging_80)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.widget_batteryInfo_name))
                .setOngoing(true)
                .build()
            startForeground(WIDGET_FGS_ID, notification)
            isInForeground = true
        } catch (ex: Exception) {
            LogExt().e(javaClass.simpleName, "startAsForeground failed: $ex")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int
    {
        super.onStartCommand(intent, flags, startId)
        LogExt().d(javaClass.simpleName, ".onStartCommand(): "+intent?.action)
        if (!isInForeground) startAsForeground()
        // Android restarted the service in the background, without that right.
        if (!isInForeground && intent == null) startWithRoot(applicationContext, WIDGET_ALL_ENABLED)

        when(intent?.action)
        {
            // No intent: Android restarted the service after killing the process.
            null, WIDGET_ALL_ENABLED, WIDGET_ONE_UPDATE ->
            {
                registerWidgetReceiver()
                // Depends on the charger, not on the reported status: with a weak
                // charger the battery may discharge for a moment.
                if (mAdvWidgetReceiver != null && isScreenOn && isPowerConnected) updateWidgets(CHARGING_UPDATE_MS)
            }

            WIDGET_ALL_DISABLED ->
            {
                // A widget may have been added again before this arrived.
                if (BatteryInfoWidget().getAppWidgetIds(this).isEmpty()) stopSelf(startId)
            }
        }

        return START_STICKY;
    }

    override fun onDestroy()
    {
        super.onDestroy()

        LogExt().d(javaClass.simpleName, ".onDestroy()")
        unregisterWidgetReceiver()
        mWidgetHandler.removeCallbacksAndMessages(null)
    }

    //-----------------------------------------------------------------

    private fun registerWidgetReceiver()
    {
        if (mAdvWidgetReceiver == null && BatteryInfoWidget().getAppWidgetIds(this).isNotEmpty())
        {
            LogExt().d(javaClass.simpleName, ".registerWidgetReceiver()")
            mAdvWidgetReceiver = AdvWidgetReceiver()
            val widgetFilter = IntentFilter()
            widgetFilter.addAction(Intent.ACTION_BOOT_COMPLETED)
            widgetFilter.addAction(Intent.ACTION_POWER_CONNECTED)
            widgetFilter.addAction(Intent.ACTION_POWER_DISCONNECTED)
            widgetFilter.addAction(Intent.ACTION_PACKAGE_REPLACED)
            widgetFilter.addAction(Intent.ACTION_SCREEN_ON)
            widgetFilter.addAction(Intent.ACTION_SCREEN_OFF)
            // Android 14+ requires an explicit exported flag for runtime
            // receivers; ours only listens to system broadcasts for this
            // process, so keep it private.
            ContextCompat.registerReceiver(
                this,
                mAdvWidgetReceiver,
                widgetFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            mAdvWidgetReceiver?.setEventInterface(this)
        }
    }

    private fun unregisterWidgetReceiver()
    {
        LogExt().d(javaClass.simpleName, ".unregisterWidgetReceiver()")
        if (mAdvWidgetReceiver != null) unregisterReceiver(mAdvWidgetReceiver)
        mAdvWidgetReceiver?.setEventInterface(null)
        mAdvWidgetReceiver = null
    }

    //--------------------------------------------------------------------

    override fun onScreen(screenOn: Boolean)
    {
        isScreenOn = screenOn
        if (!isScreenOn) mWidgetHandler.removeCallbacks(updateWidgets)
        else updateWidgets(0)
    }

    override fun onPowerState(connectOn: Boolean)
    {
        isPowerConnected = connectOn
        // Also after unplugging, or the widget would keep saying "charging".
        // The battery driver takes a moment to report the new state.
        if (isScreenOn || !isPowerConnected) updateWidgets(POWER_CHANGE_DELAY_MS)
    }

    private val updateWidgets = Runnable {
        sendBroadcast(Intent(this, BatteryInfoWidget::class.java).setAction(WIDGET_ALL_UPDATE))
    }

    /** All widgets share one pending update, however many of them asked for it. */
    private fun updateWidgets(delayMs: Long)
    {
        mWidgetHandler.removeCallbacks(updateWidgets)
        mWidgetHandler.postDelayed(updateWidgets, delayMs)
    }

    //--------------------------------------------------------------------

    fun runSelfIntent(context: Context, intent: Intent)
    {
        intent.setClass(context, WidgetService::class.java)
        try
        {
            // The widget provider runs on broadcasts; on Android 8+ a plain
            // startService from the background is rejected, so go through
            // the foreground-service path (onCreate promotes to foreground).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ContextCompat.startForegroundService(context, intent)
            else context.startService(intent)
        }
        catch (ex: Exception)
        {
            LogExt().e(javaClass.simpleName, "Error starting WidgetService: $ex")
            // Nothing to stop when it is not running.
            if (intent.action != WIDGET_ALL_DISABLED) startWithRoot(context, WIDGET_ALL_ENABLED)
        }
    }

    /**
     * Android 12+ refuses to start a foreground service while the app is in the
     * background, which is the normal case for a widget. Root may start it.
     */
    private fun startWithRoot(context: Context, action: String)
    {
        val component = "${context.packageName}/${WidgetService::class.java.name}"
        val user = Process.myUid() / 100_000
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val result = RootShell.exec("am start-foreground-service --user $user -n $component -a $action")
                if (!result.isSuccess) LogExt().e("WidgetService", "Root could not start the service: ${result.err}")
            } catch (ex: Exception) {
                LogExt().e("WidgetService", "Root could not start the service: $ex")
            }
        }
    }

    //------------------------------------------------------------------------------------
}