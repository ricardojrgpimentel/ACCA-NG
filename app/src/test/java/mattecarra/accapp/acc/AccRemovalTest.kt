package mattecarra.accapp.acc

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AccRemovalTest {
    @get:Rule val folder = TemporaryFolder()

    private fun run(script: String): Int = ProcessBuilder("sh", "-c", script.replace("/system/bin/sh", "sh"))
        .redirectErrorStream(true).start().let { it.inputStream.readBytes(); it.waitFor() }

    private fun module(name: String, uninstaller: String): File = folder.newFolder(name).apply {
        resolve("module.prop").writeText("id=$name\n")
        resolve("uninstall.sh").writeText(uninstaller)
    }

    private val header = "# Examples\n#2200 acc pc=45\nversionCode=201908180\n\n"

    @Test fun schedulerWithOnlyOurSchedulesIsRemoved() {
        for ((index, entries) in listOf("", "2200 : accaScheduleId1; true\n//boot : accaScheduleId12; true; :--boot\n").withIndex()) {
            val djs = module("djs$index", "rm -rf '${folder.root}/djs$index'\n")
            val config = folder.newFile("only$index").apply { writeText(header + entries) }
            assertEquals(0, run(AccRemoval.schedulerScript(djs.path, config.path)))
            assertFalse(djs.exists())
        }
    }

    @Test fun schedulerUsedForOtherThingsOnlyLosesOurSchedules() {
        val djs = module("djs", "rm -rf '${folder.root}/djs'\n")
        val config = folder.newFile("shared")
        config.writeText(header + "0600 reboot\n2200 : accaScheduleId1; true\n//0700 : accaScheduleId2; true\n")
        assertEquals(0, run(AccRemoval.schedulerScript(djs.path, config.path)))
        assertTrue(djs.exists())
        assertEquals(header + "0600 reboot\n", config.readText())
    }

    @Test fun removalSucceedsOnlyWhenTheEngineIsGone() {
        val removable = module("acc", "rm -rf '${folder.root}/acc'\n")
        assertEquals(0, run(AccRemoval.engineScript(removable.path)))
        assertEquals("Removing again is not an error", 0, run(AccRemoval.engineScript(removable.path)))
        assertTrue(run(AccRemoval.engineScript(module("stuck", "exit 0\n").path)) != 0)
    }
}
