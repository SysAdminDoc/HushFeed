package app.morphe.patches.tiktok.interaction.sharesheet

import app.morphe.Fixtures
import app.morphe.takes
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** The inspected panel attach event and both native inflation paths on every declared host. */
class SharePanelFixturesTest {
    @Test
    fun `every declared native panel safely reports its action row in both layouts`() {
        val expected = mapOf(
            "48.3.2" to ("LX/0x0f;" to 0x7f0a0141),
        )
        assertEquals(Fixtures.declaredVersions().toSet(), expected.keys)
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.flatMap { container.getEntry(it)!!.dexFile.classes }
            val bar = classes.single { it.type == "LX/0x0d;" }
            val bind = MutableMethod(bar.methods.single { PostActionRowFingerprint.takes(it, bar) })
            bind.arrangePostActions()
            val rowCalls = bind.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>()?.name }
            assertEquals(listOf("actionBar", "menuActions", "setData"),
                rowCalls.filter { it in listOf("actionBar", "menuActions", "setData") })
            val ownerOfSheet = classes.single { it.type == "LX/0AJ7;" }
            val show = MutableMethod(ownerOfSheet.methods.single { PostSheetFingerprint.takes(it, ownerOfSheet) })
            assertEquals(false, AccessFlags.STATIC.isSet(show.accessFlags))
            show.sizePostSheet()
            assertEquals(1, show.implementation!!.instructions.count {
                it.getReference<MethodReference>()?.name == "initialRatio"
            })
            val sheet = classes.single { it.type == "Lcom/bytedance/tux/sheet/sheet/TuxSheet;" }
            val height = sheet.fields.single { it.name == "LLLL" && it.type == "Ljava/lang/Float;" }
            assertEquals(true, AccessFlags.PUBLIC.isSet(height.accessFlags))
            val create = sheet.methods.single { it.name == "onCreateView" }.implementation!!.instructions.toList()
            val accepts = create.indexOfFirst {
                it.getReference<MethodReference>()?.name == "setFullScreenSheetInitialVisibleRatio"
            }
            assertEquals(height.toString(), create[accepts - 1].getReference<FieldReference>().toString())
            val native = resolveSharePanel(classes)
            val (owner, id) = expected.getValue(version)
            assertEquals(owner, native.definingClass)
            assertEquals("onAttachedToWindow", native.name)
            assertEquals(20, native.implementation!!.registerCount)
            assertEquals(listOf(SharePanelRow(30, 5), SharePanelRow(94, 0)), native.sharePanelRows())
            assertEquals(listOf(id), native.implementation!!.instructions.filterIsInstance<NarrowLiteralInstruction>()
                .map { it.narrowLiteral }.filter { it in SHARE_ACTION_IDS })

            // Another enabled patch can already observe the view at entry.
            val prefixed = MutableMethod(native)
            prefixed.addInstruction(0, "invoke-static/range {p0 .. p0}, Lfixture/Observer;->attached(Landroid/view/View;)V")
            prefixed.notifyPanelBound()
            prefixed.bindActionOrientation()
            val managers = prefixed.implementation!!.instructions.filter {
                it.getReference<MethodReference>()?.name == "actionOrientation"
            }
            assertEquals(listOf(4 to 3, 4 to 2), managers.map {
                val call = it as com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
                call.registerC to call.registerD
            })
            val mutable = MutableMethod(native)
            val before = mutable.implementation!!.instructions.toList()
            val targets = before.filterIsInstance<OffsetInstruction>().map { branch ->
                val source = before.single { it === branch }
                branch to before.single { it.location.codeAddress == source.location.codeAddress + branch.codeOffset }
            }
            mutable.notifyPanelBound()
            val after = mutable.implementation!!.instructions.toList()
            val calls = after.filter { it.getReference<MethodReference>()?.name == "panelBound" }
            assertEquals(listOf(5, 0), calls.map { (it as RegisterRangeInstruction).startRegister })
            assertEquals(before.size + 2, after.size)
            mutable.bindActionOrientation()
            val orientation = mutable.implementation!!.instructions.filter {
                it.getReference<MethodReference>()?.name == "actionOrientation"
            }
            assertEquals(listOf(3, 2), orientation.map {
                (it as com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction).registerD
            })
            assertEquals(20, mutable.implementation!!.registerCount)
            targets.forEach { (branch, target) ->
                val source = after.single { it === branch }
                assertSame(target, after.single { it.location.codeAddress == source.location.codeAddress + branch.codeOffset })
            }
        }
    }
}
