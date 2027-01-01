/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.util.addInstructions
import app.morphe.util.cloneMutable
import app.morphe.util.getReference
import app.morphe.util.singleOrPatchException
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val ALL_REPLIES_EXTENSION = "Lapp/morphe/extension/tiktok/comment/AllReplies;"
private const val LIST = "Ljava/util/List;"

/** What TikTok's own answer to a tap on View replies goes through, as smali references. */
internal class ReplyTapMembers(
    /** On the screen: the model behind it. */
    val model: String,
    /** On the model: the tap. */
    val tap: String,
    /** On the model: what holds the list for the order that is picked. */
    val store: String,
    /** On that: the list, which can be missing. */
    val holder: String,
    /** On that: its rows. */
    val rows: String,
    /** The row, what it says it offers, how many replies it has open, and its comment. */
    val row: String,
    val state: String,
    val shown: String,
    val data: String,
    val parent: String,
)

/**
 * [tap] goes through the list to find the row it was made on, so it names the whole way from the
 * model to the list's rows. The row's own members come from its cell ([ReplyModel]), and how many
 * replies it has open is the one number on it that never changes: TikTok hands the list a new row
 * whenever more of them open.
 */
internal fun replyTapMembers(tap: Method, row: ReplyModel, screen: String, classOf: (String) -> ClassDef?): ReplyTapMembers {
    fun fail(why: String): Nothing = throw PatchException("Comment tools: $why")
    if (tap.parameterTypes.map(CharSequence::toString) != listOf(row.type)) fail("View replies no longer takes its row")
    val calls = tap.implementation?.instructions?.mapNotNull { it.getReference<MethodReference>() }.orEmpty()
        .filter { it.parameterTypes.isEmpty() }.distinctBy { it.toString() }
    fun one(what: String, found: List<MethodReference>) = found.singleOrNull()
        ?: fail("View replies no longer goes through one $what, found ${found.size}")

    // The rows are the list some holder hands out, and that holder comes from the model's store.
    val ways = calls.filter { it.returnType == LIST }.flatMap { rows ->
        calls.filter { it.returnType == rows.definingClass }.flatMap { holder ->
            calls.filter { it.returnType == holder.definingClass && it.definingClass == tap.definingClass }
                .map { store -> Triple(store, holder, rows) }
        }
    }
    val (store, holder, rows) = ways.singleOrNull() ?: fail("View replies no longer goes through one list, found ${ways.size}")
    val model = one("model", (classOf(screen) ?: fail("the comment list screen is gone")).methods.filter {
        it.returnType == tap.definingClass && it.parameterTypes.isEmpty() && !AccessFlags.STATIC.isSet(it.accessFlags)
    })
    val shown = (classOf(row.type) ?: fail("the reply row ${row.type} is not in the app")).fields.filter {
        it.type == "I" && AccessFlags.FINAL.isSet(it.accessFlags) && !AccessFlags.STATIC.isSet(it.accessFlags)
    }.singleOrNull() ?: fail("the reply row no longer keeps one count")
    return ReplyTapMembers(
        "$model", "$tap", "$store", "$holder", "$rows",
        row.type, "${row.type}->${row.state.name}()I", "$shown", row.data.smali, row.parent.smali,
    )
}

/** The extension's questions about a list and its reply rows, answered from TikTok's own members. */
internal fun ReplyTapMembers.bodies() = mapOf(
    "rowsOf" to """
        check-cast p0, $COMMENT_LIST_SCREEN
        invoke-virtual { p0 }, $model
        move-result-object v0
        invoke-virtual { v0 }, $store
        move-result-object v0
        invoke-virtual { v0 }, $holder
        move-result-object v0
        if-eqz v0, :none
        invoke-virtual { v0 }, $rows
        move-result-object v0
        return-object v0
        :none
        const/4 v0, 0x0
        return-object v0
    """,
    "parentOf" to """
        instance-of v0, p0, $row
        if-eqz v0, :other
        check-cast p0, $row
        iget-object v0, p0, $data
        if-eqz v0, :other
        iget-object v0, v0, $parent
        return-object v0
        :other
        const/4 v0, 0x0
        return-object v0
    """,
    "stateOf" to """
        check-cast p0, $row
        invoke-virtual { p0 }, $state
        move-result v0
        return v0
    """,
    "shownOf" to """
        check-cast p0, $row
        iget v0, p0, $shown
        return v0
    """,
    "openMoreOf" to """
        check-cast p0, $COMMENT_LIST_SCREEN
        invoke-virtual { p0 }, $model
        move-result-object v0
        check-cast p1, $row
        invoke-virtual { v0, p1 }, $tap
        return-void
    """,
)

/**
 * Lets the extension tap View replies for the reader until a comment's whole thread is open.
 * Everything is found before anything is written, the way every Comment tools hook does.
 */
internal fun resolveAllReplies(members: ReplyTapMembers, extension: MutableClass): CommentToolsWrite {
    fun bridge(name: String) = extension.methods.filter { it.name == name }
        .singleOrPatchException("Comment tools: extension bridge $name")
    val bodies = members.bodies()
    val bridges = listOf(bridge("rowsOf"), bridge("parentOf"), bridge("stateOf"), bridge("shownOf"), bridge("openMoreOf"))
        .map { it to bodies.getValue(it.name) }
    return {
        bridges.forEach { (stub, smali) ->
            val bridge = stub.cloneMutable(additionalRegisters = 1)
            bridge.addInstructions(0, smali)
            extension.methods.remove(stub)
            extension.methods.add(bridge)
        }
    }
}
