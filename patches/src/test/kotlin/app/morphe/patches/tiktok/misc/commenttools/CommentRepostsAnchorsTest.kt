/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.Fixtures
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.feedfilter.branchTarget
import app.morphe.patches.tiktok.misc.absettings.APP_AB_INT
import app.morphe.patches.tiktok.misc.absettings.MethodShape
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val REPOST_ROW = "Lcom/ss/android/ugc/aweme/comment/share/channel/CommentRepostChannel;"
private const val LONG_PRESS_REPO = "Lcom/ss/android/ugc/aweme/comment/longpresspanel/repo/CommentLongPressRepository;"
private const val REPOST_COMMENT = "Lcom/ss/android/ugc/aweme/comment/model/Comment;"
private const val REPOST_VIDEO = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"

/**
 * What Repost from a comment's menu (#694) relies on, held to every declared build. The long-press
 * menu's repository builds its Repost row after one check of the comment and its video (48.4.2
 * `LX/11ft;->LIZ`), and that check starts with one yes/no (`LX/0BmI;->LIZIZ`) that is either of
 * two experiment answers: `tt_comment_repost` at 1, or `tt_comment_repost_interaction` at 1. Both
 * keys are read through the App AB int getter into a lazy holder (AppAbTwinFixturesTest holds the
 * getter to a hooked class), so answering 1 there for both is what offers the row.
 */
class CommentRepostsAnchorsTest {
    @Test
    fun `the comment menu's Repost row waits on either repost key being 1`() = Fixtures.forEachDeclared { apk ->
        val version = Fixtures.versionOf(apk)
        val classes = classes(apk)
        val repost = holderOf(classes, "tt_comment_repost", version)
        val interaction = holderOf(classes, "tt_comment_repost_interaction", version)

        val builders = classes.getValue(LONG_PRESS_REPO).methods.filter { method ->
            method.code().any { it.newsRepostRow() }
        }
        assertEquals("$version: repository methods that build the Repost row", 1, builders.size)
        val code = builders.single().code()
        val rowAt = code.indexOfFirst { it.newsRepostRow() }
        val checks = code.take(rowAt).mapNotNull { it.getReference<MethodReference>() }.filter {
            it.returnType == "Z" && it.parameterTypes.map(CharSequence::toString) == listOf(REPOST_COMMENT, REPOST_VIDEO, "Z")
        }.distinctBy { "${it.definingClass}->${it.name}" }
        assertEquals("$version: checks of the comment and video before the Repost row", 1, checks.size)
        val check = resolve(classes, checks.single(), version)

        val asked = check.code().mapNotNull { it.getReference<MethodReference>() }
            .filter { it.returnType == "Z" && it.parameterTypes.isEmpty() }
        assertTrue("$version: the check asks no yes/no first", asked.isNotEmpty())
        val either = resolve(classes, asked.first(), version)
        val answers = either.code().mapNotNull { it.getReference<MethodReference>() }
            .filter { it.returnType == "Z" && it.parameterTypes.isEmpty() }
        for (holder in listOf(repost, interaction)) {
            val gates = answers.filter { it.definingClass == holder.definingClass }
            assertEquals("$version: the check's first yes/no asks the gate holding ${holder.definingClass}", 1, gates.size)
            val gate = resolve(classes, gates.single(), version).code()
            assertTrue(
                "$version: ${holder.definingClass}'s gate no longer answers yes at 1",
                comparisons(gate, holder).any { (_, literal) -> literal == 1 },
            )
        }
    }

    /** The menu lists its rows from one slot, which stays empty while comments have a share arrow (#866). */
    @Test
    fun `the Repost row the comment menu drops for the share arrow is handed back to its slot`() = Fixtures.forEachDeclared { apk ->
        val version = Fixtures.versionOf(apk)
        val classes = classes(apk)
        val menus = classes.getValue(LONG_PRESS_REPO).methods.filter { it.heldRepostSite { type -> classes[type] } != null }
        assertEquals("$version: menus that drop their Repost row", 1, menus.size)
        val site = menus.single().heldRepostSite { classes[it] }!!
        val patched = MutableMethod(menus.single())
        val before = patched.implementation!!.instructions.toList()
        val joins = before.indices.filter { before[it] is OffsetInstruction && before.branchTarget(it) == site.after }
        assertTrue("$version: the kept row joins right after the drop", joins.isNotEmpty())
        patched.resolveHeldRepostRow { classes[it] }()
        val after = patched.implementation!!.instructions.toList()
        assertEquals(before.size + 3, after.size)
        assertEquals(before, after.take(site.after) + after.drop(site.after + 3))
        assertEquals("heldRow", after[site.after].getReference<MethodReference>()!!.name)
        assertEquals(site.type, after[site.after + 2].getReference<TypeReference>()!!.type)
        for (join in joins) {
            val moved = if (join < site.after) join else join + 3
            assertEquals("$version: a menu that keeps its rows never asks", site.after + 3, after.branchTarget(moved))
        }
    }

    private fun Instruction.newsRepostRow() =
        opcode == Opcode.NEW_INSTANCE && getReference<TypeReference>()?.type == REPOST_ROW

    private fun resolve(classes: Map<String, ClassDef>, reference: MethodReference, version: String): Method {
        val owner = classes[reference.definingClass]
            ?: throw AssertionError("$version: ${reference.definingClass} is not in the build")
        return owner.methods.single {
            it.name == reference.name && it.returnType == reference.returnType &&
                it.parameterTypes.map(CharSequence::toString) == reference.parameterTypes.map(CharSequence::toString)
        }
    }

    /** The static lazy field a key's reader goes into: `<clinit>` news the reader and stores it. */
    private fun holderOf(classes: Map<String, ClassDef>, key: String, version: String): FieldReference {
        val readers = classes.values.filter { classDef ->
            classDef.methods.any { method ->
                method.name == "invoke" && method.code().let { code ->
                    code.any { it.getReference<StringReference>()?.string == key } &&
                        code.any { instruction ->
                            instruction.getReference<MethodReference>()?.let {
                                MethodShape(it.returnType, it.parameterTypes.map(CharSequence::toString)) == APP_AB_INT
                            } == true
                        }
                }
            }
        }
        assertEquals("$version: lazy readers of $key through the App AB int getter", 1, readers.size)
        val reader = readers.single().type
        val stores = classes.values.flatMap { classDef ->
            val code = classDef.methods.singleOrNull { it.name == "<clinit>" }?.code() ?: return@flatMap emptyList()
            code.withIndex()
                .filter { (_, instruction) -> instruction.opcode == Opcode.NEW_INSTANCE && instruction.getReference<TypeReference>()?.type == reader }
                .mapNotNull { (index, _) ->
                    code.drop(index).take(8).firstOrNull { it.opcode == Opcode.SPUT_OBJECT }?.getReference<FieldReference>()
                }
        }
        assertEquals("$version: the lazy holder of $key", 1, stores.size)
        return stores.single()
    }

    /** Each value read of [holder] with the branch after it and the literal that branch compares with. */
    private fun comparisons(code: List<Instruction>, holder: FieldReference): List<Pair<Int, Int?>> =
        code.withIndex().filter { (index, instruction) ->
            val call = instruction as? FiveRegisterInstruction ?: return@filter false
            instruction.getReference<MethodReference>()?.name == "getValue" && call.registerCount == 1 &&
                lastWrite(code, index, call.registerC)?.reads(holder) == true
        }.mapNotNull { (index, _) ->
            val branch = (index + 1 until minOf(code.size, index + 12)).firstOrNull { code[it].opcode in BRANCHES }
                ?: return@mapNotNull null
            val compare = code[branch]
            val literal = if (compare is TwoRegisterInstruction) {
                literalIn(code, branch, compare.registerB) ?: literalIn(code, branch, compare.registerA)
            } else {
                0
            }
            branch to literal
        }

    private fun literalIn(code: List<Instruction>, index: Int, register: Int): Int? =
        (lastWrite(code, index, register) as? NarrowLiteralInstruction)?.narrowLiteral

    private fun lastWrite(code: List<Instruction>, index: Int, register: Int): Instruction? {
        for (at in index - 1 downTo 0) {
            val write = code[at]
            if (write.opcode.setsRegister() && (write as? OneRegisterInstruction)?.registerA == register) return write
        }
        return null
    }

    private fun Instruction.reads(holder: FieldReference) = opcode == Opcode.SGET_OBJECT &&
        getReference<FieldReference>()?.let { it.definingClass == holder.definingClass && it.name == holder.name } == true

    private fun Method.code() = implementation?.instructions?.toList() ?: emptyList()

    private fun classes(apk: File): Map<String, ClassDef> {
        val byType = HashMap<String, ClassDef>()
        val container = Fixtures.dexContainer(apk, Opcodes.getDefault())
        for (entry in container.dexEntryNames) {
            for (classDef in container.getEntry(entry)!!.dexFile.classes) byType.putIfAbsent(classDef.type, classDef)
        }
        return byType
    }

    private companion object {
        val BRANCHES = setOf(
            Opcode.IF_EQ, Opcode.IF_NE, Opcode.IF_LT, Opcode.IF_GE, Opcode.IF_GT, Opcode.IF_LE,
            Opcode.IF_EQZ, Opcode.IF_NEZ, Opcode.IF_LTZ, Opcode.IF_GEZ, Opcode.IF_GTZ, Opcode.IF_LEZ,
        )
    }
}
