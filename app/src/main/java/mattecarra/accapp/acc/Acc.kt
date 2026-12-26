package mattecarra.accapp.acc

import android.content.Context
import com.topjohnwu.superuser.Shell
import mattecarra.accapp.utils.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mattecarra.accapp.CurrentUnit
import mattecarra.accapp.Preferences
import mattecarra.accapp.R
import mattecarra.accapp.VoltageUnit
import mattecarra.accapp.acc._interface.AccInterface
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URL

object Acc {
    // ACC-NG release code is independent of its tested upstream config schema.
    const val bundledVersion = 202612260

    /**
     * App files dir. Must be initialised from MainApplication.onCreate via
     * [initAppDirs] because the applicationId of this fork differs from the
     * original package, so the path cannot be hardcoded.
     */
    private var appFilesDir: File? = null

    fun initAppDirs(filesDir: File) {
        appFilesDir = filesDir
    }

    private fun filesDir(): File =
        appFilesDir ?: File("/data/data/mattecarra.accapp/files")

    internal fun getAccInterfaceForversion(v: Int, contract: NgEngineContract? = null): AccInterface {
        if (contract != null && !contract.supportsConfig)
            throw java.io.IOException("Unsupported ACC-NG API/configuration schema")
        // Other engines are replaced by ACC-NG during setup, before they are used.
        return mattecarra.accapp.acc.v202107280.AccHandler(v, contract)
    }

    @Volatile
    private var INSTANCE: AccInterface? = null

    val instance: AccInterface
        get() {
            val tempInstance = INSTANCE
            if (tempInstance != null) {
                return tempInstance
            }

            return synchronized(this) {
                INSTANCE ?: run {
                    initAcc(filesDir())
                    createAccInstance()
                }
            }
        }

    internal fun createAccInstance(version: Int = getAccVersion() ?: bundledVersion): AccInterface{
        INSTANCE = getAccInterfaceForversion(version, AccNg.readContract())
        return INSTANCE as AccInterface
    }

    fun isAccInstalled(installationDir: File): Boolean {
        return RootShell.exec("test -f ${File(installationDir, "acc/service.sh").absolutePath}").isSuccess
    }

    suspend fun isInstalledAccOutdated(): Boolean = withContext(Dispatchers.IO) {
        !AccNg.isInstalled() || (instance.getAccVersion()?.let { it < bundledVersion } ?: true)
    }

    fun initAcc(installationDir: File): Boolean {
        return if(isAccInstalled(installationDir))
            RootShell.execScript("[ -f /dev/.vr25/acc/acca ] || exec ${File(installationDir, "acc/service.sh").absolutePath}").isSuccess
        else
            false
    }

    suspend fun installBundledAccModule(context: Context): Shell.Result?  = withContext(Dispatchers.IO) {
        try {
            val bundleFile = File(context.filesDir, "acc_bundle.tar.gz")

            context.resources.openRawResource(R.raw.acc_bundle).use { out ->
                FileOutputStream(bundleFile).use {
                    out.copyTo(it)
                }
            }

            installLocalAccModule(context)
        } catch (ex: java.lang.Exception) {
            ex.printStackTrace()
            null
        }
    }

    suspend fun installAccModuleVersion(context: Context, version: String): Shell.Result?  = withContext(Dispatchers.IO) {
        try {
            val bundleFile = File(context.filesDir, "acc_bundle.tar.gz")

            BufferedInputStream(URL(AccNg.archiveUrl(version)).openConnection().apply {
                connectTimeout = 10000
                readTimeout = 15000
            }.getInputStream())
                .use { inStream ->
                    FileOutputStream(bundleFile)
                        .use {
                            val buf = ByteArray(1024)
                            var bytesRead = inStream.read(buf, 0, 1024)

                            while (bytesRead != -1) {
                                it.write(buf, 0, bytesRead)
                                bytesRead = inStream.read(buf, 0, 1024)
                            }
                        }
                }

            installLocalAccModule(context)
        } catch (ex: java.lang.Exception) {
            ex.printStackTrace()
            null
        }
    }

    /*
    * This function assumes that acc tar gz is already in place
    */
    private suspend fun installLocalAccModule(context: Context): Shell.Result? = withContext(Dispatchers.IO){
        try {
            val installShFile = File(context.filesDir, "install-tarball.sh")

            context.resources.openRawResource(R.raw.install).use { installer ->
                FileOutputStream(installShFile).use {
                    installer.copyTo(it)
                }
            }

            // Module installs can take a while on slow storage: generous bound.
            val res = RootShell.exec("sh ${installShFile.absolutePath} acc", RootShell.LONG_TIMEOUT_SECS)

            if (!res.isSuccess) return@withContext res
            if (getAccVersion() == null) throw java.lang.Exception("ACC installation failed")
            check(AccNg.isInstalled()) { "Installed engine is not ACC-NG" }
            createAccInstance()
            // Notices use the app language; configuration/profile writes keep it.
            AccNg.setNotificationLanguage(context)
            if (!ModernAccDaemon.start()) throw java.io.IOException("ACC-NG daemon did not start")

            // The handler normalises A/V readings to micro units. Every reinstall
            // must preserve that scale even after the dashboard's one-time unit
            // migration has already run.
            val preferences = Preferences(context)
            preferences.currentInputUnitOfMeasure = CurrentUnit.uA
            preferences.voltageInputUnitOfMeasure = VoltageUnit.uV
            preferences.unitsMicroMigrationDone = true

            res
        } catch (ex: java.lang.Exception) {
            ex.printStackTrace()
            null
        }
    }

    private fun getAccVersion(): Int? {
        return AccOutput.version(RootShell.exec("/dev/.vr25/acc/acc --version").out.joinToString(separator = "\n")) ?: getAccVersionLegacy()
    }

    fun getAccVersionToStr(): String {
        return RootShell.exec("/dev/acca --version").out.joinToString(separator = "\n").toString()
    }

    private fun getAccVersionLegacy(): Int? {
        return AccOutput.version(RootShell.exec("acc --version").out.joinToString(separator = "\n"))
    }
}
