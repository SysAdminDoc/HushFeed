package app.morphe.patches.tiktok.interaction.captionextras

import app.morphe.Fixtures
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Where See translation is kept from a caption (#777): the caption's own link, and the row under it. */
class CaptionTranslateLinkHookTest {
    @Test
    fun `a caption leaves no room for the link and gives it no text`() {
        Fixtures.forEachDeclared { apk ->
            val fixture = CaptionFixture(apk)
            val same = fixture.only(CaptionSameLanguageFingerprint)
            val state = fixture.only(CaptionLinkStateFingerprint)
            assertEquals("${apk.name}: two different captions", same.definingClass, state.definingClass)

            val answered = fixture.written(same) { answerSameLanguage() }
            assertEquals("${apk.name}: the room for the link stays",
                listOf(0), answered.callsTo(CAPTION_TRANSLATE_LINK, "hide"))
            assertEquals(Opcode.RETURN, answered.code().drop(1).first { it.opcode.name.startsWith("return") }.opcode)

            val dropped = fixture.written(state) { dropLinkState() }
            assertEquals("${apk.name}: the link keeps its state", listOf(0), dropped.callsTo(CAPTION_TRANSLATE_LINK, "hide"))
            val cleared = dropped.code()[3]
            assertEquals(Opcode.CONST_16, cleared.opcode)
            assertEquals("${apk.name}: something else was cleared", dropped.implementation!!.registerCount - 1,
                (cleared as OneRegisterInstruction).registerA)
        }
    }

    @Test
    fun `the row under a caption is told it's empty before it makes a view`() {
        Fixtures.forEachDeclared { apk ->
            val fixture = CaptionFixture(apk)
            val patched = fixture.written(fixture.only(TranslationRowFingerprint)) { emptyTranslationRow() }
            assertEquals("${apk.name}: the row isn't asked about",
                listOf(0), patched.callsTo(CAPTION_TRANSLATE_LINK, "emptyRow"))
            val empty = patched.implementation!!.registerCount - 4
            assertEquals(empty, (patched.code()[0] as RegisterRangeInstruction).startRegister)
            assertEquals(empty, (patched.code()[1] as OneRegisterInstruction).registerA)
        }
    }

    /** On the S22 a photo post kept its button: its caption asks for the row, which never fills it again. */
    @Test
    fun `a caption that asks for the row, and the row's place, are told it stays away`() {
        Fixtures.forEachDeclared { apk ->
            val fixture = CaptionFixture(apk)
            val place = fixture.only(TranslationPlaceFingerprint)
            val call = fixture.only(TranslationRowCallFingerprint)
            assertNotEquals("${apk.name}: one method for both", place.name, call.name)
            for (method in listOf(place, call)) {
                val patched = fixture.written(method) { keepTranslationRowAway() }
                assertEquals("${apk.name}: ${method.name} isn't asked about",
                    listOf(0), patched.callsTo(CAPTION_TRANSLATE_LINK, "showRow"))
                val shown = patched.implementation!!.registerCount - 1
                assertEquals(shown, (patched.code()[0] as RegisterRangeInstruction).startRegister)
                assertEquals(shown, (patched.code()[1] as OneRegisterInstruction).registerA)
            }
        }
    }
}
