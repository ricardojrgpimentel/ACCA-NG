package mattecarra.accapp.acc

import mattecarra.accapp.acc._interface.AccInterface
import mattecarra.accapp.models.AccConfig

internal val noSettings = ConfigUpdaterEnable(false, false, false, false, false, false, false, false, false, false, false)

internal fun temperatureCommand(acc: AccInterface, temperature: AccConfig.ConfigTemperature): String =
    acc.getUpdateConfigCommand(AccConfig(configTemperature = temperature), noSettings.copy(sendTemperature = true))!!
