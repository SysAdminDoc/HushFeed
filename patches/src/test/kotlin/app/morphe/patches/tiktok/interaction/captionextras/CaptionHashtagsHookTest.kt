package app.morphe.patches.tiktok.interaction.captionextras

import app.morphe.Fixtures
import app.morphe.patches.tiktok.interaction.feedtext.resolveFeedText
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a caption loses its hashtags (#777), each place before TikTok measures or draws it. */
class CaptionHashtagsHookTest {
    @Test
    fun `every way out of the finished caption goes through the switch`() {
        Fixtures.forEachDeclared { apk ->
            val fixture = CaptionFixture(apk)
            val patched = fixture.written(fixture.only(CaptionFinishFingerprint)) { dropCaptionHashtags() }
            val code = patched.code()
            val returns = code.indices.filter { code[it].opcode == Opcode.RETURN_OBJECT }
            assertTrue("${apk.name}: no caption comes back", returns.isNotEmpty())
            assertEquals("${apk.name}: a way out skips the switch",
                returns.map { it - 2 }, patched.callsTo(CAPTION_HASHTAGS, "captionText"))
            for (index in returns) {
                val text = (code[index] as OneRegisterInstruction).registerA
                assertEquals(text, (code[index - 2] as RegisterRangeInstruction).startRegister)
                assertEquals(text, (code[index - 1] as OneRegisterInstruction).registerA)
            }
        }
    }

    @Test
    fun `the short text is cleaned before the caption is folded to it`() {
        Fixtures.forEachDeclared { apk ->
            val fixture = CaptionFixture(apk)
            val folding = fixture.only(CaptionFoldingFingerprint)
            val text = foldedCaption(fixture.find(folding.definingClass)!!, folding)
            assertNotEquals(text.whole.name, text.short.name)
            val patched = fixture.written(folding) { dropShortCaptionHashtags(text) }
            val asked = patched.callsTo(CAPTION_HASHTAGS, "shortCaption")
            assertEquals("${apk.name}: the short text isn't cleaned once", 1, asked.size)
            val code = patched.code()
            assertEquals(text.whole.name, code[asked.single() - 2].getReference<FieldReference>()?.name)
            assertEquals(text.short.name, code[asked.single() - 1].getReference<FieldReference>()?.name)
            assertEquals(Opcode.IPUT_OBJECT, code[asked.single() + 2].opcode)
            assertEquals(text.short.name, code[asked.single() + 2].getReference<FieldReference>()?.name)
        }
    }

    /** The translation TikTok's server sends never passes the method that finishes a caption. */
    @Test
    fun `a caption put into the reader's language is cleaned before it's folded`() {
        Fixtures.forEachDeclared { apk ->
            val fixture = CaptionFixture(apk)
            val folded = fixture.only(CaptionFoldingFingerprint).definingClass
            val native = fixture.only(TranslatedCaptionFingerprint)
            assertEquals("${apk.name}: the whole text and the one it may fold instead", 2, native.unfinishedTexts(folded).size)
            val patched = fixture.written(native) { dropTranslatedHashtags(folded) }
            val texts = patched.unfinishedTexts(folded)
            assertEquals("${apk.name}: a text skips the switch",
                texts.map { it.first - 2 }, patched.callsTo(CAPTION_HASHTAGS, "captionText"))
            for ((index, text) in texts) {
                assertEquals(text, (patched.code()[index - 2] as RegisterRangeInstruction).startRegister)
                assertEquals(text, (patched.code()[index - 1] as OneRegisterInstruction).registerA)
            }
        }
    }

    @Test
    fun `the caption's own view measures to nothing when nothing is left`() {
        Fixtures.forEachDeclared { apk ->
            val fixture = CaptionFixture(apk)
            val measure = fixture.only(CaptionViewMeasureFingerprint)
            assertEquals("${apk.name}: this isn't the view the feed's caption is in",
                resolveFeedText { fixture.find(it) }.descriptionView.type, measure.definingClass)
            val lines = measure.captionLines()!!
            val patched = fixture.written(measure) { collapseEmptyCaption() }
            assertEquals("${apk.name}: an empty caption keeps its room",
                listOf(lines.first), patched.callsTo(CAPTION_HASHTAGS, "hidesCaption"))
            val code = patched.code()
            assertEquals(lines.second, (code[lines.first] as FiveRegisterInstruction).registerC)
            val sized = code.drop(lines.first).first { it.getReference<MethodReference>()?.name == "setMeasuredDimension" }
                    as FiveRegisterInstruction
            assertEquals("${apk.name}: the size isn't the view's own", patched.implementation!!.registerCount - 3, sized.registerC)
            assertEquals(sized.registerD, sized.registerE)
            assertEquals(Opcode.RETURN_VOID, code[code.indexOf(sized) + 1].opcode)
        }
    }

    @Test
    fun `a photo post's text and links change together before either is kept`() {
        Fixtures.forEachDeclared { apk ->
            val fixture = CaptionFixture(apk)
            val native = photoCaptionMethod(fixture.find(PHOTO_CAPTION)!!)
            val (index, links, text) = native.photoCaption()!!
            val patched = fixture.written(native) { dropPhotoHashtags() }
            assertEquals("${apk.name}: the links aren't moved", listOf(index), patched.callsTo(CAPTION_HASHTAGS, "photoLinks"))
            assertEquals("${apk.name}: the text isn't cleaned", listOf(index + 2), patched.callsTo(CAPTION_HASHTAGS, "photoText"))
            val code = patched.code()
            for (call in listOf(index, index + 2)) {
                assertEquals(text, (code[call] as FiveRegisterInstruction).registerC)
                assertEquals("${apk.name}: the links were moved before the text was read", links,
                    (code[call] as FiveRegisterInstruction).registerD)
            }
            assertEquals(text, (code[index + 3] as OneRegisterInstruction).registerA)
            assertEquals(links, (code[index + 4] as TwoRegisterInstruction).registerA)
            assertEquals(Opcode.IPUT_OBJECT, code[index + 5].opcode)
            assertEquals(links, (code[index + 5] as TwoRegisterInstruction).registerA)
        }
    }
}
