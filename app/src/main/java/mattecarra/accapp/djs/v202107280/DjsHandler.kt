package mattecarra.accapp.djs.v202107280

import mattecarra.accapp.utils.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mattecarra.accapp.djs.DjsInterface
import mattecarra.accapp.djs.DjsSchedule
import mattecarra.accapp.djs.ScheduleFile

class DjsHandler: DjsInterface {
    private val SCHEDULE = """^\s*(//)?([0-9]{4}|boot) (.*)""".toRegex()
    private val ID_REGEX = """^: accaScheduleId(\d+);""".toRegex()
    private val EXECUTE_ONCE_REGEX = """; : --delete(;|$)""".toRegex()
    private val EXECUTE_ON_BOOT_REGEX = """; : ?--boot(;|$)""".toRegex()

    override suspend fun list(): List<DjsSchedule> = withContext(Dispatchers.IO) {
        RootShell.exec("/dev/.vr25/djs/djsc --list .").out.mapNotNull(::parse)
    }

    internal fun parse(line: String): DjsSchedule? {
        val (disabled, time, command) = SCHEDULE.find(line)?.destructured ?: return null
        val id = ID_REGEX.find(command)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return DjsSchedule(id, disabled.isEmpty(), time,
            EXECUTE_ONCE_REGEX.containsMatchIn(command),
            EXECUTE_ON_BOOT_REGEX.containsMatchIn(command), command)
    }

    override suspend fun save(schedule: DjsSchedule): Boolean =
        replace(schedule.scheduleProfileId, ScheduleFile.line(schedule))

    override suspend fun deleteById(id: Int): Boolean = replace(id, null)

    private suspend fun replace(id: Int, line: String?): Boolean = withContext(Dispatchers.IO) {
        // DJS creates its schedule file when the service first starts.
        val prepare = "[ -f ${ScheduleFile.CONFIG} ] || { /data/adb/vr25/djs/service.sh; sleep 2; }\n"
        RootShell.execScript(prepare + ScheduleFile.replaceScript(id, line)).isSuccess
    }

    override suspend fun stop(): Boolean = withContext(Dispatchers.IO) {
        RootShell.exec("/dev/.vr25/djs/djs-stop").isSuccess
    }
}
