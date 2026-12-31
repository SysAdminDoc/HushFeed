/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.feedtext

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.publishdate.LiteAuthorRowBindFingerprint
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Feed text sizes on TikTok Lite 47.8.2 (#860). The caption is sized where Lite's caption bind
 * stores its links' size on the caption view, and the name and date at the end of the author
 * row's bind. Both views are text views, so the extension takes them as TextView.
 */
class LiteFeedTextTest {
    private val classes: Map<String, ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
            .associateBy { it.type }
    }

    private fun only(fingerprint: app.morphe.patcher.Fingerprint): Pair<ClassDef, Method> {
        val found = classes.values.flatMap { owner -> owner.methods.filter { fingerprint.takes(it, owner) }.map { owner to it } }
        assertEquals("${found.map { "${it.first.type}->${it.second.name}" }}", 1, found.size)
        return found.single()
    }

    private fun mutable(found: Pair<ClassDef, Method>): MutableMethod = MutableClass(found.first).methods.single {
        it.name == found.second.name &&
            it.parameterTypes.map(CharSequence::toString) == found.second.parameterTypes.map(CharSequence::toString)
    }

    private fun code(method: Method): List<Instruction> = method.implementation!!.instructions.filter { it.opcode != Opcode.NOP }

    private fun Instruction.call(): MethodReference? = (this as? ReferenceInstruction)?.reference as? MethodReference

    private fun Instruction.field(): FieldReference? = (this as? ReferenceInstruction)?.reference as? FieldReference

    private fun Instruction.registers() = (this as FiveRegisterInstruction).let {
        listOf(it.registerC, it.registerD, it.registerE, it.registerF, it.registerG).take(it.registerCount)
    }

    private fun Instruction.callsExtension(name: String) = call()?.let {
        it.definingClass == LITE_FEED_TEXT && it.name == name
    } == true

    /** A widened goto is the same jump. */
    private fun kind(instruction: Instruction) = when (instruction.opcode) {
        Opcode.GOTO_16, Opcode.GOTO_32 -> Opcode.GOTO
        else -> instruction.opcode
    }

    /** Whether [type] is a TextView, walking its superclasses through the APK. */
    private fun isTextView(type: String): Boolean {
        var current: String? = type
        while (current != null) {
            if (current == "Landroid/widget/TextView;") return true
            current = classes[current]?.superclass
        }
        return false
    }

    @Test
    fun `the caption bind is the one Lite's video cell builds by default, on a text view`() {
        val (owner, _) = only(LiteCaptionBindFingerprint)
        // Lite's caption picker builds this widget while new_video_desc_view is 0 and the other one past it.
        val pickers = classes.values.flatMap { it.methods }.filter { method ->
            method.implementation?.instructions?.any {
                it.opcode == Opcode.NEW_INSTANCE && ((it as ReferenceInstruction).reference as TypeReference).type == owner.type
            } == true
        }
        assertTrue("nothing builds the caption widget ${owner.type}", pickers.isNotEmpty())
        val method = mutable(only(LiteCaptionBindFingerprint))
        val view = method.implementation!!.instructions.toList()[planLiteCaptionSize(method).first().index].field()!!.definingClass
        assertTrue("$view is not a TextView", isTextView(view))
    }

    @Test
    fun `each stored link size goes through the extension with the caption view first`() {
        val method = mutable(only(LiteCaptionBindFingerprint))
        val stock = code(method)
        val sites = planLiteCaptionSize(method)
        assertEquals(2, sites.size)
        val field = method.implementation!!.instructions.toList()[sites[0].index].field()
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.hookLiteCaptionSize(sites)
        val code = code(method)
        val stores = code.withIndex().filter { it.value.opcode == Opcode.IPUT && it.value.field() == field }.map { it.index }
        assertEquals(2, stores.size)
        stores.zip(sites).forEach { (store, site) ->
            val call = code[store - 2]
            assertTrue("no caption call before ${code[store]}", call.callsExtension("caption"))
            assertEquals(listOf("Landroid/widget/TextView;", "F"), call.call()!!.parameterTypes.map(CharSequence::toString))
            assertEquals("F", call.call()!!.returnType)
            assertEquals(listOf(site.view, site.value), call.registers())
            assertEquals(Opcode.MOVE_RESULT, code[store - 1].opcode)
            assertEquals(site.value, (code[store - 1] as OneRegisterInstruction).registerA)
            assertEquals(site.value, (code[store] as TwoRegisterInstruction).registerA)
            assertEquals(site.view, (code[store] as TwoRegisterInstruction).registerB)
        }
        val kept = code.indices.filterNot { i ->
            code[i].callsExtension("caption") || (i > 0 && code[i - 1].callsExtension("caption"))
        }
        assertEquals(stock.map { kind(it) }, kept.map { kind(code[it]) })
        assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
    }

    @Test
    fun `a photo caption's paint is sized after every font it's given, and its line height with it`() {
        val isTextPaint = { type: String -> classes[type]?.superclass == "Landroid/text/TextPaint;" }
        val fold = mutable(only(LitePhotoCaptionFingerprint))
        val fonts = litePaintFonts(fold, isTextPaint)
        assertEquals(LITE_PHOTO_FONTS, fonts.size)
        val builder = classes.getValue(litePhotoTextBuilder(fold))
        val build = mutable(builder to litePhotoTextBuild(builder, isTextPaint))
        val font = litePaintFonts(build, isTextPaint).single()
        val (_, height) = litePhotoLineHeight(build, font)
        // That height is the one the builder's line height span is made with.
        val span = code(build).first { instruction ->
            instruction.opcode == Opcode.INVOKE_DIRECT && instruction.call()?.let { call ->
                call.name == "<init>" && classes[call.definingClass]?.interfaces.orEmpty()
                    .any { it.startsWith("Landroid/text/style/LineHeightSpan") }
            } == true
        }
        assertEquals(height, span.registers()[1])

        val foldBefore = BridgeTypeFlow.check(fold).map { it.message }
        val foldStock = code(fold)
        fold.hookLitePhotoFonts(fonts)
        val folded = code(fold)
        assertEquals(foldStock.map { kind(it) }, folded.filterNot { it.callsExtension("photoFont") }.map { kind(it) })
        folded.indices.filter { folded[it].callsExtension("photoFont") }.let { hooks ->
            assertEquals(LITE_PHOTO_FONTS, hooks.size)
            hooks.forEach {
                assertTrue(isTextPaint(folded[it - 1].call()!!.definingClass))
                assertEquals(folded[it - 1].registers()[0], (folded[it] as RegisterRangeInstruction).startRegister)
            }
        }
        assertEquals(foldBefore, BridgeTypeFlow.check(fold).map { it.message })

        val buildBefore = BridgeTypeFlow.check(build).map { it.message }
        val buildStock = code(build)
        build.hookLitePhotoBuild(font)
        val built = code(build)
        val hook = built.indexOfFirst { it.callsExtension("photoCaption") }
        assertEquals(listOf(font.paint, height), built[hook].registers())
        assertEquals(Opcode.MOVE_RESULT, built[hook + 1].opcode)
        assertEquals(height, (built[hook + 1] as OneRegisterInstruction).registerA)
        assertEquals(buildStock.map { kind(it) },
            built.filterIndexed { index, _ -> index != hook && index != hook + 1 }.map { kind(it) })
        assertEquals(buildBefore, BridgeTypeFlow.check(build).map { it.message })
    }

    @Test
    fun `the author row hands its name and date views over at its return`() {
        val method = mutable(only(LiteAuthorRowBindFingerprint))
        val stock = code(method)
        val site = planLiteAuthorSize(method)
        assertTrue("${site.name.type} is not a TextView", isTextView(site.name.type))
        assertTrue("${site.date.type} is not a TextView", isTextView(site.date.type))
        // The name is the view Lite gives its font, the date the one it writes the formatted date into.
        assertTrue(stock.any { it.call()?.name == "setTuxFont" })
        assertTrue(site.name.toString() != site.date.toString())
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.hookLiteAuthorSize(site)
        val code = code(method)
        val returns = code.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }.map { it.index }
        assertEquals(stock.count { it.opcode == Opcode.RETURN_VOID }, returns.size)
        returns.forEach { index ->
            val call = code[index - 1]
            assertTrue(call.callsExtension("authorRow"))
            assertEquals(listOf(site.scratch.first, site.scratch.second), call.registers())
            assertEquals(Opcode.IGET_OBJECT, code[index - 3].opcode)
            assertEquals(site.name, code[index - 3].field())
            assertEquals(site.self, (code[index - 3] as TwoRegisterInstruction).registerB)
            assertEquals(site.date, code[index - 2].field())
            assertEquals(site.self, (code[index - 2] as TwoRegisterInstruction).registerB)
        }
        val kept = code.indices.filterNot { i -> returns.any { i in it - 3 until it } }
        assertEquals(stock.map { kind(it) }, kept.map { kind(code[it]) })
        assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
    }
}
