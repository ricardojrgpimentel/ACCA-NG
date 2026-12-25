package mattecarra.accapp.acc

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mattecarra.accapp.acc._interface.AccInterface
import mattecarra.accapp.models.AccConfig
import mattecarra.accapp.utils.LogExt
import mattecarra.accapp.utils.RootShell

const val TAG = "ConfigUpdater()"

//----------------------------------------------------------------------
// Class to enable\disable Shell commands for greater flexibility

data class ConfigUpdaterEnable(  // primary constructor, all values as TRUE
    var sendCapacity: Boolean = true,
    var sendVoltage: Boolean = true,
    var sendCurrMax: Boolean = true,
    var sendTemperature: Boolean = true,
    var sendCoolDown: Boolean = true,
    var sendOnBoot: Boolean = true,
    var sendOnPlug: Boolean = true,
    var sendResetUnplugged: Boolean = true,
    var sendResetBsOnPause: Boolean = true,
    var sendChargeSwitch: Boolean = true,
    var sendBatteryIdleMode: Boolean = true
) {

    // Secondary constructor, values are obtained from setting over the base
    constructor(mSharedPrefs: SharedPreferences) : this()
    {
        getParam(mSharedPrefs)
    }

    fun getParam(mSharedPrefs: SharedPreferences)
    {
        sendCurrMax = mSharedPrefs.getBoolean("cueCurrMax", true)
        sendVoltage = mSharedPrefs.getBoolean("cueVoltage", true)
    }

    fun skipUnchangedPowerLimits(current: AccConfig, requested: AccConfig) = copy(
        sendVoltage = sendVoltage && current.configVoltage != requested.configVoltage,
        sendCurrMax = sendCurrMax && current.configCurrMax != requested.configCurrMax
    )
}

//----------------------------------------------------------------------

data class ConfigUpdater(val accConfig: AccConfig, val cue: ConfigUpdaterEnable)
{
    private fun voltageCommand(acc: AccInterface) =
        if (cue.sendVoltage) acc.getUpdateAccVoltControlCommand(accConfig.configVoltage.max) else null

    private fun currentCommand(acc: AccInterface) =
        if (cue.sendCurrMax) acc.getUpdateAccCurrentMaxCommand(accConfig.configCurrMax) else null

    suspend fun execute(acc: AccInterface,
                        run: (String) -> Boolean = { RootShell.exec(it).isSuccess }): ConfigUpdateResult = withContext(Dispatchers.IO) {

        LogExt().d(TAG, "pEnable: $cue")
        LogExt().d(TAG, "pAcc: $accConfig")

        val settings = status(acc.getUpdateConfigCommand(accConfig, cue), run)
        // The settings are saved together or not at all. Do not change the
        // power limits of a profile whose settings were rejected.
        val runLimit: (String) -> Boolean = { settings != ConfigUpdateStatus.STATUS_FAIL && run(it) }
        val result = ConfigUpdateResult(settings,
            status(voltageCommand(acc), runLimit),
            status(currentCommand(acc), runLimit))

        LogExt().d(TAG, "$result, successful=${result.isSuccessful()}")
        result
    }

    private fun status(command: String?, run: (String) -> Boolean) = when {
        command == null -> ConfigUpdateStatus.STATUS_OFF
        run(command) -> ConfigUpdateStatus.STATUS_OK
        else -> ConfigUpdateStatus.STATUS_FAIL
    }

    /** The same commands as [execute], for schedules and scripts. */
    fun concatenateCommands(acc: AccInterface): String =
        listOfNotNull(acc.getUpdateConfigCommand(accConfig, cue), voltageCommand(acc), currentCommand(acc))
            .joinToString("; ")
}

/**
 * Enum class for interpreting update results
 */
enum class ConfigUpdateStatus { STATUS_OFF, STATUS_OK, STATUS_FAIL }

/**
 * Data class for returning and interpreting update results when applying new values.
 */
data class ConfigUpdateResult(
    val settings: ConfigUpdateStatus = ConfigUpdateStatus.STATUS_OFF,
    val voltage: ConfigUpdateStatus = ConfigUpdateStatus.STATUS_OFF,
    val current: ConfigUpdateStatus = ConfigUpdateStatus.STATUS_OFF
) {
    fun isSuccessful(): Boolean =
        listOf(settings, voltage, current).none { it == ConfigUpdateStatus.STATUS_FAIL }
}
