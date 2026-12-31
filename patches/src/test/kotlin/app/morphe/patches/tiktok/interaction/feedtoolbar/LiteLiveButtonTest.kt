/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.feedtoolbar

import app.morphe.BridgeTypeFlow
import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hide the LIVE button on TikTok Lite 47.8.2 (#860): the item that describes a top bar icon, and
 * the two places the bar takes a list of them.
 */
class LiteLiveButtonTest {
    private val classes: Map<String, ClassDef> by lazy {
        val container = Fixtures.dexContainer(Fixtures.liteApk())
        container.dexEntryNames.flatMap { name -> checkNotNull(container.getEntry(name)).dexFile.classes }
            .associateBy { it.type }
    }

    private fun strings(owner: ClassDef) = owner.methods.flatMap { it.implementation?.instructions?.toList().orEmpty() }
        .mapNotNull { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string }

    private val icon: ClassDef by lazy {
        val found = classes.values.filter { owner -> owner.methods.any { LiteTopBarIconFingerprint.takes(it, owner) } }
        assertEquals("icon items: ${found.map { it.type }}", 1, found.size)
        found.single()
    }

    @Test
    fun `an icon's item writes its name first, and one is named live`() {
        val text = icon.methods.single { LiteTopBarIconFingerprint.takes(it, icon) }.implementation!!.instructions
            .mapNotNull { ((it as? ReferenceInstruction)?.reference as? StringReference)?.string }
        assertEquals("TopAttachConfig(attachName=", text.first())
        assertTrue("${text[1]} doesn't follow the name", text[1].startsWith(","))
        val makers = classes.values.filter { owner ->
            owner.methods.any { method ->
                method.implementation?.instructions?.any {
                    it.opcode == Opcode.NEW_INSTANCE && (it as ReferenceInstruction).reference.toString() == icon.type
                } == true
            }
        }
        assertTrue("no maker of ${icon.type} knows live: ${makers.map { it.type }}", makers.any { "live" in strings(it) })
    }

    @Test
    fun `both of the bar's icon lists go through the extension before anything reads them`() {
        val found = classes.values.flatMap { owner ->
            owner.methods.filter { takesLiteTopBarIcons(it, owner, icon.type) }.map { owner to it }
        }
        assertEquals("${found.map { "${it.first.type}->${it.second.name}" }}", LITE_ICON_LISTS, found.size)
        assertEquals(1, found.map { it.first.type }.distinct().size)
        found.forEach { (owner, stock) ->
            val method = MutableClass(owner).methods.single {
                it.name == stock.name && it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/util/List;")
            }
            val before = BridgeTypeFlow.check(method).map { it.message }
            val opcodes = method.implementation!!.instructions.map { it.opcode }
            method.filterLiteTopBarIcons()
            val code = method.implementation!!.instructions.toList()
            val list = method.implementation!!.registerCount - 1
            assertEquals("icons", ((code[0] as ReferenceInstruction).reference as MethodReference).name)
            assertEquals(list, (code[0] as RegisterRangeInstruction).startRegister)
            assertEquals(Opcode.MOVE_RESULT_OBJECT, code[1].opcode)
            assertEquals(list, (code[1] as OneRegisterInstruction).registerA)
            assertEquals(opcodes, code.drop(2).map { it.opcode })
            assertEquals(before, BridgeTypeFlow.check(method).map { it.message })
        }
    }
}
