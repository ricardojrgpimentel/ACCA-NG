package mattecarra.accapp.djs

import mattecarra.accapp.utils.RootShell

/**
 * Edits the DJS schedule file one entry at a time.
 *
 * `djsc --append/--delete` and sed treat the text as a pattern or escape
 * sequence. Schedules carry arbitrary user commands, so entries are compared
 * and written literally instead, and the result replaces the file by rename.
 */
internal object ScheduleFile {
    const val CONFIG = "/data/adb/vr25/djs-data/config.txt"

    /** The separator is part of the marker: id 1 must not match id 10. */
    fun marker(id: Int) = ": accaScheduleId$id;"

    /** DJS runs any line containing " : --boot", even a disabled one. */
    fun line(schedule: DjsSchedule): String {
        val command = schedule.command.replace(Regex("[\\r\\n]+"), " ")
        return when {
            schedule.isEnabled -> "${schedule.time} $command"
            command.endsWith("; $ON_BOOT") -> "//${schedule.time} ${command.removeSuffix(ON_BOOT)}$ON_BOOT_DISABLED"
            else -> "//${schedule.time} $command"
        }
    }

    const val ON_BOOT = ": --boot"

    /**
     * DJS runs its boot entries at once, but ACC only starts when Android has
     * finished booting (it waits up to 5 minutes). Until it writes this file it
     * cannot save settings, and the schedule would be lost without any error.
     */
    const val WAIT_FOR_ACC = "n=0; until [ -f /dev/.vr25/acc/.config-ver ] || [ \$n -ge 200 ]; do sleep 2; n=\$((n+1)); done"
    private const val ON_BOOT_DISABLED = ":--boot"

    /** Writes [line] in place of the entry with this [id] (or at the end), or removes it when null. */
    fun replaceScript(id: Int, line: String?, config: String = CONFIG): String = """
        config=${RootShell.quote(config)}
        updated="${'$'}config.acca.${'$'}${'$'}"
        trap 'rm -f "${'$'}updated"' EXIT
        cp -p "${'$'}config" "${'$'}updated" || exit 1
        pending=${RootShell.quote(line.orEmpty())}
        {
            while IFS= read -r line || [ -n "${'$'}line" ]; do
                entry=${'$'}{line#//}
                case "${'$'}{entry#* }" in
                    ${RootShell.quote(marker(id))}*)
                        [ -z "${'$'}pending" ] || printf '%s\n' "${'$'}pending"
                        pending= ;;
                    *) printf '%s\n' "${'$'}line" ;;
                esac
            done < "${'$'}config"
            [ -z "${'$'}pending" ] || printf '%s\n' "${'$'}pending"
        } > "${'$'}updated" || exit 1
        mv -f "${'$'}updated" "${'$'}config"
    """.trimIndent()
}
