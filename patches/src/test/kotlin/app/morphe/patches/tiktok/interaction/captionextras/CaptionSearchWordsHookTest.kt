package app.morphe.patches.tiktok.interaction.captionextras

import app.morphe.Fixtures
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The words TikTok marks for a search in a caption (#777). The method that marks them leaves a
 * translated caption plain, on a flag it takes, and the patch asks the switch right before that
 * flag is read.
 */
class CaptionSearchWordsHookTest {
    @Test
    fun `the switch is asked right before TikTok reads whether the caption is translated`() {
        Fixtures.forEachDeclared { apk ->
            val fixture = CaptionFixture(apk)
            val native = fixture.only(CaptionFinishFingerprint)
            val (check, flag) = native.plainCaptionCheck()
            assertEquals("${apk.name}: more than one read of the flag", listOf(check), native.code().indices.filter {
                val read = native.code()[it]
                read.opcode == Opcode.IF_EQZ && (read as OneRegisterInstruction).registerA == flag
            })

            val patched = fixture.written(native) { keepCaptionWordsPlain() }

            val asked = patched.callsTo(CAPTION_SEARCH_WORDS, "plain")
            assertEquals("${apk.name}: the switch isn't asked once", 1, asked.size)
            val code = patched.code()
            assertEquals(flag, (code[asked.single()] as RegisterRangeInstruction).startRegister)
            assertEquals(Opcode.MOVE_RESULT, code[asked.single() + 1].opcode)
            assertEquals(flag, (code[asked.single() + 1] as OneRegisterInstruction).registerA)
            assertEquals(Opcode.IF_EQZ, code[asked.single() + 2].opcode)
            assertEquals(flag, (code[asked.single() + 2] as OneRegisterInstruction).registerA)
        }
    }
}
