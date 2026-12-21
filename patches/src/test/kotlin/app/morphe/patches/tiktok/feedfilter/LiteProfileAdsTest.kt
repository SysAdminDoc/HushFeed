/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.feedfilter

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Test

/** #668: Lite 47.8.2 inserts ads into a profile pager after the opened list has been delivered. */
class LiteProfileAdsTest {
    private val response = "Lcom/ss/android/ugc/aweme/ad/profile/CommerceProfileAdResponse;"
    private val extension = "Lapp/morphe/extension/tiktok/feedfilter/FeedItemsFilter;"

    private fun matches(fingerprint: Fingerprint, marker: String): List<MutableMethod> {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        return container.dexEntryNames.flatMap { name ->
            val dex = checkNotNull(container.getEntry(name)).dexFile
            if (dex.stringReferences.none { it.string == marker }) return@flatMap emptyList()
            dex.classes.flatMap { owner ->
                owner.methods.filter { fingerprint.takes(it, owner) }.map { method ->
                    MutableClass(owner).methods.single {
                        it.name == method.name && it.parameterTypes.map(CharSequence::toString) ==
                            method.parameterTypes.map(CharSequence::toString)
                    }
                }
            }
        }
    }

    @Test
    fun bothProfileAdDecisionsPassThroughTheAdSwitch() {
        val method = matches(ProfileAdEligibilityFingerprint, "profile_ad_experiment").single()
        val before = BridgeTypeFlow.check(method).map { it.message }
        method.filterProfileAdDecision()
        val code = method.implementation!!.instructions.toList()
        val returns = code.indices.filter { code[it].opcode == Opcode.RETURN }
        assertEquals(2, returns.size)
        for (index in returns) {
            val register = (code[index] as OneRegisterInstruction).registerA
            val call = code[index - 2]
            assertEquals(Opcode.INVOKE_STATIC_RANGE, call.opcode)
            val target = (call as ReferenceInstruction).reference as MethodReference
            assertEquals(extension, target.definingClass)
            assertEquals("allowProfileAdRequest", target.name)
            assertEquals(register, (call as RegisterRangeInstruction).startRegister)
            assertEquals(Opcode.MOVE_RESULT, code[index - 1].opcode)
            assertEquals(register, (code[index - 1] as OneRegisterInstruction).registerA)
        }
        assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
    }

    @Test
    fun onlyTheSeparateAdResponseIsFilteredAtRequestAndInsertion() {
        val readers = matches(liteProfileAdReader, response)
        assertEquals(listOf("call", "run"), readers.map { it.name }.sorted())
        for (method in readers) {
            val before = BridgeTypeFlow.check(method).map { it.message }
            method.filterProfileAdReads(response)
            val code = method.implementation!!.instructions.toList()
            val index = code.indices.single {
                val field = (code[it] as? ReferenceInstruction)?.reference as? FieldReference
                code[it].opcode == Opcode.IGET_OBJECT && field?.definingClass == response && field.name == "awemeList"
            }
            val register = (code[index] as OneRegisterInstruction).registerA
            val call = code[index + 1]
            assertEquals(Opcode.INVOKE_STATIC_RANGE, call.opcode)
            val target = (call as ReferenceInstruction).reference as MethodReference
            assertEquals(extension, target.definingClass)
            assertEquals("filterProfileAdResponse", target.name)
            assertEquals(register, (call as RegisterRangeInstruction).startRegister)
            assertEquals(Opcode.MOVE_RESULT_OBJECT, code[index + 2].opcode)
            assertEquals(register, (code[index + 2] as OneRegisterInstruction).registerA)
            assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
        }
    }
}
