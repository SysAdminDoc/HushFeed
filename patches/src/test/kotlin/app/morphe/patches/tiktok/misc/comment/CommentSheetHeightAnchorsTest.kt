package app.morphe.patches.tiktok.misc.comment

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.interaction.videooverlays.CommentSheetShrinkFingerprint
import app.morphe.takes
import app.morphe.util.RegisterLiveness
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SHEET_EXTENSION = "Lapp/morphe/extension/tiktok/comment/CommentSheetHeight;"
private const val PANEL_PARAMS = "Landroid/widget/FrameLayout\$LayoutParams;"

/**
 * Open the comments at full height (#191), held to every declared build: the sheet's height
 * method is one static method with a free local for the guard and one full height sibling, and
 * the panel sizing reads the same sheet mode into a register it writes again before reading.
 */
class CommentSheetHeightAnchorsTest {
    @Test
    fun `the height method, its full height sibling and the panel's mode read are each one`() {
        Fixtures.forEachDeclared { apk ->
            val methods = methodsOf(apk).toList()

            val heights = methods.filter { (classDef, method) -> CommentSheetHeightFingerprint.takes(method, classDef) }
            assertEquals("${apk.name}: height took ${heights.map { "${it.first.type}->${it.second.name}" }}", 1, heights.size)
            val (heightClass, height) = heights.single()
            assertTrue("${apk.name}: ${height.name} is not static", AccessFlags.STATIC.isSet(height.accessFlags))
            val body = height.implementation!!
            assertTrue("${apk.name}: ${height.name} has no local for the guard", body.registerCount - 1 >= 1)

            val sibling = fullHeightSibling(heightClass, height)
            assertTrue("${apk.name}: the sibling is the height method", sibling.name != height.name)
            assertEquals("I", sibling.returnType)

            val mode = sheetModeCall(height)
            assertTrue("${apk.name}: the mode call takes arguments", mode.parameterTypes.isEmpty())

            val panels = methods.filter { (classDef, method) -> CommentPanelSizeFingerprint.takes(method, classDef) }
            assertTrue("${apk.name}: no panel", panels.isNotEmpty())
            val panelClass = panels.map { it.first }.distinct().single()
            assertEquals("${apk.name}: the patch reads other panels", panels.map { it.second }, commentPanels(panelClass.methods))
            checkHeightOverride(height, sibling, panels.map { MutableMethod(it.second) })
            // Up to 48.1.3 there is one; 48.2.1 sizes in nw0(IZ)V and nZ(Configuration)V, both reading the mode.
            val reading = panels.mapNotNull { (_, panel) -> panelModeRead(panel, mode)?.let { panel to it } }
            assertTrue("${apk.name}: no panel reads the sheet mode", reading.isNotEmpty())
            for ((panel, modeRead) in reading) {
                val instructions = panel.implementation!!.instructions.toList()
                val result = instructions[modeRead]
                assertEquals("${apk.name}: the mode's answer is not moved", Opcode.MOVE_RESULT, result.opcode)
                val register = (result as OneRegisterInstruction).registerA
                // Only constants for other registers may sit between the move and the test (48.0.2
                // sets two there, 48.3.2 the 1 it compares with), so the lifted mode is what the test reads.
                val testIndex = (modeRead + 1 until instructions.size).first { instructions[it].opcode != Opcode.CONST_4 }
                val constants = instructions.subList(modeRead + 1, testIndex)
                assertTrue(
                    "${apk.name}: a constant between the mode and its test writes the mode's register",
                    constants.all { (it as OneRegisterInstruction).registerA != register },
                )
                val test = instructions[testIndex]
                assertEquals("${apk.name}: the test reads another register", register, (test as OneRegisterInstruction).registerA)
                // Up to 48.1.3 a mode above 0 opens the tall sheet; 48.2.1 asks for exactly 1, the
                // value heightMode(I)I answers with when the switch is on.
                if (test.opcode != Opcode.IF_LEZ) {
                    assertEquals("${apk.name}: the mode is not tested next", Opcode.IF_NE, test.opcode)
                    val one = constants.lastOrNull { (it as OneRegisterInstruction).registerA == (test as TwoRegisterInstruction).registerB }
                    assertEquals("${apk.name}: the mode is compared with something else than 1", 1, (one as NarrowLiteralInstruction?)?.narrowLiteral)
            }

            }

            // A panel asks the height method by name (up to 48.1.3), or on 48.2.1 its own
            // (Configuration)I sizing, which measures the screen less the status bar.
            assertTrue(
                "${apk.name}: the panel never asks for a height",
                reading.any { (panel, _) ->
                    panel.implementation!!.instructions.any { instruction ->
                        ((instruction as? ReferenceInstruction)?.reference as? MethodReference)?.let {
                            (instruction.opcode == Opcode.INVOKE_STATIC && it.definingClass == height.definingClass && it.name == height.name) ||
                                (it.definingClass == panelClass.type && it.returnType == "I" &&
                                    it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/content/res/Configuration;"))
                        } == true
                    }
                },
            )

            // #261: the second sizing pass is one method that writes one FrameLayout height, on
            // the params of a view it read them from, both in registers an invoke can name.
            val resizes = methods.filter { (classDef, method) -> CommentPanelResizeFingerprint.takes(method, classDef) }
            assertEquals("${apk.name}: resize took ${resizes.map { it.second.name }}", 1, resizes.size)
            val resize = resizes.single().second.implementation!!.instructions.toList()
            val heightWrites = resize.withIndex().filter { (_, instruction) ->
                instruction.opcode == Opcode.IPUT &&
                    ((instruction as ReferenceInstruction).reference as? FieldReference)?.let {
                        it.definingClass == "Landroid/widget/FrameLayout\$LayoutParams;" && it.name == "height"
                    } == true
            }
            assertEquals("${apk.name}: the resize writes ${heightWrites.size} panel heights", 1, heightWrites.size)
            val (heightIndex, heightWrite) = heightWrites.single()
            val paramsIndex = resize.subList(0, heightIndex).indexOfLast { instruction ->
                instruction.opcode == Opcode.INVOKE_VIRTUAL &&
                    ((instruction as ReferenceInstruction).reference as? MethodReference)?.name == "getLayoutParams"
            }
            assertTrue("${apk.name}: the resize reads no layout params", paramsIndex >= 0)
            val paramsRead = resize[paramsIndex + 1]
            assertEquals(Opcode.MOVE_RESULT_OBJECT, paramsRead.opcode)
            assertEquals(
                "${apk.name}: the height goes on other params than the panel's",
                (paramsRead as OneRegisterInstruction).registerA,
                (heightWrite as TwoRegisterInstruction).registerB,
            )
            assertTrue("${apk.name}: the height register is out of reach", heightWrite.registerA <= 15)
            assertTrue(
                "${apk.name}: the panel register is out of reach",
                (resize[paramsIndex] as FiveRegisterInstruction).registerC <= 15,
            )

            // #261: the input check is one method, and every height it writes goes on the
            // params of the fragment's panel, read just before, in registers an invoke can name.
            val checks = methods.filter { (classDef, method) -> CommentInputCheckFingerprint.takes(method, classDef) }
            assertEquals("${apk.name}: input check took ${checks.map { "${it.first.type}->${it.second.name}" }}", 1, checks.size)
            val check = checks.single().second
            val checkInstructions = check.implementation!!.instructions.toList()
            val writes = panelHeightWrites(check, "Landroid/view/ViewGroup\$LayoutParams;")
            assertEquals("${apk.name}: the input check writes ${writes.size} panel heights", 2, writes.size)
            for ((index, heightRegister, panelRegister) in writes) {
                assertTrue("${apk.name}: the height register is out of reach", heightRegister <= 15)
                assertTrue("${apk.name}: the panel register is out of reach", panelRegister <= 15)
                val panelRead = checkInstructions.subList(0, index).last { instruction ->
                    instruction.opcode == Opcode.IGET_OBJECT && (instruction as TwoRegisterInstruction).registerA == panelRegister
                }
                val field = (panelRead as ReferenceInstruction).reference as FieldReference
                assertEquals(
                    "${apk.name}: the input check sizes another view",
                    "Lcom/ss/android/ugc/aweme/commentv2/commentpage/commonvideo/DefaultCommentPageContainerFragment;",
                    field.definingClass,
                )
                assertEquals("Landroid/view/View;", field.type)
            }
        }
    }

    private fun checkHeightOverride(height: Method, sibling: Method, panels: List<MutableMethod>) {
        val calculator = MutableMethod(height)
        sizeSheetHeight(calculator, sibling, panels)
        val calculation = calculator.implementation!!.instructions.toList()
        if (height.parameterTypes.size == 1) {
            assertEquals("openAtFullHeight", calculation.first().getReference<MethodReference>()?.name)
            assertEquals(sibling, calculation[3].getReference<MethodReference>())
            return
        }

        // 48.3.2 also uses this calculation to size the comment parser's batch. Only the
        // view should see our answer, after TikTok has read or populated the shared cache.
        assertTrue(calculation.none { it.getReference<MethodReference>()?.definingClass == SHEET_EXTENSION })
        val panel = panels.single { method ->
            method.implementation!!.instructions.any { it.getReference<MethodReference>() == height }
        }
        val code = panel.implementation!!.instructions.toList()
        val overrideAt = code.indices.single { code[it].getReference<MethodReference>()?.definingClass == SHEET_EXTENSION }
        val cache = code.indexOfLast { it.opcode == Opcode.SPUT && it.getReference<FieldReference>()?.definingClass == height.definingClass }
        assertTrue("the calculated height must reach the cache first", cache in 0 until overrideAt)
        val call = code[overrideAt]
        assertEquals("panelHeight", call.getReference<MethodReference>()?.name)
        val writes = panelHeightWrites(panel, PANEL_PARAMS)
        assertEquals(2, writes.size)
        for ((index, pixels, view) in writes) {
            assertEquals(listOf(view, pixels), registersNamed(call))
            assertEquals(Opcode.MOVE_RESULT, code[overrideAt + 1].opcode)
            assertEquals(listOf(pixels), registersNamed(code[overrideAt + 1]))
            assertTrue(code.subList(overrideAt + 2, index).none {
                it.opcode.setsRegister() && registersNamed(it).firstOrNull() == pixels
            })
        }
        val compare = code.indexOfFirst {
            it.opcode == Opcode.IGET && it.getReference<FieldReference>()?.let { field ->
                field.definingClass == PANEL_PARAMS && field.name == "height"
            } == true
        }
        assertTrue("the early return must compare the requested height", overrideAt < compare)
    }

    @Test
    fun `the height is guarded, the mode is lifted and the row's flag is set`() {
        val root = File("src/main/kotlin").takeIf { it.isDirectory } ?: File("patches/src/main/kotlin")
        val source = File(root, "app/morphe/patches/tiktok/misc/comment/CommentSheetHeightPatch.kt").readText()
        assertTrue("the height is not guarded", source.contains("height.guardAtEntry("))
        assertTrue("the answer is not the switch's", source.contains("openAtFullHeight()Z"))
        assertTrue("the mode is not lifted", source.contains("heightMode(I)I"))
        assertTrue(
            "the full height is not kept below the status bar (#261)",
            source.contains("belowStatusBar(\${CONTEXT}I)I"),
        )
        assertTrue(
            "the second sizing pass keeps its share (#261)",
            source.contains("panelHeight(Landroid/view/View;I)I"),
        )
        assertTrue(
            "the input check keeps its share (#261)",
            source.contains("inputCheck.keepPanelHeight("),
        )
        assertTrue("the row's flag is not set", source.contains("SettingsStatus;->enableCommentsFullHeight()V"))
    }

    /**
     * The S22 on 48.2.1 (pass g): with the switch on, the sheet's top went up to the status bar
     * while the list still ended about 1470 and the comment box sat at 1496 to 1620 over a blank
     * strip, and a switch set in settings only showed after a restart. Each panel sizing that reads
     * the mode now has its header anchor flag read set while the sheet is sized here, so the list
     * fills the panel by weight, its panel heights after the mode take the room in the same pass,
     * and the sheet's bind of a video runs the (IZ)V sizing again.
     */
    @Test
    fun `the list fills the taller panel in the same pass, and the bind sizes it again`() {
        Fixtures.forEachDeclared { apk ->
            val methods = methodsOf(apk).toList()
            val height = methods.single { (classDef, method) -> CommentSheetHeightFingerprint.takes(method, classDef) }.second
            val mode = sheetModeCall(height)
            val panelClass = methods.first { (classDef, method) -> CommentPanelSizeFingerprint.takes(method, classDef) }.first
            val reading = commentPanels(panelClass.methods).mapNotNull { panel -> panelModeRead(panel, mode)?.let { panel to it } }
            assertEquals("${apk.name}: panels reading the mode ${reading.map { it.first.name }}", 2, reading.size)

            for ((native, modeRead) in reading) {
                val name = "${apk.name}: ${native.name}"
                val flag = panelAnchorFlag(native, modeRead)
                assertNotNull("$name has no header anchor flag", flag)
                val before = native.implementation!!.instructions.toList()
                val writes = panelHeightWrites(native, PANEL_PARAMS).filter { it.first > modeRead }
                assertEquals("$name writes ${writes.size} panel heights after the mode", 2, writes.size)

                val hooked = MutableMethod(native)
                val landings = hooked.implementation!!.instructions.mapNotNull { (it as? BuilderOffsetInstruction)?.target?.location?.index }
                hooked.sizePanelHere(modeRead)
                val after = hooked.implementation!!.instructions.toList()

                assertEquals("$name: the mode lift", "heightMode", after[modeRead + 1].getReference<MethodReference>()?.name)
                assertEquals(Opcode.MOVE_RESULT, after[modeRead + 2].opcode)
                val lift = after[modeRead + 3]
                assertEquals("$name: the flag lift", Opcode.INVOKE_STATIC_RANGE, lift.opcode)
                assertEquals(SHEET_EXTENSION, lift.getReference<MethodReference>()?.definingClass)
                assertEquals("fillsPanel", lift.getReference<MethodReference>()?.name)
                assertEquals(listOf("I"), lift.getReference<MethodReference>()!!.parameterTypes.map { it.toString() })
                assertEquals(flag, (lift as RegisterRangeInstruction).startRegister)
                assertEquals(Opcode.MOVE_RESULT, after[modeRead + 4].opcode)
                assertEquals(flag, (after[modeRead + 4] as OneRegisterInstruction).registerA)

                // Every panel height written after the mode is the extension's answer for that panel.
                val hookedWrites = after.withIndex().filter { (index, instruction) ->
                    index > modeRead && instruction.opcode == Opcode.IPUT && instruction.getReference<FieldReference>()?.let { field ->
                        field.definingClass == PANEL_PARAMS && field.name == "height"
                    } == true
                }
                assertEquals(2, hookedWrites.size)
                for ((index, write) in hookedWrites) {
                    val call = after[index - 2]
                    assertEquals("$name: a panel height skips the room", "panelHeight", call.getReference<MethodReference>()?.name)
                    val heightRegister = (write as TwoRegisterInstruction).registerA
                    assertEquals(heightRegister, (call as FiveRegisterInstruction).registerD)
                    assertEquals(heightRegister, (after[index - 1] as OneRegisterInstruction).registerA)
                    assertTrue("$name: the panel isn't the view whose params get the height", writes.any { it.third == call.registerC })
                }

                assertEquals(
                    "$name: everything else is TikTok's, in its own order",
                    before.filter { it.opcode != Opcode.NOP }.map { it.opcode.kind() },
                    after.filterIndexed { index, _ -> index !in modeRead + 1..modeRead + 4 && hookedWrites.none { index == it.index - 1 || index == it.index - 2 } }
                        .filter { it.opcode != Opcode.NOP }.map { it.opcode.kind() },
                )
                val inserted = listOf(modeRead + 1, modeRead + 1) + writes.flatMap { listOf(it.first, it.first) } +
                    listOf(modeRead + 1, modeRead + 1)
                assertEquals(
                    "$name: every jump still lands on the instruction it did",
                    landings.map { landing -> landing + inserted.count { it <= landing } },
                    hooked.implementation!!.instructions.mapNotNull { (it as? BuilderOffsetInstruction)?.target?.location?.index },
                )
            }

            // The bind: super first, then TikTok's own code, which writes v0 and v1 before reading them.
            val sizing = reading.map { it.first }.single { it.parameterTypes.map(CharSequence::toString) == listOf("I", "Z") }
            val bind = panelBind(panelClass.methods, sizing)
            assertNotNull("${apk.name}: no sheet bind runs ${sizing.name}", bind)
            val stock = bind!!.implementation!!.instructions.toList()
            for (local in 0..1) {
                val firstUse = (1 until stock.size).first { local in registersNamed(stock[it]) }
                val use = stock[firstUse]
                assertTrue(
                    "${apk.name}: ${bind.name} reads v$local at $firstUse before writing it",
                    use.opcode.setsRegister() && (use as OneRegisterInstruction).registerA == local &&
                        local !in registersNamed(use).drop(1),
                )
            }
            val stored = panelSizingFields(sizing)
            assertNotNull("${apk.name}: ${sizing.name} stores no arguments", stored)

            val hookedBind = MutableMethod(bind)
            hookedBind.resizePanelOnBind(sizing)
            val code = hookedBind.implementation!!.instructions.toList()
            assertEquals(Opcode.INVOKE_SUPER, code[0].opcode)
            assertEquals("resizeOnBind", code[1].getReference<MethodReference>()?.name)
            assertEquals(SHEET_EXTENSION, code[1].getReference<MethodReference>()?.definingClass)
            assertEquals(Opcode.MOVE_RESULT, code[2].opcode)
            assertEquals(Opcode.IF_EQZ, code[3].opcode)
            assertEquals("${apk.name}: the skip lands on TikTok's own next instruction", 7, (code[3] as BuilderOffsetInstruction).target.location.index)
            assertEquals(stock[1].opcode, code[7].opcode)
            assertEquals(stored!!.first, code[4].getReference<FieldReference>())
            assertEquals(Opcode.IGET, code[4].opcode)
            assertEquals(stored.second, code[5].getReference<FieldReference>())
            assertEquals(Opcode.IGET_BOOLEAN, code[5].opcode)
            val again = code[6].getReference<MethodReference>()!!
            assertEquals(sizing.name, again.name)
            assertEquals(listOf(hookedBind.implementation!!.registerCount - hookedBind.parameterTypes.size - 1, 0, 1), registersNamed(code[6]))
        }
    }

    /** The registers an instruction names, the one it writes first where it writes one. */
    /**
     * The options TikTok shrinks the video with hold one number, the least room beside the video.
     * The code that places the video names it in its log, and with none given it lets the video
     * grow past the sides of the screen.
     */
    @Test
    fun `a wide video above the comments is held to the width of the screen`() {
        Fixtures.forEachDeclared { apk ->
            val methods = methodsOf(apk).toList()
            val report = methods.single { (classDef, method) ->
                method.parameterTypes.size == 2 && CommentSheetShrinkFingerprint.takes(method, classDef)
            }.second
            val type = shrinkOptionsSite(report).type
            val stockOptions = methods.first { it.first.type == type }.first
            val options = MutableClass(stockOptions)
            val hooked = MutableMethod(report)
            hooked.keepPictureSides(options)

            val before = report.implementation!!.instructions.toList()
            val after = hooked.implementation!!.instructions.toList()
            val call = after.indexOfFirst { it.getReference<MethodReference>()?.definingClass == SHEET_EXTENSION }
            assertEquals("sideSpace", after[call].getReference<MethodReference>()!!.name)
            assertEquals(listOf(Opcode.IGET, Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT, Opcode.IPUT),
                after.subList(call - 1, call + 3).map { it.opcode })
            assertEquals(before.map { it.opcode.kind() }, (after.take(call - 1) + after.drop(call + 3)).map { it.opcode.kind() })
            val made = (after[call - 2] as FiveRegisterInstruction).registerC
            val read = after[call - 1] as TwoRegisterInstruction
            val write = after[call + 2] as TwoRegisterInstruction
            assertEquals(listOf(made, made), listOf(read.registerB, write.registerB))
            assertEquals(read.registerA, write.registerA)
            // Nothing the report still needs is in the register it borrows.
            assertTrue(read.registerA !in RegisterLiveness.of(report).liveInto(call - 1))

            val number = after[call + 2].getReference<FieldReference>()!!
            val field = options.fields.single { it.name == number.name }
            assertTrue("a final field can't be written from here", !AccessFlags.FINAL.isSet(field.accessFlags))
            val placing = methods.filter { (_, method) ->
                method.implementation?.instructions?.any {
                    it.getReference<StringReference>()?.string == ", params.minHorizontalSpaceLeft="
                } == true
            }
            assertTrue("${apk.name}: nothing names the room beside the video", placing.isNotEmpty())
            for ((_, method) in placing) {
                val reads = method.implementation!!.instructions.mapNotNull { it.getReference<FieldReference>() }
                    .filter { it.definingClass == type && it.type == "I" }
                assertTrue("${apk.name}: ${method.definingClass} reads ${reads.map { it.name }}",
                    reads.isNotEmpty() && reads.all { it.name == number.name })
            }
        }
    }

    /** A landscape video goes up in code of its own, with a flag where the portrait one reads a number. */
    @Test
    fun `a landscape video above the comments is held to the size it plays at`() {
        Fixtures.forEachDeclared { apk ->
            val steps = methodsOf(apk).filter { (classDef, method) -> landscapeShrinks.any { it.takes(method, classDef) } }
                .map { it.second }.toList()
            val options = steps.filter { it.parameterTypes.size == 4 }
            assertEquals("${apk.name}: ${steps.map { it.definingClass }}", 2, options.size)
            for (step in steps) {
                val before = step.implementation!!.instructions.toList()
                val (read, flag) = growsPastSite(step)!!
                val field = before[read].getReference<FieldReference>()!!
                val hooked = MutableMethod(step)
                hooked.keepLandscapeSides()
                val after = hooked.implementation!!.instructions.toList()
                assertEquals(field, after[read].getReference<FieldReference>())
                assertEquals("growsPastTheSides", after[read + 1].getReference<MethodReference>()!!.name)
                assertEquals(listOf(flag), registersNamed(after[read + 1]))
                assertEquals(Opcode.MOVE_RESULT, after[read + 2].opcode)
                assertEquals(flag, (after[read + 2] as OneRegisterInstruction).registerA)
                assertEquals(before.map { it.opcode.kind() }, (after.take(read + 1) + after.drop(read + 3)).map { it.opcode.kind() })
                // The flag is asked about, not written: nothing else in the method writes that field.
                assertTrue(before.none { it.opcode == Opcode.IPUT_BOOLEAN && it.getReference<FieldReference>() == field })
            }
        }
    }

    private fun registersNamed(instruction: Instruction): List<Int> = when (instruction) {
        is RegisterRangeInstruction -> (instruction.startRegister until instruction.startRegister + instruction.registerCount).toList()
        is FiveRegisterInstruction -> listOf(
            instruction.registerC, instruction.registerD, instruction.registerE, instruction.registerF, instruction.registerG,
        ).take(instruction.registerCount)
        is ThreeRegisterInstruction -> listOf(instruction.registerA, instruction.registerB, instruction.registerC)
        is TwoRegisterInstruction -> listOf(instruction.registerA, instruction.registerB)
        is OneRegisterInstruction -> listOf(instruction.registerA)
        else -> emptyList()
    }

    /** GOTO_16 and GOTO_32 read as GOTO: an insert can push a plain goto past its reach. */
    private fun Opcode.kind(): Opcode = if (this == Opcode.GOTO_16 || this == Opcode.GOTO_32) Opcode.GOTO else this

    private fun methodsOf(apk: File): Sequence<Pair<ClassDef, Method>> {
        val byType = HashMap<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) byType.putIfAbsent(classDef.type, classDef)
        }
        return byType.values.asSequence().flatMap { classDef -> classDef.methods.asSequence().map { classDef to it } }
    }
}
