package mattecarra.accapp.acc

import kotlinx.coroutines.runBlocking
import mattecarra.accapp.acc.v202107280.AccHandler
import mattecarra.accapp.models.AccConfig
import org.junit.Assert.*
import org.junit.Test

class ConfigUpdateResultTest {
    private val handler = AccHandler(Acc.bundledVersion)
    private val config = AccConfig(configCurrMax = 1000, configVoltage = AccConfig.ConfigVoltage(max = 4100),
        configChargeSwitch = "battery/batt_slate_mode 0 1", configIsAutomaticSwitchingEnabled = false)

    private fun execute(cue: ConfigUpdaterEnable, run: (String) -> Boolean) =
        runBlocking { ConfigUpdater(config, cue).execute(handler, run) }

    @Test fun optionalDisabledUpdatesDoNotCountAsFailure() {
        assertTrue(ConfigUpdateResult().isSuccessful())
        assertTrue(execute(noSettings) { fail("Nothing to run"); false }.isSuccessful())
    }

    @Test fun everyFailureIsReported() {
        val fail = ConfigUpdateStatus.STATUS_FAIL
        assertFalse(ConfigUpdateResult(settings = fail).isSuccessful())
        assertFalse(ConfigUpdateResult(voltage = fail).isSuccessful())
        assertFalse(ConfigUpdateResult(current = fail).isSuccessful())
    }

    @Test fun settingsAreSavedInOneCommandBeforeThePowerLimits() {
        val commands = mutableListOf<String>()
        assertTrue(execute(ConfigUpdaterEnable()) { commands += it; true }.isSuccessful())
        assertEquals(3, commands.size)
        for (setting in listOf("pause_capacity=", "resume_temp=", "cooldown_charge=", "apply_on_boot=",
            "'charging_switch=battery/batt_slate_mode 0 1 --'", "prioritize_batt_idle_mode="))
            assertTrue(setting, commands[0].contains(setting))
        assertTrue(commands[1].endsWith("--voltage 4100"))
        assertTrue(commands[2].endsWith("--current 1000"))
    }

    @Test fun rejectedSettingsLeaveThePowerLimitsUntouched() {
        val commands = mutableListOf<String>()
        val result = execute(ConfigUpdaterEnable()) { commands += it; false }
        assertEquals(1, commands.size)
        assertEquals(ConfigUpdateStatus.STATUS_FAIL, result.current)
        assertFalse(result.isSuccessful())
    }

    @Test fun schedulesHonourPowerLimitsTheUserTurnedOff() {
        val all = ConfigUpdater(config, ConfigUpdaterEnable()).concatenateCommands(handler)
        assertTrue(all.contains("--voltage 4100") && all.contains("--current 1000"))
        val limited = ConfigUpdater(config, ConfigUpdaterEnable(sendVoltage = false, sendCurrMax = false))
            .concatenateCommands(handler)
        assertFalse(limited.contains("--voltage") || limited.contains("--current"))
    }
}
