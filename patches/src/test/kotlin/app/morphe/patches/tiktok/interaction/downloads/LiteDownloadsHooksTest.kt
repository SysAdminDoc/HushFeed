/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Downloads in TikTok Lite 47.8.2 (#588). Lite's video and story collection readers are the
 * readers of a video's permissions found, and each hands what it read to the extension right
 * before keeping it, in the register it keeps, with nothing else moved.
 */
class LiteDownloadsHooksTest {
    private val classes: Map<String, ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
            .associateBy { it.type }
    }

    private fun readers(): List<Pair<ClassDef, Method>> = classes.values.flatMap { owner ->
        owner.methods.filter { LiteAclReaderFingerprint.takes(it, owner) }.map { owner to it }
    }

    private fun mutable(owner: ClassDef, method: Method): MutableMethod = MutableClass(owner).methods.single {
        it.name == method.name && it.parameterTypes.map(CharSequence::toString) == method.parameterTypes.map(CharSequence::toString)
    }

    private fun code(method: Method): List<Instruction> = method.implementation!!.instructions.filter { it.opcode != Opcode.NOP }

    private fun Instruction.keepsPermissions() = opcode == Opcode.IPUT_OBJECT && getReference<FieldReference>()?.let {
        it.definingClass == "Lcom/ss/android/ugc/aweme/feed/model/Aweme;" && it.name == "awemeACLShareInfo"
    } == true

    @Test
    fun `the video and story collection readers are the ones found`() {
        assertEquals(
            listOf(
                "Lcom/ss/android/ugc/aweme/gsonopt/OptJsonAdapterFor\$com\$ss\$android\$ugc\$aweme\$feed\$model\$Aweme;",
                "Lcom/ss/android/ugc/aweme/gsonopt/OptJsonAdapterFor\$com\$ss\$android\$ugc\$aweme\$story\$aweme\$StoryCollection;",
            ),
            readers().map { it.first.type }.sorted(),
        )
    }

    @Test
    fun `each reader hands the permissions to the extension right before keeping them`() {
        for ((owner, method) in readers()) {
            val label = owner.type
            val stock = code(method)
            val hooked = mutable(owner, method)
            val stores = planLiteAclStores(hooked)
            assertEquals("$label: one store", 1, stores.size)
            val store = stores.single()
            val kept = (method.implementation!!.instructions.toList()[store] as TwoRegisterInstruction).registerA

            hooked.openLiteDownloadsAt(stores)

            val after = code(hooked)
            assertEquals("$label: one call added", stock.size + 1, after.size)
            val at = after.indexOfFirst { it.opcode == Opcode.INVOKE_STATIC_RANGE && it.getReference<MethodReference>()?.toString() == LITE_DOWNLOADS_OPEN }
            val call = after[at] as RegisterRangeInstruction
            assertEquals("$label: the permissions it read", kept, call.startRegister)
            assertEquals(1, call.registerCount)
            val next = after[at + 1]
            assertEquals("$label: kept right after", true, next.keepsPermissions())
            assertEquals("$label: from the same register", kept, (next as TwoRegisterInstruction).registerA)
            assertEquals("$label: TikTok's own code", stock.map { it.opcode }, after.filterIndexed { index, _ -> index != at }.map { it.opcode })
            val known = BridgeTypeFlow.check(method).map { it.message }.toSet()
            assertEquals("$label: register types", emptyList<String>(), BridgeTypeFlow.check(hooked).map { it.message }.filter { it !in known })
        }
    }
}
