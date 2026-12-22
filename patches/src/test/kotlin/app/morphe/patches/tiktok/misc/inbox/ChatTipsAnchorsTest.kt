/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

private const val CHAT_TIPS = "Lapp/morphe/extension/tiktok/inbox/ChatTips;"
private const val NOTICE_LINE =
    "Lcom/ss/android/ugc/aweme/im/sdk/chat/ui/base/assems/skeleton/slot/NoticeReusedSkeletonUIContent;"
private const val CHAT_ACTION_BAR = "Lapp/morphe/extension/tiktok/inbox/ChatActionBar;"

/**
 * Hide chat tips and Hide the shortcuts above the message box (#681): the chat's note insert and
 * its intercept branch, the note kinds ChatTips names, and the action bar's view, on every
 * declared build, with each hook applied to the real method.
 */
class ChatTipsAnchorsTest {
    @Test
    fun `the note insert is one method and the hook joins TikTok's own intercept check`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val taken = matches(classesOf(apk)) { method, classDef -> ChatTipInsertFingerprint.takes(method, classDef) }
            assertEquals("$version: note inserts", 1, taken.size)
            val native = taken.single()
            val stock = native.implementation!!.instructions.toList()

            val branch = chatTipInterceptBranch(native)
            val answer = (stock[branch] as OneRegisterInstruction).registerA
            assertEquals(Opcode.MOVE_RESULT, stock[branch - 1].opcode)
            assertEquals(Opcode.INVOKE_INTERFACE, stock[branch - 2].opcode)
            // The intercepted branch is the fall-through, and it logs right after its null check.
            assertTrue("$version: the log follows the branch",
                (branch + 1..branch + 3).any { stock[it].getReference<com.android.tools.smali.dexlib2.iface.reference.StringReference>()?.string == CHAT_TIP_INTERCEPTED_LOG })

            // Nothing else lands on the branch, so the hook runs only after TikTok's own answer.
            val offsets = offsetsOf(stock)
            assertFalse("$version: a jump onto the branch", stock.any { instruction ->
                instruction is OffsetInstruction &&
                    offsets[stock.indexOf(instruction)] + instruction.codeOffset == offsets[branch]
            })

            // The note's parameter register still holds it: nothing before the branch writes it.
            val protocol = chatTipProtocolParameter(native)
            val register = parameterRegister(native, protocol)
            assertFalse("$version: $protocol is written before the branch", stock.take(branch).any { instruction ->
                instruction.opcode.setsRegister() && instruction is OneRegisterInstruction && instruction.registerA == register
            })

            val hooked = MutableMethod(native)
            val before = hooked.implementation!!.instructions.toList()
            hooked.hideChatTips()
            val after = hooked.implementation!!.instructions.toList()
            assertEquals(before.size + 3, after.size)
            (0 until branch).forEach { assertSame(before[it], after[it]) }
            (branch until before.size).forEach { assertSame(before[it], after[it + 3]) }

            assertEquals(listOf(Opcode.IF_NEZ, Opcode.INVOKE_STATIC_RANGE, Opcode.MOVE_RESULT),
                after.subList(branch, branch + 3).map { it.opcode })
            assertEquals(answer, (after[branch] as OneRegisterInstruction).registerA)
            assertEquals("$version: TikTok's own intercept skips the call",
                branch + 3, (after[branch] as BuilderOffsetInstruction).target.location.index)
            val call = after[branch + 1] as RegisterRangeInstruction
            assertEquals(register, call.startRegister)
            assertEquals(1, call.registerCount)
            val reference = call.getReference<MethodReference>()!!
            assertEquals(CHAT_TIPS, reference.definingClass)
            assertEquals("hide", reference.name)
            assertEquals("I", reference.returnType)
            assertEquals(listOf("Ljava/lang/Object;"), reference.parameterTypes.map(CharSequence::toString))
            assertEquals(answer, (after[branch + 2] as OneRegisterInstruction).registerA)
            // TikTok's own body already meets two of its classes at a label, which this check can't
            // judge without the class tree, so the hook has to add nothing to what the stock body shows.
            val stockProblems = BridgeTypeFlow.check(MutableMethod(native))
                .map { BridgeTypeFlow.Problem(if (it.index >= branch) it.index + 3 else it.index, it.message) }
            assertEquals("$version: register types", stockProblems.toSet(), BridgeTypeFlow.check(hooked).toSet())
        }
    }

    @Test
    fun `every note kind ChatTips hides is a chat note class on every declared build`() {
        val names = tipNames()
        assertTrue("ChatTips names ${names.size} kinds", names.size >= 3)
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val notes = classesOf(apk).filter { FAKE_MSG_PROTOCOL in it.interfaces }.map { it.type }.toSet()
            names.forEach { name ->
                assertTrue("$version: $name is no longer a chat note", "L${name.replace('.', '/')};" in notes)
            }
        }
    }

    @Test
    fun `every sticker hint under a message goes through one method that asks the extension first`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val classes = classesOf(apk)
            val taken = matches(classes) { method, classDef -> ChatStickerHintFingerprint.takes(method, classDef) }
            assertEquals("$version: sticker hint writers", 1, taken.size)
            val native = taken.single()

            // The chat's notice line is what calls it, once per hint, and each call names a hint kind.
            val callers = classes.flatMap { it.methods }.flatMap { method ->
                val code = method.implementation?.instructions?.toList().orEmpty()
                code.indices.filter { index ->
                    code[index].getReference<MethodReference>()?.let {
                        it.definingClass == native.definingClass && it.name == native.name &&
                            it.parameterTypes.map(CharSequence::toString) == native.parameterTypes.map(CharSequence::toString)
                    } == true
                }.map { index -> Triple(method, code, index) }
            }
            assertEquals("$version: callers", setOf(NOTICE_LINE), callers.map { it.first.definingClass }.toSet())
            val kinds = callers.map { (_, code, index) ->
                (index downTo 0).firstNotNullOf { at ->
                    code[at].getReference<FieldReference>()?.takeIf { it.type == it.definingClass }?.name
                }
            }
            assertEquals("$version: hint kinds", setOf("SA_RECEIVE_INLINE_MESSAGE", "RECEIVING_PHOTO_STICKER",
                "SENDING_PHOTO_STICKER", "SENDING_LOCAL_VIDEO_STICKER"), kinds.toSet())

            val hooked = MutableMethod(native)
            val before = hooked.implementation!!.instructions.toList()
            hooked.hideStickerHints()
            val after = hooked.implementation!!.instructions.toList()
            assertEquals(before.size + 4, after.size)
            before.indices.forEach { assertSame(before[it], after[it + 4]) }
            assertEquals(listOf(Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.RETURN_VOID),
                after.take(4).map { it.opcode })
            assertEquals("$version: off goes to TikTok's own first line",
                4, (after[2] as BuilderOffsetInstruction).target.location.index)
            val reference = after[0].getReference<MethodReference>()!!
            assertEquals(CHAT_TIPS, reference.definingClass)
            assertEquals("hideStickerHint", reference.name)
            assertEquals("Z", reference.returnType)
            assertEquals("$version: register types", emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(hooked))
        }
    }

    @Test
    fun `the shortcut row's view goes to the extension first thing on every declared build`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val taken = matches(classesOf(apk)) { method, classDef -> ChatActionBarViewCreatedFingerprint.takes(method, classDef) }
            assertEquals("$version: action bar views", 1, taken.size)
            val native = taken.single()
            val stock = native.implementation!!.instructions.toList()
            assertFalse("$version: a jump onto index 0", stock.any { it is OffsetInstruction && it.codeOffset == -offsetsOf(stock)[stock.indexOf(it)] })

            val hooked = MutableMethod(native)
            val before = hooked.implementation!!.instructions.toList()
            hooked.hideChatActionBar()
            val after = hooked.implementation!!.instructions.toList()
            assertEquals(before.size + 1, after.size)
            before.indices.forEach { assertSame(before[it], after[it + 1]) }
            val call = after.first() as RegisterRangeInstruction
            assertEquals(Opcode.INVOKE_STATIC_RANGE, call.opcode)
            assertEquals("$version: p1 is the view", native.implementation!!.registerCount - 1, call.startRegister)
            assertEquals(1, call.registerCount)
            val reference = call.getReference<MethodReference>()!!
            assertEquals(CHAT_ACTION_BAR, reference.definingClass)
            assertEquals("hide", reference.name)
            assertEquals(listOf("Landroid/view/View;"), reference.parameterTypes.map(CharSequence::toString))
            assertEquals("$version: register types", emptyList<BridgeTypeFlow.Problem>(), BridgeTypeFlow.check(hooked))
        }
    }

    /** The class names in ChatTips' list, read from its source. */
    private fun tipNames(): List<String> {
        val relative = "extensions/tiktok/src/main/java/app/morphe/extension/tiktok/inbox/ChatTips.java"
        val source = File(relative).takeIf { it.isFile } ?: File("../$relative")
        assertTrue("could not find ChatTips.java from ${File(".").absolutePath}", source.isFile)
        return Regex("\"(com\\.ss\\.android\\.[A-Za-z0-9_.]+)\"").findAll(source.readText()).map { it.groupValues[1] }.toList()
    }

    /** The register a `pN` name stands for in [method]. */
    private fun parameterRegister(method: Method, name: String): Int {
        val parameters = method.parameterTypes.map(CharSequence::toString)
        val self = if (com.android.tools.smali.dexlib2.AccessFlags.STATIC.isSet(method.accessFlags)) 0 else 1
        val ins = self + parameters.sumOf { if (it == "J" || it == "D") 2 else 1 }
        return method.implementation!!.registerCount - ins + name.removePrefix("p").toInt()
    }

    /** Each instruction's code offset, in 16-bit units from the start. */
    private fun offsetsOf(code: List<com.android.tools.smali.dexlib2.iface.instruction.Instruction>): IntArray {
        val offsets = IntArray(code.size)
        var at = 0
        code.forEachIndexed { index, instruction ->
            offsets[index] = at
            at += instruction.codeUnits
        }
        return offsets
    }

    private fun matches(classes: List<ClassDef>, take: (Method, ClassDef) -> Boolean): List<Method> =
        classes.flatMap { classDef -> classDef.methods.filter { take(it, classDef) } }

    private fun classesOf(apk: File): List<ClassDef> {
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        return container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
    }
}
