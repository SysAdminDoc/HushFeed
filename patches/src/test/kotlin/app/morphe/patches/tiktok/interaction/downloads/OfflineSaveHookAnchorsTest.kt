/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val RUN_CONTEXT = "Landroid/content/Context;"
private const val RUN_PACKAGE = "Lcom/ss/android/ugc/aweme/share/base/model/BaseSharePackage;"
private const val CHECK_VIDEO = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"

/**
 * What the offline Download hook (#647) takes, held to each declared build: the one static method
 * TikTok's share and long press menus run an action through, its one question to the action about
 * a connection, and the extension seeing the answer before TikTok branches on it. The method is
 * found here by another of its outcomes, ACTIVITY_STATUS_ERROR, so the count doesn't lean on the
 * fingerprint's own tell.
 */
class OfflineSaveHookAnchorsTest {
    @Test
    fun `each declared build has one run method and the fingerprint takes exactly it`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val byShape = methodsOf(apk) { _, method -> isRunShape(method) }
            val byFingerprint = methodsOf(apk) { classDef, method -> ShareActionRunFingerprint.takes(method, classDef) }
            assertEquals("$version: run methods ${byShape.map { it.first.type + it.second.name }}", 1, byShape.size)
            assertEquals(
                "$version: the fingerprint took ${byFingerprint.map { it.first.type + it.second.name }}",
                byShape.map { it.first.type to it.second.name },
                byFingerprint.map { it.first.type to it.second.name },
            )
        }
    }

    @Test
    fun `the action's answer goes through the extension before TikTok branches on it`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val native = methodsOf(apk) { _, method -> isRunShape(method) }.single().second
            val before = native.implementation!!.instructions.toList()
            val action = native.implementation!!.registerCount - 1
            val answer = native.networkAnswerIndex()

            // The question: a no-argument boolean call on the action, the method's last parameter.
            val question = before[answer - 1]
            assertEquals("$version: the question", Opcode.INVOKE_INTERFACE, question.opcode)
            assertEquals("$version: asked of the action", action, (question as FiveRegisterInstruction).registerC)
            val register = (before[answer] as OneRegisterInstruction).registerA
            // TikTok branches on the answer next, and nothing else lands on that branch.
            val branch = before[answer + 1]
            assertEquals("$version: TikTok's branch on the answer", Opcode.IF_EQZ, branch.opcode)
            assertEquals("$version: on the answer's register", register, (branch as OneRegisterInstruction).registerA)
            val offsets = offsetsOf(before)
            val landings = before.indices.filter { before[it] is OffsetInstruction }
                .map { offsets[it] + (before[it] as OffsetInstruction).codeOffset }
            assertTrue("$version: something branches onto TikTok's branch", offsets[answer + 1] !in landings)

            val hooked = MutableMethod(native)
            hooked.askPlayerCacheBeforeTheNetwork()
            val after = hooked.implementation!!.instructions.toList()
            val call = after[answer + 1]
            assertEquals("$version: the hook", Opcode.INVOKE_STATIC, call.opcode)
            val target = call.getReference<MethodReference>()!!
            assertEquals(OFFLINE_SAVE_PLAYER_CACHE, target.definingClass)
            assertEquals("needsNetwork", target.name)
            assertEquals(listOf("I", "Ljava/lang/Object;"), target.parameterTypes.map { it.toString() })
            assertEquals("Z", target.returnType)
            assertEquals("$version: given the answer", register, (call as FiveRegisterInstruction).registerC)
            assertEquals("$version: and the action", action, call.registerD)
            assertEquals("$version: its answer replaces TikTok's", Opcode.MOVE_RESULT, after[answer + 2].opcode)
            assertEquals(register, (after[answer + 2] as OneRegisterInstruction).registerA)
            assertEquals(
                "$version: TikTok's own code is kept",
                kinds(before),
                kinds(after.take(answer + 1) + after.drop(answer + 3)),
            )
        }
    }

    @Test
    fun `each declared build has one download check and the fingerprint takes exactly it`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val byShape = methodsOf(apk) { _, method -> isCheckShape(method) }
            val byFingerprint = methodsOf(apk) { classDef, method -> DownloadCheckFingerprint.takes(method, classDef) }
            assertEquals("$version: download checks ${byShape.map { it.first.type + it.second.name }}", 1, byShape.size)
            assertEquals(
                "$version: the fingerprint took ${byFingerprint.map { it.first.type + it.second.name }}",
                byShape.map { it.first.type to it.second.name },
                byFingerprint.map { it.first.type to it.second.name },
            )
        }
    }

    @Test
    fun `the phone's answer goes through the extension before the download check branches on it`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val (helpers, checks) = methodsOf(apk) { classDef, method -> isNetworkHelper(classDef, method) || isCheckShape(method) }
                .partition { (classDef, method) -> isNetworkHelper(classDef, method) }
            val native = checks.single().second
            // TikTok's own is-the-network-up helper asks the same question.
            val networkQuestions = helpers.flatMap { (_, method) ->
                method.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>()?.let { ref -> ref.definingClass + ref.name } }
            }
            val before = native.implementation!!.instructions.toList()
            val answer = native.connectionAnswerIndex()

            val question = before[answer - 1].getReference<MethodReference>()!!
            assertTrue("$version: ${question.definingClass}${question.name} is the network question", question.definingClass + question.name in networkQuestions)
            val register = (before[answer] as OneRegisterInstruction).registerA
            val branch = before[answer + 1]
            assertEquals("$version: TikTok's branch on the answer", Opcode.IF_EQZ, branch.opcode)
            assertEquals("$version: on the answer's register", register, (branch as OneRegisterInstruction).registerA)
            val offsets = offsetsOf(before)
            val landings = before.indices.filter { before[it] is OffsetInstruction }
                .map { offsets[it] + (before[it] as OffsetInstruction).codeOffset }
            assertTrue("$version: something branches onto TikTok's branch", offsets[answer + 1] !in landings)

            val hooked = MutableMethod(native)
            hooked.countAHeldVideoAsOnline()
            val after = hooked.implementation!!.instructions.toList()
            val call = after[answer + 1]
            assertEquals("$version: the hook", Opcode.INVOKE_STATIC, call.opcode)
            val target = call.getReference<MethodReference>()!!
            assertEquals(OFFLINE_SAVE_PLAYER_CACHE, target.definingClass)
            assertEquals("connectedOrOnPhone", target.name)
            assertEquals(listOf("I", "Ljava/lang/Object;"), target.parameterTypes.map { it.toString() })
            assertEquals("Z", target.returnType)
            assertEquals("$version: given the answer", register, (call as FiveRegisterInstruction).registerC)
            // The video is the second of the method's three parameters, which take its last registers.
            assertEquals("$version: and the video", native.implementation!!.registerCount - 2, call.registerD)
            assertEquals("$version: its answer replaces TikTok's", Opcode.MOVE_RESULT, after[answer + 2].opcode)
            assertEquals(register, (after[answer + 2] as OneRegisterInstruction).registerA)
            assertEquals(
                "$version: TikTok's own code is kept",
                kinds(before),
                kinds(after.take(answer + 1) + after.drop(answer + 3)),
            )
        }
    }

    private fun isNetworkHelper(classDef: ClassDef, method: Method) =
        classDef.type == "Lcom/ss/android/common/util/NetworkUtils;" && "isNetworkAvailable" in method.name

    /** Static, a yes or no, given the context, the video and a source, naming the share-to-app download. */
    private fun isCheckShape(method: Method): Boolean {
        if (!AccessFlags.STATIC.isSet(method.accessFlags) || method.returnType != "Z") return false
        if (method.parameterTypes.map { it.toString() } != listOf(RUN_CONTEXT, CHECK_VIDEO, "Ljava/lang/String;")) return false
        return method.implementation?.instructions?.any {
            (it.opcode == Opcode.CONST_STRING || it.opcode == Opcode.CONST_STRING_JUMBO) &&
                it.getReference<StringReference>()?.string == "download_to_share"
        } == true
    }

    private fun isRunShape(method: Method): Boolean {
        if (!AccessFlags.STATIC.isSet(method.accessFlags) || method.returnType != "V") return false
        val types = method.parameterTypes.map { it.toString() }
        if (types.size != 3 || types[0] != RUN_CONTEXT || types[1] != RUN_PACKAGE) return false
        return method.implementation?.instructions?.any {
            it.opcode == Opcode.SGET_OBJECT && it.getReference<FieldReference>()?.name == "ACTIVITY_STATUS_ERROR"
        } == true
    }

    private fun offsetsOf(code: List<Instruction>): List<Int> {
        var at = 0
        return code.map { instruction -> at.also { at += instruction.codeUnits } }
    }

    private fun kinds(code: List<Instruction>) = code.filter { it.opcode != Opcode.NOP }.map {
        if (it.opcode == Opcode.GOTO_16 || it.opcode == Opcode.GOTO_32) Opcode.GOTO else it.opcode
    }

    /** Every method of one build the filter takes, walked once and never held (the dex has millions). */
    private fun methodsOf(apk: File, accept: (ClassDef, Method) -> Boolean): List<Pair<ClassDef, Method>> {
        val found = mutableListOf<Pair<ClassDef, Method>>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) {
                for (method in classDef.methods) {
                    if (accept(classDef, method)) found += classDef to method
                }
            }
        }
        return found
    }
}
