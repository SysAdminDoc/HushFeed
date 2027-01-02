package app.morphe.patches.tiktok.interaction.looping

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.gesture.LANDSCAPE_CELL
import app.morphe.patches.tiktok.interaction.sharesheet.bindActionOrientation
import app.morphe.patches.tiktok.interaction.sharesheet.notifyPanelBound
import app.morphe.patches.tiktok.interaction.sharesheet.resolveSharePanel
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LandscapeControlsAnchorsTest {
    @Test
    fun `only button eligibility changes and both menu layouts and successful saves reach the extension`() {
        Fixtures.forEachDeclared { apk ->
            val container = Fixtures.dexContainer(apk)
            val all = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
            val panel = resolveSharePanel(all)
            val sheet = all.single { it.type == "Lcom/ss/android/ugc/aweme/share/core/ui/SkeletonSharePanelFragment;" }
            val create = sheet.methods.single { it.name == "onCreateView" }.implementation!!.instructions.toList()
            val tag = create.indexOfFirst {
                it.getReference<StringReference>()?.string == "SKELETON_SHARE_FRAGMENT_ROOT_VIEW"
            }
            assertTrue(tag >= 0 && create[tag + 1].getReference<MethodReference>()?.name == "setTag")
            val entrance = all.single { it.type == FULL_SCREEN_ENTRANCE }
            val calls = entrance.methods.filter { it.returnType == "Z" }.flatMap { method ->
                method.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }
            }
            val test = calls.single {
                it.returnType == "Z" && it.parameterTypes.map(CharSequence::toString) == listOf(FULL_SCREEN_VIDEO)
            }
            val hooks = landscapeHooks(test, panel) { name -> all.single { it.type == name } }
            val names = mutableListOf<String>()
            for (hook in hooks) {
                val patched = MutableMethod(hook.method)
                if (hook.method == panel) {
                    patched.notifyPanelBound()
                    patched.bindActionOrientation()
                }
                val registers = patched.implementation!!.registerCount
                hook.install(patched)
                assertEquals(registers, patched.implementation!!.registerCount)
                assertTrue(patched.definingClass != test.definingClass)
                val code = patched.implementation!!.instructions.toList()
                code.forEachIndexed { i, instruction ->
                    val method = instruction.getReference<MethodReference>()
                    if (method?.definingClass != LANDSCAPE_CONTROLS) return@forEachIndexed
                    // One per return of the reset, counted in its own branch.
                    if (method.name != "controlsReset" || method.name !in names) names += method.name
                    when (method.name) {
                        "entrance" -> {
                            assertEquals(FULL_SCREEN_ENTRANCE, patched.definingClass)
                            assertEquals("onViewCreated", patched.name)
                            val click = code[i - 1] as FiveRegisterInstruction
                            val hookCall = instruction as FiveRegisterInstruction
                            assertEquals((code[i - 2] as FiveRegisterInstruction).registerD, hookCall.registerC)
                            assertEquals(click.registerD, hookCall.registerD)
                            val listenerType = code[i - 2].getReference<MethodReference>()!!.definingClass
                            val listener = all.single { it.type == listenerType }.methods.single { it.name == "onClick" }
                            val clickCode = listener.implementation!!.instructions.toList()
                            assertTrue(clickCode.any {
                                it.getReference<StringReference>()?.string == "click_landscape_entrance"
                            })
                            val open = entrance.methods.single { it.fullScreenListSet() != null }
                            assertTrue(clickCode.any { it.getReference<MethodReference>() == open })
                        }
                        "controls" -> {
                            assertEquals("onViewCreated", patched.name)
                            val cell = all.single { it.type == patched.definingClass }
                            val observer = cell.methods.single { it.name == "onChanged" }
                                .implementation!!.instructions.toList()
                            val share = observer.indexOfFirst {
                                it.getReference<StringReference>()?.string == "video_share_click"
                            }
                            assertTrue(share >= 0)
                            val getter = observer[share + 4].getReference<MethodReference>()!!
                            val restore = observer[share + 6].getReference<MethodReference>()!!
                            assertEquals(getter.name, code[i - 2].getReference<StringReference>()!!.string)
                            assertEquals(restore.name, code[i - 1].getReference<StringReference>()!!.string)
                            val model = all.single { it.type == getter.returnType }
                            val show = model.methods.single { it.name == restore.name && it.parameterTypes.isEmpty() }
                            assertTrue(show.implementation!!.instructions.any {
                                it.getReference<com.android.tools.smali.dexlib2.iface.reference.FieldReference>()?.name == "NO_CLEAN"
                            })
                        }
                        "offer", "showTitle" -> {
                            assertEquals("Z", method.returnType)
                            assertEquals(Opcode.MOVE_RESULT, code[i - 1].opcode)
                            assertEquals(Opcode.MOVE_RESULT, code[i + 1].opcode)
                            assertEquals((code[i - 1] as OneRegisterInstruction).registerA,
                                (code[i + 1] as OneRegisterInstruction).registerA)
                            if (method.name == "offer") {
                                val gate = code[i - 2] as FiveRegisterInstruction
                                val offer = instruction as FiveRegisterInstruction
                                assertEquals((code[i - 1] as OneRegisterInstruction).registerA, offer.registerC)
                                assertTrue(offer.registerD != offer.registerC)
                                if (gate.registerC == offer.registerC) {
                                    assertEquals(Opcode.MOVE_OBJECT, code[i - 3].opcode)
                                    val copy = code[i - 3] as TwoRegisterInstruction
                                    assertEquals(gate.registerC, copy.registerB)
                                    assertEquals(copy.registerA, offer.registerD)
                                } else assertEquals(gate.registerC, offer.registerD)
                            }
                        }
                        "saved" -> {
                            assertEquals("invoke", patched.name)
                            assertEquals(Opcode.INVOKE_STATIC, code[i + 1].opcode)
                            assertEquals("Z", code[i + 1].getReference<MethodReference>()!!.returnType)
                        }
                        "menu" -> assertEquals("onAttachedToWindow", patched.name)
                        "controlsReset" -> {
                            // #732: without the clean-mode assem (the S22) the cell's own reset
                            // shows the controls on every bind and select, so the hook runs at
                            // every return and gets the cell itself.
                            assertEquals(Opcode.RETURN_VOID, code[i + 1].opcode)
                            assertEquals(code.count { it.opcode == Opcode.RETURN_VOID },
                                code.count { it.getReference<MethodReference>()?.name == "controlsReset" })
                            // Nothing may jump past the call to the return behind it.
                            val returns = code.runningFold(0) { at, next -> at + next.codeUnits }
                                .filterIndexed { n, _ -> n < code.size && code[n].opcode == Opcode.RETURN_VOID }
                            var at = 0
                            for (next in code) {
                                if (next is OffsetInstruction) assertTrue(at + next.codeOffset !in returns)
                                at += next.codeUnits
                            }
                            assertEquals(LANDSCAPE_CELL, patched.definingClass)
                            assertEquals("V", patched.returnType)
                            assertTrue(patched.parameterTypes.isEmpty())
                            assertEquals(Opcode.INVOKE_STATIC_RANGE, instruction.opcode)
                            val range = instruction as RegisterRangeInstruction
                            assertEquals(1, range.registerCount)
                            assertEquals(patched.implementation!!.registerCount - 1, range.startRegister)
                            val cell = all.single { it.type == LANDSCAPE_CELL }
                            val callers = cell.methods.filter { caller ->
                                caller.implementation?.instructions?.any {
                                    val call = it.getReference<MethodReference>()
                                    call?.definingClass == LANDSCAPE_CELL && call.name == patched.name &&
                                        call.parameterTypes.isEmpty()
                                } == true
                            }
                            assertTrue(callers.size >= 2)
                        }
                    }
                }
            }
            assertEquals(listOf("controls", "controlsReset", "entrance", "menu", "menu", "offer", "offer", "saved", "showTitle"),
                names.sorted())
        }
    }
}
