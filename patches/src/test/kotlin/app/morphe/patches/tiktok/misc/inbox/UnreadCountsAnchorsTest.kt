/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.Fixtures
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.takes
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import app.morphe.util.namedRegisters
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.Field
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.value.ArrayEncodedValue
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UnreadCountsAnchorsTest {
    private fun Field.signature() = annotations.singleOrNull { it.type == "Ldalvik/annotation/Signature;" }
        ?.elements?.single()?.let { (it.value as ArrayEncodedValue).value }
        ?.joinToString("") { (it as StringEncodedValue).value }.orEmpty()

    @Test
    fun `only the conversation branch changes and both menu lists keep their own registers`() {
        fun method(type: String, body: String) = MutableMethod(
            ImmutableMethod("Lapp/Owner;", "bind", emptyList(), type, AccessFlags.STATIC.value,
                null, null, ImmutableMethodImplementation(11, emptyList(), null, null)),
        ).apply { addInstructions(0, body.trimIndent()) }
        val source = """
            if-eqz v3, :notification
            check-cast v3, Lcom/bytedance/im/core/conversation/core/model/Conversation;
            invoke-virtual {v3}, Lcom/bytedance/im/core/conversation/core/model/Conversation;->isMute()Z
            move-result v2
            goto :chat
            :notification
            invoke-virtual {v0, v6}, Lapp/Counts;->read(Ljava/lang/Object;)Lapp/Info;
            move-result-object v1
            return-object v1
            :chat
            invoke-virtual {v0, v6}, Lapp/Counts;->read(Ljava/lang/Object;)Lapp/Info;
            move-result-object v0
            return-object v0
            const/4 v1, 0x0
            return-object v1
        """
        val row = method("Lapp/Info;", source)
        val menu = method("Lcom/bytedance/tux/sheet/actionsheet/TuxActionSheet;", """
            if-eqz v10, :sheet
            goto :pop
            :pop
            invoke-static {v2}, Ljava/util/Collections;->singletonList(Ljava/lang/Object;)Ljava/util/List;
            move-result-object v0
            invoke-interface {v5, v7, v0, v10}, Lcom/ss/android/ugc/aweme/notice/api/helper/IInboxLongPressMenuPopoverHelper;->show(Landroid/app/Activity;Ljava/util/List;Landroid/view/View;)V
            return-object v4
            :sheet
            invoke-virtual {v6, v5}, Lapp/Sheet;->set(Ljava/util/List;)V
            invoke-virtual {v6}, Lapp/Sheet;->build()Lcom/bytedance/tux/sheet/actionsheet/TuxActionSheet;
            move-result-object v2
            return-object v2
        """)
        val reused = method("Lapp/Info;", source.replace("move-result-object v0", "move-result-object v3")
            .replace("return-object v0", "return-object v3"))
        assertThrows(PatchException::class.java) { prepareUnreadCounts(reused, menu) }
        prepareUnreadCounts(row, menu)()
        val calls = menu.implementation!!.instructions.filter {
            it.getReference<MethodReference>()?.definingClass == UNREAD_COUNTS
        }
        assertEquals(listOf(listOf(2, 8, 7), listOf(5, 8, 7)), calls.map { it.namedRegisters() })
        val result = row.implementation!!.instructions
        assertEquals(listOf(0, 3), result.single {
            it.getReference<MethodReference>()?.definingClass == UNREAD_COUNTS
        }.namedRegisters())
        val returns = result.indices.filter { result[it].opcode == Opcode.RETURN_OBJECT }
        assertEquals(Opcode.MOVE_RESULT_OBJECT, result[returns.first() - 1].opcode)
        assertEquals(Opcode.CHECK_CAST, result[returns[1] - 1].opcode)
        assertEquals(Opcode.CONST_4, result[result.size - 2].opcode)
    }

    @Test
    fun `one conversation return and both branches of the chat hold menu are hooked`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val info = mutableListOf<String>()
            val menus = mutableListOf<Method>()
            for (entry in container.dexEntryNames) {
                for (owner in container.getEntry(entry)!!.dexFile.classes) {
                    for (method in owner.methods) {
                        if (UnreadInfoFingerprint.takes(method, owner)) info += owner.type
                        if (UnreadMenuFingerprint.takes(method, owner)) menus += method
                    }
                }
            }
            val type = info.single()
            val rows = mutableListOf<Method>()
            val fingerprint = UnreadRowFingerprint(type)
            for (entry in container.dexEntryNames) {
                for (owner in container.getEntry(entry)!!.dexFile.classes) {
                    for (method in owner.methods) {
                        if (method.returnType == type && fingerprint.takes(method, owner)) rows += method
                    }
                }
            }
            val row = MutableMethod(rows.single())
            val menu = MutableMethod(menus.single())
            // The popover casts a row's answer to Boolean (#705), so its row class says Function0<Boolean>.
            val popoverRows = container.dexEntryNames.flatMap { entry ->
                container.getEntry(entry)!!.dexFile.classes.filter { owner ->
                    owner.methods.any { it.name == "<init>" && it.parameterTypes.size == 11 &&
                        it.parameterTypes.first().toString() == "Ljava/lang/CharSequence;" &&
                        it.parameterTypes[1].toString() == "Lkotlin/jvm/functions/Function0;" }
                }
            }
            assertEquals(setOf("Lkotlin/jvm/functions/Function0<Ljava/lang/Boolean;>;"),
                popoverRows.single().instanceFields.filter { it.type == "Lkotlin/jvm/functions/Function0;" }
                    .map { it.signature() }.toSet())
            prepareUnreadCounts(row, menu)()
            val result = row.implementation!!.instructions
            val at = result.indexOfFirst { it.getReference<MethodReference>()?.name == "rowUnread" }
            assertEquals(Opcode.MOVE_RESULT_OBJECT, result[at + 1].opcode)
            assertEquals(Opcode.CHECK_CAST, result[at + 2].opcode)
            assertEquals(Opcode.RETURN_OBJECT, result[at + 3].opcode)
            assertEquals(listOf("addPopoverRow", "addActionRow"), menu.implementation!!.instructions
                .mapNotNull { it.getReference<MethodReference>() }
                .filter { it.definingClass == UNREAD_COUNTS }.map { it.name })
        }
    }
}
