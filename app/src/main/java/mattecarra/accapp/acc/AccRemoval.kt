package mattecarra.accapp.acc

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import mattecarra.accapp.Preferences
import mattecarra.accapp.djs.ScheduleFile
import mattecarra.accapp.utils.LogExt
import mattecarra.accapp.utils.RootShell

/** Removes the engine and the scheduler, leaving the phone charging as without the app. */
object AccRemoval {
    private const val ACC = "/data/adb/vr25/acc"
    private const val DJS = "/data/adb/vr25/djs"

    /**
     * Schedules go first, so that none can run without the engine. DJS stays
     * when it also has entries that do not belong to this app.
     */
    internal fun schedulerScript(djs: String = DJS, config: String = ScheduleFile.CONFIG): String = """
        [ -f $djs/uninstall.sh ] || exit 0
        if grep -vE '^[[:space:]]*(#|${'$'}|versionCode=)' $config 2>/dev/null | grep -qv ': accaScheduleId[0-9]'; then
            sed -i '/^[^#].*: accaScheduleId[0-9]/d' $config
        else
            /system/bin/sh $djs/uninstall.sh
        fi
        exit 0
    """.trimIndent()

    /** The engine's own uninstaller turns charging back on before deleting anything. */
    internal fun engineScript(acc: String = ACC): String = """
        [ ! -f $acc/uninstall.sh ] || /system/bin/sh $acc/uninstall.sh
        [ ! -e $acc/module.prop ]
    """.trimIndent()

    /** Finishes even if the screen that asked for it is closed. True if nothing is left. */
    suspend fun remove(context: Context): Boolean = withContext(NonCancellable + Dispatchers.IO) {
        try {
            RootShell.execScript(schedulerScript())
            val removed = RootShell.execScript(engineScript(), RootShell.LONG_TIMEOUT_SECS).isSuccess
            if (removed) {
                Preferences(context).djsEnabled = false
                // Drop the app's links to what was removed.
                val files = context.filesDir.absolutePath
                RootShell.execScript("for link in $files/acc $files/djs; do [ -e \$link ] || rm -f \$link; done")
            }
            removed
        } catch (ex: Exception) {
            LogExt().e("AccRemoval", "Unable to remove ACC: $ex")
            false
        }
    }
}
