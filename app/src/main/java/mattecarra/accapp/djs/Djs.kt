package mattecarra.accapp.djs

import android.content.Context
import com.topjohnwu.superuser.Shell
import mattecarra.accapp.utils.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mattecarra.accapp.R
import mattecarra.accapp.acc.Acc
import java.io.File
import java.io.FileOutputStream

interface DjsInterface {
    suspend fun list(): List<DjsSchedule>

    /** Replaces the entry of this schedule, or adds it if DJS does not have it. */
    suspend fun save(schedule: DjsSchedule): Boolean

    suspend fun deleteById(id: Int): Boolean

    suspend fun stop(): Boolean
}

object Djs {
    // Bundled daemon updated to v2021.12.14 (module versionCode 202111030).
    const val bundledVersion = 202111030

    @Volatile
    private var INSTANCE: DjsInterface? = null

    val instance: DjsInterface
        get() {
            val tempInstance = INSTANCE
            if (tempInstance != null) {
                return tempInstance
            }

            return synchronized(this) { INSTANCE ?: createDjsInstance() }
        }

    // Older DJS releases are always updated to the bundled one before use.
    private fun createDjsInstance(): DjsInterface =
        mattecarra.accapp.djs.v202107280.DjsHandler().also { INSTANCE = it }

    fun isDjsInstalled(installationDir: File): Boolean {
        return RootShell.exec("test -f ${File(installationDir, "djs/service.sh").absolutePath}").isSuccess
    }

    fun initDjs(installationDir: File): Boolean {
        return if(isDjsInstalled(installationDir))
            RootShell.execScript("[ -f /dev/.vr25/djs/djsc ] || exec ${File(installationDir, "djs/service.sh").absolutePath}").isSuccess
        else
            false
    }

    fun isInstalledDjsOutdated(): Boolean {
        return getDjsVersion()?.let { it < bundledVersion } ?: true
    }

    suspend fun installBundledAccModule(context: Context): Shell.Result?  = withContext(Dispatchers.IO) {
        try {
            val bundleFile = File(context.filesDir, "djs_bundle.tar.gz")

            context.resources.openRawResource(R.raw.djs_bundle).use { out ->
                FileOutputStream(bundleFile).use {
                    out.copyTo(it)
                }
            }

            installLocalDjsModule(context)
        } catch (ex: java.lang.Exception) {
            ex.printStackTrace()
            null
        }
    }

    /*
    * This function assumes that acc tar gz is already in place
    */
    private suspend fun installLocalDjsModule(context: Context): Shell.Result? = withContext(Dispatchers.IO){
        try {
            val installShFile = File(context.filesDir, "install-tarball.sh")

            context.resources.openRawResource(R.raw.install).use { installer ->
                FileOutputStream(installShFile).use {
                    installer.copyTo(it)
                }
            }

            val res = RootShell.exec("sh ${installShFile.absolutePath} djs", RootShell.LONG_TIMEOUT_SECS)

            if (getDjsVersion() == null) throw java.lang.Exception("DJS installation failed")
            res
        } catch (ex: java.lang.Exception) {
            ex.printStackTrace()
            null
        }
    }

    suspend fun uninstallDjs(installationDir: File): Shell.Result? = withContext(Dispatchers.IO) {
        RootShell.exec("sh ${File(installationDir, "djs/uninstall.sh").absolutePath}")
    }

    private fun getDjsVersion(): Int? {
        return RootShell.exec("/dev/.vr25/djs/djs-version").out.joinToString(separator = "\n").trim().toIntOrNull()
    }
}