/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import app.morphe.patches.tiktok.interaction.engagement.ProfileGridHolderBindFingerprint
import app.morphe.takes
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The grid picker (#27) hooks the profile grid cell holder's bind, and a Favorites collection
 * folder's, at their tops, reading the holder's itemView. Held to each declared build: the bind the count hook resolves takes the
 * picker's shape checks, its holder reaches RecyclerView.ViewHolder, and that class names the
 * itemView field the injected iget reads. And the checks refuse what would crash: a method
 * without the post first, or a holder that isn't a ViewHolder.
 */
class GridPickHookFixturesTest {
    @Test
    fun `the playlist uses a loaded PowerList and a separate sheet with high holder registers`() {
        Fixtures.forEachDeclared { apk ->
            val cell = "Lcom/ss/android/ugc/aweme/mix/mixdetail/viewholder/MixFeedCell;"
            val dialog = "Lcom/ss/android/ugc/aweme/mix/mixdetail/MixVideosDialog;"
            val base = "Lcom/bytedance/ies/powerlist/PowerCell;"
            val names = setOf(cell, dialog, base, "LX/0kGU;", "LX/0304;",
                "Lcom/bytedance/tux/sheet/BaseSheet;", "Lcom/bytedance/tux/sheet/sheet/TuxSheet;")
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .filter { it.type in names }.associateBy { it.type }
            assertEquals("Landroidx/appcompat/app/AppCompatDialogFragment;",
                classes.getValue("Lcom/bytedance/tux/sheet/BaseSheet;").superclass)
            assertEquals("Lcom/bytedance/tux/sheet/BaseSheet;",
                classes.getValue("Lcom/bytedance/tux/sheet/sheet/TuxSheet;").superclass)
            val sheet = classes.getValue(dialog)
            assertEquals(true, sheet.methods.any { method ->
                val calls = method.implementation?.instructions?.toList().orEmpty()
                calls.any { it.opcode == Opcode.CONST_CLASS && it.getReference<TypeReference>()?.type == cell } &&
                    calls.any { it.getReference<MethodReference>()?.returnType == "LX/0304;" }
            })
            val list = classes.getValue("LX/0304;")
            assertEquals("Landroidx/recyclerview/widget/RecyclerView;", list.superclass)
            val items = list.methods.single { it.name == "getListItems" && it.parameterTypes.isEmpty() }
            assertEquals("Ljava/util/List;", items.returnType)
            assertEquals(listOf(Opcode.IGET_OBJECT, Opcode.IGET_OBJECT, Opcode.RETURN_OBJECT),
                items.implementation!!.instructions.map { it.opcode })
            val row = classes.getValue("LX/0kGU;")
            assertEquals("LL", row.fields.single { it.type == GRID_AWEME }.name)
            val holder = classes.getValue(cell)
            val bind = MutableMethod(holder.methods.single { PlaylistRowFingerprint.takes(it, holder) })
            val before = bind.implementation!!.instructions
            assertEquals(19, bind.implementation!!.registerCount)
            assertEquals(row.type, before.elementAt(1).getReference<TypeReference>()?.type)
            assertEquals(true, before.any {
                it.getReference<FieldReference>()?.let { field ->
                    field.definingClass == row.type && field.name == "LL" && field.type == GRID_AWEME
                } == true
            })
            bind.hookPlaylistPick { classes[it]?.superclass }
            val injected = bind.implementation!!.instructions.take(4)
            assertEquals(listOf(Opcode.MOVE_OBJECT_FROM16, Opcode.IGET_OBJECT, Opcode.MOVE_OBJECT_FROM16,
                Opcode.INVOKE_STATIC), injected.map { it.opcode })
            assertEquals(17, (injected[0] as TwoRegisterInstruction).registerB)
            assertEquals("itemView", injected[1].getReference<FieldReference>()?.name)
            assertEquals(18, (injected[2] as TwoRegisterInstruction).registerB)
            assertEquals("bindPlaylist", injected[3].getReference<MethodReference>()?.name)
        }
    }

    @Test
    fun `the grid holder bind takes the picker hook on every declared build`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .associateBy { it.type }
            val binds = classes.values.flatMap { cls ->
                cls.methods.filter { ProfileGridHolderBindFingerprint.takes(it, cls) }
            }
            assertEquals("$version: grid holder binds", 1, binds.size)
            val bind = binds.single()
            assertNull("$version: ${bind.definingClass}->${bind.name}",
                bind.gridPickProblem { classes[it]?.superclass })

            // TikTok's own code reads the same field off the same holder, so it is there to read.
            val holder = classes.getValue(VIEW_HOLDER)
            assertNotNull("$version: ViewHolder has no itemView field",
                holder.fields.singleOrNull { it.name == "itemView" && it.type == "Landroid/view/View;" })
            val reads = classes.getValue(bind.definingClass).methods.flatMap { method ->
                method.implementation?.instructions?.toList().orEmpty().mapNotNull {
                    ((it as? ReferenceInstruction)?.reference as? FieldReference)
                        ?.takeIf { field -> field.definingClass == VIEW_HOLDER && field.name == "itemView" }
                }
            }
            assertEquals("$version: the holder never reads itemView itself", true, reads.isNotEmpty())
        }
    }

    @Test
    fun `the collection folder holder bind reads a post the adapter set just before calling it`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .associateBy { it.type }
            val binds = classes.values.flatMap { cls ->
                cls.methods.filter { CollectionGridHolderBindFingerprint.takes(it, cls) }
            }
            assertEquals("$version: collection folder holder binds", 1, binds.size)
            val bind = binds.single()
            assertNull("$version: ${bind.definingClass}->${bind.name}",
                bind.gridPickFieldProblem { classes[it]?.superclass })
            val post = bind.boundPostField()!!

            // The hook hands over what the field holds when the bind starts, so somewhere the
            // field is set and the bind called straight after, on the same holder.
            val adapterBind = classes.values.flatMap { it.methods }.single { method ->
                val instructions = method.implementation?.instructions?.toList().orEmpty()
                instructions.zipWithNext().any { (set, call) ->
                    val field = ((set as? ReferenceInstruction)?.reference as? FieldReference)
                    val called = ((call as? ReferenceInstruction)?.reference as? MethodReference)
                    set.opcode == Opcode.IPUT_OBJECT && field != null && field.name == post.name &&
                        field.definingClass == post.definingClass &&
                        called != null && called.definingClass == bind.definingClass && called.name == bind.name &&
                        (set as TwoRegisterInstruction).registerB ==
                        ((call as? FiveRegisterInstruction)?.registerC ?: (call as? RegisterRangeInstruction)?.startRegister)
                }
            }
            // Pick all reads the adapter's getData() and GridPicker.postIn scans each row's Aweme
            // fields. Pin that the collection adapter exposes getData() and its row wrapper holds
            // exactly one Aweme field so field declaration order can never pick the wrong post.
            val adapterChain = generateSequence(classes[adapterBind.definingClass]) { classes[it.superclass] }.toList()
            assertEquals(
                "$version: collection adapter ${adapterBind.definingClass} has no getData()List",
                true,
                adapterChain.any { cls ->
                    cls.methods.any { it.name == "getData" && it.parameterTypes.isEmpty() && it.returnType == "Ljava/util/List;" }
                },
            )
            val rowTypes = adapterBind.implementation!!.instructions.mapNotNull { insn ->
                if (insn.opcode != Opcode.IGET_OBJECT) return@mapNotNull null
                val field = (insn as? ReferenceInstruction)?.reference as? FieldReference ?: return@mapNotNull null
                field.definingClass.takeIf { field.type == GRID_AWEME && it != post.definingClass }
            }.distinct()
            assertEquals("$version: collection row wrappers reading Aweme in ${adapterBind.name}", 1, rowTypes.size)
            val rowChain = generateSequence(classes[rowTypes.single()]) { classes[it.superclass] }.toList()
            val awemeFields = rowChain.flatMap { cls ->
                cls.fields.filter {
                    it.type == GRID_AWEME &&
                        it.accessFlags and com.android.tools.smali.dexlib2.AccessFlags.STATIC.value == 0
                }
            }
            assertEquals("$version: ${rowTypes.single()} Aweme fields", 1, awemeFields.size)

            // A method of the same holder that doesn't open by reading the post is refused.
            val constructor = classes.getValue(bind.definingClass).methods.first { it.name == "<init>" }
            assertEquals("$version", "the grid holder's bind doesn't read the cell's post first",
                constructor.gridPickFieldProblem { classes[it]?.superclass })
        }
    }

    @Test
    fun `the shape checks refuse a method without the post and a holder that isn't one`() {
        Fixtures.forEachDeclared { apk ->
            val version = Fixtures.versionOf(apk)
            val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
            val classes = container.dexEntryNames.asSequence()
                .flatMap { container.getEntry(it)!!.dexFile.classes.asSequence() }
                .associateBy { it.type }
            val bind = classes.values.flatMap { cls ->
                cls.methods.filter { ProfileGridHolderBindFingerprint.takes(it, cls) }
            }.single()
            // A chain that never reaches ViewHolder.
            assertEquals("$version", "the grid holder isn't a RecyclerView.ViewHolder",
                bind.gridPickProblem { type -> if (type == bind.definingClass) "Ljava/lang/Object;" else null })
            // A method of the right class that isn't the bind: no post first.
            val other = classes.getValue(bind.definingClass).methods.first {
                it.implementation != null && it.parameterTypes.firstOrNull()?.toString() != "Lcom/ss/android/ugc/aweme/feed/model/Aweme;" &&
                    it.accessFlags and com.android.tools.smali.dexlib2.AccessFlags.STATIC.value == 0
            }
            assertEquals("$version", "the grid holder's bind doesn't take the cell's post first",
                other.gridPickProblem { classes[it]?.superclass })
        }
    }
}
