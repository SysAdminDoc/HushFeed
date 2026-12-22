/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.commenttools

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.cloneMutable
import app.morphe.util.getReference
import app.morphe.util.singleOrPatchException
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

/** TikTok's screen around one list of comments. */
internal const val COMMENT_LIST_SCREEN =
    "Lcom/ss/android/ugc/aweme/commentv2/commentlist/ui/CommentPowerListAssem;"
/** What TikTok calls on that screen to move an open panel on to another video. */
internal const val COMMENT_PAGE_REUSE = "Lcom/ss/android/ugc/aweme/comment/api/ICommentPageReusedProtocol;"
internal const val COMMENT_LIST_EXTENSION = "Lapp/morphe/extension/tiktok/comment/CommentListScreen;"
private const val SCROLLING_LIST = "Landroidx/recyclerview/widget/RecyclerView;"
private const val VIDEO = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"

private fun Method.takes(vararg types: String) = parameterTypes.map(CharSequence::toString) == types.toList()

/** What the screen's own page load goes through, as smali references. */
internal class CommentPageMembers(
    /** On the screen: its list. */
    val list: String,
    /** On the screen: the model behind it. */
    val model: String,
    /** On the model: where the paging stands. */
    val state: String,
    /** On that: whether there is another page, and whether one is loading. */
    val more: String,
    val loading: String,
    /** On the model: loads the next page, once [loading] is set. */
    val load: String,
)

/**
 * TikTok loads the next page of comments as the list scrolls, and from one method that jumps to a
 * comment further down. That one marks a page as loading and asks the model for it, so it names
 * everything the extension needs. Null when any of it is missing or could be two things.
 */
internal fun ClassDef.commentPageMembers(): CommentPageMembers? {
    val jump = methods.filter { method ->
        method.returnType == "V" && method.takes("I") &&
            method.implementation?.instructions?.count { it.opcode == Opcode.IPUT_BOOLEAN } == 1
    }.singleOrNull() ?: return null
    val code = jump.implementation!!.instructions.toList()
    fun call(at: Int) = code.getOrNull(at)?.getReference<MethodReference>()

    val marked = code.indexOfFirst { it.opcode == Opcode.IPUT_BOOLEAN }
    val loading = code[marked].getReference<FieldReference>() ?: return null
    // The model is fetched once more in between, so this is the first call with no answer.
    val load = (marked + 1 until code.size).mapNotNull(::call).firstOrNull { it.returnType == "V" }
        ?.takeIf { it.parameterTypes.isEmpty() } ?: return null
    val calls = code.indices.mapNotNull(::call).filter { it.parameterTypes.isEmpty() }
    val model = calls.filter { it.definingClass == type && it.returnType == load.definingClass }
        .distinctBy { it.toString() }.singleOrNull() ?: return null
    val state = calls.filter { it.definingClass == load.definingClass && it.returnType == loading.definingClass }
        .distinctBy { it.toString() }.singleOrNull() ?: return null
    val more = code.filter { it.opcode == Opcode.IGET_BOOLEAN }.mapNotNull { it.getReference<FieldReference>() }
        .filter { it.definingClass == loading.definingClass && it.name != loading.name }
        .distinctBy { it.toString() }.singleOrNull() ?: return null
    // The screen's own getter, whose answer the very next call asks for its layout.
    val list = code.indices.filter { at ->
        call(at)?.let { it.definingClass == type && it.parameterTypes.isEmpty() && it.returnType.startsWith("L") } == true &&
            (at + 1 until code.size).firstNotNullOfOrNull(::call)
                ?.let { it.definingClass == SCROLLING_LIST && it.name == "getLayoutManager" } == true
    }.mapNotNull(::call).distinctBy { it.toString() }.singleOrNull() ?: return null

    return CommentPageMembers("$list", "$model", "$state", "$more", "$loading", "$load")
}

/** The extension's three questions about a comment screen, answered from the members TikTok uses. */
internal fun CommentPageMembers.bodies() = mapOf(
    "listOf" to """
        check-cast p0, $COMMENT_LIST_SCREEN
        invoke-virtual { p0 }, $list
        move-result-object v0
        return-object v0
    """,
    "nextPageOf" to """
        check-cast p0, $COMMENT_LIST_SCREEN
        invoke-virtual { p0 }, $model
        move-result-object v0
        invoke-virtual { v0 }, $state
        move-result-object v0
        iget-boolean v1, v0, $more
        iget-boolean v0, v0, $loading
        shl-int/lit8 v0, v0, 0x1
        or-int/2addr v0, v1
        return v0
    """,
    "loadNextPageOf" to """
        check-cast p0, $COMMENT_LIST_SCREEN
        invoke-virtual { p0 }, $model
        move-result-object v0
        invoke-virtual { v0 }, $state
        move-result-object v1
        const/4 v2, 0x1
        iput-boolean v2, v1, $loading
        invoke-virtual { v0 }, $load
        return-void
    """,
)

/**
 * Lets the extension load the next page of a comment list that is narrowed too short to scroll, and
 * tells it when the panel closes or moves on to another video (#763). Everything is found before
 * anything is written, the way every Comment tools hook does.
 */
internal fun resolveCommentPages(): CommentToolsWrite {
    val extension = mutableClassDefBy(COMMENT_LIST_EXTENSION)
    fun bridge(name: String) = extension.methods.filter { it.name == name }
        .singleOrPatchException("Comment tools: extension bridge $name")
    return resolveCommentPages(
        classDefByOrNull(COMMENT_LIST_SCREEN)?.let { mutableClassDefBy(it) },
        classDefByOrNull(COMMENT_PAGE_REUSE),
        extension,
        listOf(bridge("listOf"), bridge("nextPageOf"), bridge("loadNextPageOf")),
    )
}

internal fun resolveCommentPages(
    screen: MutableClass?,
    reuse: ClassDef?,
    extension: MutableClass,
    stubs: List<MutableMethod>,
): CommentToolsWrite {
    fun refuse(what: String): Nothing = throw PatchException("Comment tools: the comment list $what.")
    if (screen == null) refuse("screen is gone")
    val members = screen.commentPageMembers() ?: refuse("no longer loads its next page the way it did")
    fun own(name: String, vararg takes: String): MutableMethod = screen.methods.filter {
        it.name == name && it.returnType == "V" && it.takes(*takes) &&
            !AccessFlags.STATIC.isSet(it.accessFlags) && it.implementation != null
    }.singleOrNull() ?: refuse("screen has no single $name")

    val created = own("onViewCreated", "Landroid/view/View;")
    val dismissed = own("onDismiss")
    val reused = own(
        reuse?.methods?.filter { it.takes(VIDEO) }?.map { it.name }?.singleOrNull()
            ?: refuse("no longer says when it moves to another video"),
        VIDEO,
    )
    val bodies = members.bodies()
    val bridges = stubs.map { it to bodies.getValue(it.name) }

    return {
        bridges.forEach { (stub, smali) ->
            val bridge = stub.cloneMutable(additionalRegisters = 3)
            bridge.addInstructions(0, smali)
            extension.methods.remove(stub)
            extension.methods.add(bridge)
        }
        created.addInstruction(
            0, "invoke-static/range { p0 .. p0 }, $COMMENT_LIST_EXTENSION->onCreated(Ljava/lang/Object;)V")
        reused.addInstruction(
            0, "invoke-static/range { p0 .. p1 }, " +
                "$COMMENT_LIST_EXTENSION->onReused(Ljava/lang/Object;Ljava/lang/Object;)V")
        dismissed.addInstruction(
            0, "invoke-static/range { p0 .. p0 }, $COMMENT_LIST_EXTENSION->onDismissed(Ljava/lang/Object;)V")
    }
}
