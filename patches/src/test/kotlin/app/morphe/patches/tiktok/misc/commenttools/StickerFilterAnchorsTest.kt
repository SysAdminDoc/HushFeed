/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.comment.STICKER_PANEL_VIEW_MODEL
import app.morphe.takes
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StickerFilterAnchorsTest {
    @Test fun `the last tab pass and both sources of Trending use the right list and request cursor`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val types = mutableMapOf<String, ClassDef>()
            val repositories = mutableListOf<ClassDef>()
            val comment = "Lcom/ss/android/ugc/aweme/comment/model/CommentStickerStruct;"
            val item = "Lcom/ss/android/ugc/aweme/im/common/model/StickerItem;"
            val base = "Lcom/ss/android/ugc/aweme/im/common/model/StickerBase;"
            val wanted = setOf(comment, item, base, STICKER_PANEL_VIEW_MODEL)
            for (entry in container.dexEntryNames) {
                val dex = container.getEntry(entry)!!.dexFile
                val keys = dex.stringReferences.map { it.string }.toSet()
                if (keys.none { it in wanted || it == "key_pop_sticker_tab_fetch_time" }) continue
                for (type in dex.classes) {
                    if (type.type in wanted) types[type.type] = type
                    if ("key_pop_sticker_tab_fetch_time" in keys &&
                        type.methods.any { PopularStickerPageFingerprint.takes(it, type) }
                    ) repositories += type
                }
            }

            fun field(owner: String, name: String) = types.getValue(owner).fields.single { it.name == name }.type
            assertEquals("Ljava/lang/String;", field(comment, "id"))
            assertEquals("Ljava/lang/String;", field(comment, "stickerEnterMethod"))
            assertEquals(base, field(item, "stickerBase"))
            assertEquals("Ljava/lang/Long;", field(base, "id"))
            assertEquals("Ljava/lang/String;", field(base, "thirdPartyStickerId"))
            val vm = types.getValue(STICKER_PANEL_VIEW_MODEL)
            val tabs = MutableMethod(vm.methods.single { StickerTabListFingerprint.takes(it, vm) })
            tabs.resolveStickerTabs()()
            val tabCode = tabs.implementation!!.instructions
            val at = tabCode.indexOfFirst { it.getReference<MethodReference>()?.definingClass == STICKER_FILTER }
            assertTrue(at > 0)
            val source = (tabCode[at - 1] as OneRegisterInstruction).registerA
            assertEquals("panelTabs", tabCode[at].getReference<MethodReference>()?.name)
            assertEquals(source, (tabCode[at] as RegisterRangeInstruction).startRegister)
            assertEquals(Opcode.MOVE_RESULT_OBJECT, tabCode[at + 1].opcode)
            assertEquals(source, (tabCode[at + 1] as OneRegisterInstruction).registerA)
            assertEquals("iterator", tabCode[at + 2].getReference<MethodReference>()?.name)
            assertEquals(source, (tabCode[at + 2] as FiveRegisterInstruction).registerC)

            val store = repositories.single()
            val fetch = MutableMethod(store.methods.single { PopularStickerPageFingerprint.takes(it, store) })
            val siblings = store.methods.map { MutableMethod(it) }
            fetch.resolveTrendingStickers(siblings)()
            val calls = (siblings + fetch).mapNotNull { method ->
                val code = method.implementation?.instructions ?: return@mapNotNull null
                val hook = code.indexOfFirst { it.getReference<MethodReference>()?.definingClass == STICKER_FILTER }
                if (hook == -1) return@mapNotNull null
                assertEquals("trendingPage", code[hook].getReference<MethodReference>()?.name)
                val args = code[hook] as FiveRegisterInstruction
                if (method === fetch) {
                    val response = code[hook - 1] as FiveRegisterInstruction
                    assertEquals(response.registerD, args.registerC)
                    assertEquals(Opcode.IF_NEZ, code[hook + 3].opcode)
                    assertEquals((code[hook + 3] as OneRegisterInstruction).registerA, args.registerD)
                } else {
                    assertEquals("stickers", code[hook - 1].getReference<FieldReference>()?.name)
                    assertEquals((code[hook - 1] as OneRegisterInstruction).registerA, args.registerC)
                    assertEquals("requestCursor", code[hook - 5].getReference<FieldReference>()?.name)
                    assertEquals((code[hook - 5] as OneRegisterInstruction).registerA, args.registerD)
                }
                method
            }
            assertEquals(2, calls.size)
            assertTrue(calls.any { it === fetch })
        }
    }
}
