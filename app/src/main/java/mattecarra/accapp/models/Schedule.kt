package mattecarra.accapp.models

import mattecarra.accapp.acc._interface.AccInterface
import mattecarra.accapp.acc.ConfigUpdater
import mattecarra.accapp.acc.ConfigUpdaterEnable
import mattecarra.accapp.djs.DjsSchedule
import mattecarra.accapp.djs.ScheduleFile

data class Schedule(val isEnabled: Boolean, val time: String, val executeOnce: Boolean, val executeOnBoot: Boolean, val profile: ScheduleProfile) {
    private val timeRegex = """([0-9]{2})([0-9]{2})""".toRegex()

    fun getCommand(acc: AccInterface, controls: ConfigUpdaterEnable): String {
        val string = StringBuilder("${ScheduleFile.marker(profile.uid)} ")
        if (runsOnBoot()) string.append("${ScheduleFile.WAIT_FOR_ACC}; ")
        string.append("${ConfigUpdater(profile.accConfig, controls).concatenateCommands(acc)}")

        if(executeOnce)
            string.append("; : --delete")

        if(executeOnBoot)
            string.append("; ${ScheduleFile.ON_BOOT}")

        return string.toString()
    }

    fun getTime(): Time? {
        return if(isBootSchedule())
            null
        else
            timeRegex.find(time)?.destructured?.let { (hour: String, minute: String) ->
                Time(hour.toInt(), minute.toInt())
            }
    }

    fun runsOnBoot(): Boolean = isBootSchedule() || executeOnBoot

    fun isBootSchedule(): Boolean {
        return time == "boot"
    }

    fun toDjsSchedule(acc: AccInterface, controls: ConfigUpdaterEnable): DjsSchedule {
        return DjsSchedule(profile.uid, isEnabled, time, executeOnce, executeOnBoot, getCommand(acc, controls))
    }

    data class Time(val hour: Int, val minute: Int)
}
