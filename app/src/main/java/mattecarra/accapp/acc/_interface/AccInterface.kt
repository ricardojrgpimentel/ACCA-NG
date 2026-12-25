package mattecarra.accapp.acc._interface

import androidx.annotation.WorkerThread
import com.topjohnwu.superuser.Shell
import mattecarra.accapp.utils.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mattecarra.accapp.acc.ConfigUpdateResult
import mattecarra.accapp.acc.ConfigUpdaterEnable
import mattecarra.accapp.models.AccConfig
import mattecarra.accapp.models.BatteryInfo

interface AccInterface {
    val version: Int
    val usesResumeTemperature: Boolean
        get() = mattecarra.accapp.acc.TemperatureConfig.usesResumeTemperature(version)

    suspend fun readConfig(): AccConfig

    suspend fun readDefaultConfig(): AccConfig

    suspend fun listVoltageSupportedControlFiles(): List<String>

    suspend fun resetBatteryStats(): Boolean

    suspend fun getBatteryInfo(): BatteryInfo

    suspend fun isBatteryCharging(): Boolean

    suspend fun isAccdRunning(): Boolean

    suspend fun abcStartDaemon(): Boolean

    suspend fun accRestartDaemon(): Boolean

    suspend fun abcStopDaemon(): Boolean

    suspend fun listChargingSwitches(): List<String>

    suspend fun testChargingSwitch(chargingSwitch: String? = null): Int

    fun getCurrentChargingSwitch(config: String): String?

    fun isAutomaticSwitchEnabled(config: String): Boolean

    fun isPrioritizeBatteryIdleMode(config: String): Boolean

    suspend fun setChargingLimitForOneCharge(limit: Int): Boolean

    suspend fun isBatteryIdleSupported(): Pair<Int, Boolean>

    suspend fun updateAccConfig(accConfig: AccConfig, cue: ConfigUpdaterEnable): ConfigUpdateResult

    /**
     * `key=value` arguments for the settings enabled in [cue], except voltage and
     * current, which also act on the hardware. ACC writes them in one transaction.
     */
    fun configArguments(accConfig: AccConfig, cue: ConfigUpdaterEnable): List<String>

    /** One command that saves every enabled setting, or null when there is none. */
    fun getUpdateConfigCommand(accConfig: AccConfig, cue: ConfigUpdaterEnable): String?

    fun getUpdateAccVoltControlCommand(voltMax: Int?): String

    fun getUpdateAccCurrentMaxCommand(currMax: Int?): String

    suspend fun upgrade(version: String): Shell.Result?

    suspend fun addChargingSwitch(switch: String): Boolean

    suspend fun getAccVersion(): Int? = withContext(Dispatchers.IO) {
        mattecarra.accapp.acc.AccOutput.version(RootShell.exec("/dev/.vr25/acc/acc --version").out.joinToString(separator = "\n")) ?: mattecarra.accapp.acc.AccOutput.version(RootShell.exec("acc --version").out.joinToString(separator = "\n"))
    }
}
