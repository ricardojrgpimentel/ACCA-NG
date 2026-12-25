package mattecarra.accapp.acc

import android.content.Context
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * Runs the engine installation outside the activity: rotating the screen must
 * neither lose its result nor start a second installer over the first one.
 */
object AccInstallation {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The installation whose result has not been shown yet. */
    var current: Deferred<Shell.Result?>? = null
        private set

    fun start(context: Context, version: String): Deferred<Shell.Result?> {
        current?.let { return it }
        val appContext = context.applicationContext
        return scope.async {
            if (version == "bundled") Acc.installBundledAccModule(appContext)
            else Acc.installAccModuleVersion(appContext, version)
        }.also { current = it }
    }

    fun resultShown() { current = null }
}
