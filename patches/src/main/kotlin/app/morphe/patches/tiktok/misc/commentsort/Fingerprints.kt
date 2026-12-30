/*
 * Copyright 2026 icysymmetra/tiktok-patches-for-morphe contributors
 * https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/e1fb74c7
 */
package app.morphe.patches.tiktok.misc.commentsort

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.readsLazyAb
import app.morphe.patches.tiktok.shared.resolveLazyAbGate
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

/** The setting the comment sort menu is shaped by, which both anchors below rest on. */
internal const val COMMENT_SORT_STYLE_KEY = "comment_sort_opt_style"

/**
 * The rollout gate. Anchored on the string rather than on the obfuscated lambda class upstream
 * names, because that name changes every build; the string does not. Parameter and return types
 * match by prefix, so "L" is any object.
 *
 * <p>This is the looser of the two anchors and so the one that could bind quietly: the patcher
 * takes the first match and does not complain about a second. In 46.2.3 exactly two methods carry
 * the string and only one has this shape, so there is nothing to pick between; on a build with
 * more, this would bind to whichever came first rather than fail. The eligibility anchor below
 * refuses a second candidate by name instead.
 */
/**
 * At most one object parameter. The lambda that reads the key was an R8-outlined static body
 * taking its captured receiver up to 46.8.3 and is a zero-parameter instance `invoke()` on
 * 46.9.3; the patch follows the key's register and reads no parameter, so either shape will do.
 * The other carrier of the key on every build is a `()V` settings registrar, which the return
 * type keeps out.
 */
internal object CommentSortOptionStyleFingerprint : Fingerprint(
    returnType = "L",
    strings = listOf(COMMENT_SORT_STYLE_KEY),
    custom = { method, _ ->
        method.parameterTypes.size <= 1 && method.parameterTypes.all { it.startsWith("L") }
    },
)

/**
 * The per-post eligibility check.
 *
 * <p>Its class was written here as `LX/0v8y;` and it carries no string of its own, so there was
 * nothing to hold on to but that name. What it does have is a lazily read AB value, and the key
 * that value reads is `comment_sort_opt_style`, the same one the style fingerprint above is
 * anchored on. That key is TikTok's own name and is on all three builds.
 */
internal fun resolveCommentSortEligibility(): MutableMethod =
    resolveLazyAbGate("Comment sort controls", COMMENT_SORT_STYLE_KEY) { method, owner ->
        method.returnType == "Z" &&
            method.parameterTypes.map(CharSequence::toString) ==
            listOf("Lcom/ss/android/ugc/aweme/feed/model/Aweme;") &&
            method.readsLazyAb(owner)
    }

internal const val COMMENT_CONTEXT_SOURCE = "Lcom/ss/android/ugc/aweme/comment/model/CommentContextSource;"
internal const val COMMENT_ITEM_LIST = "Lcom/ss/android/ugc/aweme/comment/model/CommentItemList;"
private const val FUNCTION0 = "Lkotlin/jvm/functions/Function0;"

/**
 * The sort menu's builder (#858). Every way into the menu (the entry beside the comment count,
 * the title panel's buttons) calls this one method through ICommentListAssemAbility, which
 * makes the menu's rows from TikTok's sort modes and shows it.
 */
internal object CommentSortMenuFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/commentv2/commentlist/ui/CommentPowerListAssem;",
    returnType = "V",
    parameters = listOf(COMMENT_CONTEXT_SOURCE, "Landroid/view/View;", "Z", "I", "I", FUNCTION0, FUNCTION0, FUNCTION0),
    strings = listOf("comment_sort_change_button_click"),
)

/**
 * The comment list loader's monitor, handed each page it loads: the top-level pages from the page
 * handler, and the reply pages a "View more" fetches. Only the page handler's call is hooked.
 */
internal object CommentPageMonitorFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(COMMENT_ITEM_LIST),
    strings = listOf("aweme_comment_list_api_monitor_log"),
)

/** The sort modes the menu can leave out, by the enum constant each row picks, and their hook. */
internal val HIDEABLE_SORTS = mapOf(
    "TIME_SORT" to "keepNewestOption",
    "MEDIA_SORT" to "keepMediaOption",
    "CREATOR_SORT" to "keepCreatorOption",
)

/** TikTok's default sort, Top, which is never left out. */
internal const val TOP_SORT = "DEFAULT_SORT"

/** The sort enum, from the menu's read of the sheet's current sort. */
internal fun Method.currentSortType(): String {
    val read = implementation?.instructions?.firstNotNullOfOrNull { instruction ->
        instruction.getReference<MethodReference>()?.takeIf {
            it.definingClass == COMMENT_CONTEXT_SOURCE && it.name == "getCurrSortType" && it.parameterTypes.isEmpty()
        }
    } ?: throw PatchException("Comment sort controls: the menu doesn't read the current sort")
    return read.returnType
}

/**
 * The sort constant a menu row's lambda picks: the one constant of [sortType] its invoke() reads,
 * or null for a class that isn't such a lambda.
 */
internal fun lambdaSort(type: String, sortType: String, classOf: (String) -> ClassDef?): String? {
    val invoke = classOf(type)?.methods?.firstOrNull { it.name == "invoke" && it.parameterTypes.isEmpty() }
        ?: return null
    val reads = invoke.implementation?.instructions?.mapNotNull { instruction ->
        if (instruction.opcode != Opcode.SGET_OBJECT) return@mapNotNull null
        instruction.getReference<FieldReference>()?.takeIf { it.definingClass == sortType && it.type == sortType }?.name
    }?.distinct() ?: return null
    return reads.singleOrNull()
}

/** Where one row of the sort menu goes into the menu's array, and the sort mode it picks. */
internal data class SortRowSite(val index: Int, val register: Int, val sort: String, val rowType: String)

private fun Instruction.firstRegister(): Int? = when (this) {
    is RegisterRangeInstruction -> startRegister
    is FiveRegisterInstruction -> registerC
    else -> null
}

/**
 * Each menu row and the array slot it's stored in. A row is the row class's constructor, taking
 * its title and then a lambda whose invoke() picks one sort constant, with the row in its first
 * register; the row then goes into the menu's array with aput-object. The media and creator rows
 * reach that aput as null on a path of their own when a post has no use for them, and TikTok drops
 * the nulls, so a hook in front of the aput, where nothing branches, can leave a row out by
 * answering null.
 */
internal fun Method.sortRowSites(sortType: String, classOf: (String) -> ClassDef?): List<SortRowSite> {
    val instructions = implementation?.instructions?.toList() ?: return emptyList()
    val sorts = HashMap<String, String?>()
    var lastSort: String? = null
    val pending = HashMap<Int, Pair<String, String>>()
    val sites = mutableListOf<SortRowSite>()
    instructions.forEachIndexed { index, instruction ->
        when (instruction.opcode) {
            Opcode.NEW_INSTANCE -> {
                pending.remove((instruction as OneRegisterInstruction).registerA)
                val type = instruction.getReference<TypeReference>()!!.type
                val sort = sorts.getOrPut(type) { lambdaSort(type, sortType, classOf) }
                if (sort != null) lastSort = sort
            }
            Opcode.INVOKE_DIRECT, Opcode.INVOKE_DIRECT_RANGE -> {
                val reference = instruction.getReference<MethodReference>()!!
                val parameters = reference.parameterTypes.map(CharSequence::toString)
                val sort = lastSort
                if (reference.name == "<init>" && sort != null && parameters.size >= 2 &&
                    parameters[0] == "Ljava/lang/CharSequence;" && parameters[1] == FUNCTION0
                ) {
                    instruction.firstRegister()?.let { pending[it] = sort to reference.definingClass }
                    lastSort = null
                }
            }
            Opcode.APUT_OBJECT -> {
                val stored = (instruction as OneRegisterInstruction).registerA
                pending.remove(stored)?.let { (sort, rowType) -> sites.add(SortRowSite(index, stored, sort, rowType)) }
            }
            else -> if (instruction.opcode.setsRegister()) {
                // A row whose register is written over before its aput is no longer the row.
                (instruction as? OneRegisterInstruction)?.registerA?.let { written ->
                    pending.remove(written)
                    if (instruction.opcode.setsWideRegister()) pending.remove(written + 1)
                }
            }
        }
    }
    return sites
}

/** Where the menu opens with the sheet's current sort, and the callback its rows change it with. */
internal data class SortFallbackSite(val index: Int, val sortRegister: Int, val changeRegister: Int)

/**
 * Right after the menu makes the callback its rows change the sort with. Every row's lambda is
 * built with (current sort, the sheet, that callback), so the first one names both registers;
 * nothing between this point and that lambda may write either of them.
 */
internal fun Method.sortFallbackSite(sortType: String, classOf: (String) -> ClassDef?): SortFallbackSite {
    fun fail(why: String): Nothing = throw PatchException("Comment sort controls: $why")
    val instructions = implementation?.instructions?.toList() ?: fail("the menu has no body")
    val sorts = HashMap<String, String?>()
    val lambda = instructions.indexOfFirst { instruction ->
        if (instruction.opcode != Opcode.INVOKE_DIRECT) return@indexOfFirst false
        val reference = instruction.getReference<MethodReference>()!!
        reference.name == "<init>" &&
            reference.parameterTypes.map(CharSequence::toString).let { it.size == 3 && it[0] == sortType && it[1] == COMMENT_CONTEXT_SOURCE } &&
            sorts.getOrPut(reference.definingClass) { lambdaSort(reference.definingClass, sortType, classOf) } != null
    }
    if (lambda < 0) fail("no menu row lambda takes the current sort")
    val call = instructions[lambda] as FiveRegisterInstruction
    val sortRegister = call.registerD
    val changeRegister = call.registerF
    val made = instructions.subList(0, lambda).indexOfLast { instruction ->
        instruction.opcode == Opcode.NEW_INSTANCE && (instruction as OneRegisterInstruction).registerA == changeRegister
    }
    if (made < 0) fail("the sort change callback isn't made in the menu")
    val constructed = (made + 1 until lambda).firstOrNull { i ->
        val instruction = instructions[i]
        instruction.opcode == Opcode.INVOKE_DIRECT && instruction.firstRegister() == changeRegister &&
            instruction.getReference<MethodReference>()!!.name == "<init>"
    } ?: fail("the sort change callback is never constructed")
    val index = constructed + 1
    val writes = (index until lambda).any { i ->
        val instruction = instructions[i]
        if (!instruction.opcode.setsRegister()) return@any false
        val written = (instruction as? OneRegisterInstruction)?.registerA ?: return@any false
        written == sortRegister || written == changeRegister ||
            (instruction.opcode.setsWideRegister() && (written + 1 == sortRegister || written + 1 == changeRegister))
    }
    if (writes) fail("the current sort or the callback is written over before the rows are made")
    return SortFallbackSite(index, sortRegister, changeRegister)
}

/** Right after the page handler hands a page to the monitor, with the loader and the page. */
internal data class LikeOrderSite(val index: Int, val loaderRegister: Int, val pageRegister: Int)

/**
 * The page handler hands the page to the monitor once its split items are merged in and TikTok's
 * ads are placed, and before any of it is read for the screen. The reply fetch makes the other
 * call to the monitor, so the hook goes in the handler, after its one call.
 */
internal fun Method.likeOrderSite(monitor: MethodReference): LikeOrderSite {
    val instructions = implementation?.instructions?.toList()
        ?: throw PatchException("Comment sort controls: the page handler has no body")
    val calls = instructions.withIndex().filter { (_, instruction) ->
        (instruction.opcode == Opcode.INVOKE_VIRTUAL || instruction.opcode == Opcode.INVOKE_VIRTUAL_RANGE) &&
            instruction.getReference<MethodReference>()?.let {
                it.definingClass == monitor.definingClass && it.name == monitor.name &&
                    it.returnType == monitor.returnType &&
                    it.parameterTypes.map(CharSequence::toString) == monitor.parameterTypes.map(CharSequence::toString)
            } == true
    }
    if (calls.size != 1) {
        throw PatchException("Comment sort controls: the page handler calls the monitor ${calls.size} times, not once")
    }
    val (index, call) = calls.single()
    val (loader, page) = when (call) {
        is RegisterRangeInstruction -> call.startRegister to call.startRegister + 1
        is FiveRegisterInstruction -> call.registerC to call.registerD
        else -> throw PatchException("Comment sort controls: the monitor call names no registers")
    }
    return LikeOrderSite(index + 1, loader, page)
}
