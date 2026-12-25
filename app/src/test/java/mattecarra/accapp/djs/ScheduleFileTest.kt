package mattecarra.accapp.djs

import mattecarra.accapp.acc.Acc
import mattecarra.accapp.acc.ConfigUpdaterEnable
import mattecarra.accapp.acc.v202107280.AccHandler
import mattecarra.accapp.djs.v202107280.DjsHandler
import mattecarra.accapp.models.AccConfig
import mattecarra.accapp.models.Schedule
import mattecarra.accapp.models.ScheduleProfile
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Runs the real edit script with the host shell against a temporary schedule file. */
class ScheduleFileTest {
    @get:Rule val folder = TemporaryFolder()
    private val handler = DjsHandler()

    private fun file(vararg lines: String) = folder.newFile("it's config.txt").apply { writeText(lines.joinToString("") { "$it\n" }) }

    private fun replace(file: File, id: Int, line: String?) {
        val process = ProcessBuilder("sh", "-c", ScheduleFile.replaceScript(id, line, file.absolutePath))
            .redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(output, 0, process.waitFor())
        assertEquals("No temporary files left", listOf(file.name), file.parentFile!!.list()!!.toList())
    }

    private fun entry(id: Int, command: String = "echo $id") = "2200 : accaScheduleId$id; $command"

    @Test fun deletingOneScheduleKeepsIdsThatStartWithTheSameDigits() {
        val file = file("versionCode=201908180", "# comment", entry(1), entry(10), "//" + entry(12), entry(2))
        replace(file, 1, null)
        assertEquals(listOf("versionCode=201908180", "# comment", entry(10), "//" + entry(12), entry(2)), file.readLines())
    }

    @Test fun editingChangesOnlyItsOwnLineInPlace() {
        val file = file(entry(10), "//" + entry(1), entry(11))
        replace(file, 1, entry(1, "changed"))
        assertEquals(listOf(entry(10), entry(1, "changed"), entry(11)), file.readLines())
    }

    @Test fun missingScheduleIsAddedAndCopiesLeftByTheOldPatternAreMerged() {
        val file = file(entry(1), entry(1))
        replace(file, 1, entry(1, "one"))
        replace(file, 2, entry(2))
        assertEquals(listOf(entry(1, "one"), entry(2)), file.readLines())
    }

    @Test fun commandsAreStoredLiterallyAndNeverRunWhileSaving() {
        val file = file(entry(10))
        val sentinel = File(folder.root.parentFile, "acca-must-not-exist-${System.nanoTime()}")
        val hook = "echo 'a b' # & \\n \\1; touch ${sentinel.absolutePath}; \$(touch ${sentinel.absolutePath})"
        val config = AccConfig(configOnBoot = hook, configOnPlug = "first\nsecond")
        val schedule = Schedule(true, "2200", true, true, ScheduleProfile(1, "Night", config))
            .toDjsSchedule(AccHandler(Acc.bundledVersion), ConfigUpdaterEnable())
        val line = ScheduleFile.line(schedule)
        repeat(2) { replace(file, 1, line) }

        assertEquals(listOf(entry(10), line), file.readLines())
        assertFalse(sentinel.exists())
        assertTrue(line, line.endsWith("; : --delete; : --boot"))
        // When DJS runs the line, ACC receives the hook exactly as typed.
        val acca = folder.newFolder("bin").resolve("acca").apply {
            writeText("#!/bin/sh\nprintf '%s\\n' \"\$@\"\n"); setExecutable(true)
        }
        val run = ProcessBuilder("sh", "-c", line.removePrefix("2200 ")
            .replace("/dev/.vr25/acc/acca", "'${acca.absolutePath}'")
            .replace("/dev/.vr25/acc/.config-ver", "'${acca.absolutePath}'").replace(": --delete; : --boot", ":")).start()
        val arguments = run.inputStream.bufferedReader().readLines()
        assertEquals(0, run.waitFor())
        assertTrue(arguments.contains("apply_on_boot=$hook"))
        assertTrue(arguments.contains("apply_on_plug=first second"))
        assertFalse(sentinel.exists())
    }

    @Test fun onlyBootSchedulesWaitForAccBeforeSavingSettings() {
        fun command(time: String, onBoot: Boolean) = Schedule(true, time, false, onBoot, ScheduleProfile(1, "", AccConfig()))
            .getCommand(AccHandler(Acc.bundledVersion), ConfigUpdaterEnable())
        for (command in listOf(command("boot", false), command("2200", true))) {
            assertTrue(command.startsWith(": accaScheduleId1; ${ScheduleFile.WAIT_FOR_ACC}; env "))
            assertEquals(1, handler.parse("boot $command")?.scheduleProfileId)
        }
        assertFalse(command("2200", false).contains("until"))

        val ready = folder.newFile()
        ready.delete()
        val wait = ScheduleFile.WAIT_FOR_ACC.replace("/dev/.vr25/acc/.config-ver", "'${ready.absolutePath}'")
        val process = ProcessBuilder("sh", "-c", "$wait; echo saved").start()
        Thread.sleep(300)
        assertTrue(process.isAlive)
        ready.createNewFile()
        assertTrue(process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals("saved", process.inputStream.bufferedReader().readText().trim())
    }

    @Test fun scheduleTypesSurviveSavingAndReading() {
        for (enabled in listOf(true, false)) for (once in listOf(true, false)) for (boot in listOf(true, false)) {
            val command = entry(7).removePrefix("2200 ") + (if (once) "; : --delete" else "") + if (boot) "; : --boot" else ""
            val line = ScheduleFile.line(DjsSchedule(7, enabled, "0630", once, boot, command))
            val read = requireNotNull(handler.parse(line))
            assertEquals(listOf(7, enabled, "0630", once, boot),
                listOf(read.scheduleProfileId, read.isEnabled, read.time, read.executeOnce, read.executeOnBoot))
            // djs.sh runs every line containing " : --boot" when the phone starts.
            assertEquals(enabled && boot, line.contains(" : --boot"))
        }
        assertNull(handler.parse("#2200 acc pc=45"))
        assertNull(handler.parse("2200 reboot -p"))
    }
}
