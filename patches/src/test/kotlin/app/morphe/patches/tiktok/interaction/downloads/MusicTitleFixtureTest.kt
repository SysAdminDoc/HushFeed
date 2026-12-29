package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.Fixtures
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * OriginalSoundDownloads names a saved sound after its title, read through SoundIdentity.nameOf.
 * TikTok's Music model has no getTitle or title on 48.4.2; the sound name lives in `musicName`
 * behind `getMusicName()`. This holds the getter and field nameOf reads first to each declared
 * build, so a rename shows here instead of as sounds saved under their ID.
 */
class MusicTitleFixtureTest {
    private val music = "Lcom/ss/android/ugc/aweme/music/model/Music;"

    @Test
    fun `the sound name getter the extension reads first returns the Music title field`() {
        val (getter, field) = soundNameMembers()
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val owner = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .first { it.type == music }
            assertTrue(
                "${apk.name}: Music has no String field $field",
                owner.fields.any { it.name == field && it.type == "Ljava/lang/String;" && !AccessFlags.STATIC.isSet(it.accessFlags) },
            )
            val method = owner.methods.singleOrNull {
                it.name == getter && it.parameterTypes.isEmpty() && it.returnType == "Ljava/lang/String;"
            } ?: throw AssertionError("${apk.name}: Music has no $getter()String")
            assertTrue("${apk.name}: $getter is not public", AccessFlags.PUBLIC.isSet(method.accessFlags))
            assertTrue("${apk.name}: $getter is static", !AccessFlags.STATIC.isSet(method.accessFlags))
            val read = method.implementation!!.instructions.single { it.opcode == Opcode.IGET_OBJECT }
            val reference = (read as ReferenceInstruction).reference as FieldReference
            assertEquals("${apk.name}: $getter reads another field", field, reference.name)
            assertEquals(music, reference.definingClass)
        }
    }

    private fun soundNameMembers(): Pair<String, String> {
        val repo = if (File("src/main/kotlin").isDirectory) File("..") else File(".")
        val source = File(repo, "extensions/tiktok/src/main/java/app/morphe/extension/tiktok/feedfilter/SoundIdentity.java").readText()
        val names = Regex("""nameOf\(Object music\)[^}]*?Reflect\.string\(music, "(\w+)", "(\w+)"\)""").find(source)
            ?: throw AssertionError("SoundIdentity.nameOf no longer reads a getter and field pair first")
        return names.groupValues[1] to names.groupValues[2]
    }
}
