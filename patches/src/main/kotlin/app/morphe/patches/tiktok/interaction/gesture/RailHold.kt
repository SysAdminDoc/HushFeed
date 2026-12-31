/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.gesture

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.string
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.util.replaceInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.misc.navigation.branchTargets
import app.morphe.patches.tiktok.misc.navigation.writes
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

internal const val RAIL_HOLD_EXTENSION = "Lapp/morphe/extension/tiktok/interaction/RailHold;"
internal const val VIDEO_COMMENT_ASSEM = "Lcom/ss/android/ugc/aweme/feed/assem/videocomment/VideoCommentAssem;"
internal const val VIDEO_SHARE_ASSEM = "Lcom/ss/android/ugc/aweme/feed/assem/share/VideoShareAssem;"
internal const val COMMENT_ABILITY = "Lcom/ss/android/ugc/aweme/feed/assem/ability/IVideoCommentAbility;"
internal const val SHARE_ABILITY = "Lcom/ss/android/ugc/aweme/feed/assem/ability/IVideoShareAbility;"
internal const val FAVORITES_ABILITY = "Lcom/ss/android/ugc/feed/platform/cell/ability/VideoFavoriteAssemAbility;"
internal const val COMMENT_MENU_KEY = "video_comment_button_long_click"
internal const val FAVORITES_MENU_KEY = "video_favorite_button_long_click"
internal const val FAVORITES_MENU_EVENT = "long_press_favorite"
internal const val EDGE_SPEEDUP_ABILITY = "Lcom/ss/android/ugc/aweme/feed/longvideo/edgespeedup/EdgeSpeedupAbility;"
internal const val FAVORITES_TOUCH_LABEL = "getQuickFavoriteOnTouchDelegate"
internal const val VIDEO_FAVORITE_ASSEM = "Lcom/ss/android/ugc/aweme/feed/favorite/VideoFavoriteAssem;"
internal const val FAVORITES_BIND_LABEL = "VideoFavoriteAssem onBind"
internal const val LIKE_LONG_PRESS_LOG = "Long press detected on digg button for aweme: "
internal const val LIKE_LONG_PRESS_ROLLBACK = "long press rollback to click like: "
private const val VIEW = "Landroid/view/View;"
private const val ON_CLICK = "Landroid/view/View\$OnClickListener;"
private const val ON_LONG_CLICK = "Landroid/view/View\$OnLongClickListener;"
private const val ON_TOUCH = "Landroid/view/View\$OnTouchListener;"
private const val HANDLER = "Landroid/os/Handler;"
private const val RUNNABLE = "Ljava/lang/Runnable;"
private const val FUNCTION2 = "Lkotlin/jvm/functions/Function2;"
private const val BOOLEAN = "Ljava/lang/Boolean;"

/** Whether the instruction is TikTok's own View.setOnLongClickListener call. */
internal fun Instruction.setsLongClick(): Boolean =
    opcode == Opcode.INVOKE_VIRTUAL && getReference<MethodReference>()?.let {
        it.definingClass == VIEW && it.name == "setOnLongClickListener" &&
            it.parameterTypes.map(CharSequence::toString) == listOf(ON_LONG_CLICK)
    } == true

/**
 * The Comment button's long press, which opens the emoji row. TikTok reaches it two ways: a
 * long-click listener on the button, or, when a server flag says so, the button's touch listener
 * after a timer of its own that also keeps letting go from counting as a tap. On 47.0.3 the S22
 * gets the second, where no long-click listener is set at all. Both call this one method, which
 * hands the button's place to the emoji row under a key naming it, and that key picks the method
 * out of the class on every build.
 */
internal object CommentMenuFingerprint : Fingerprint(
    definingClass = VIDEO_COMMENT_ASSEM,
    returnType = "V",
    parameters = listOf(),
    strings = listOf(COMMENT_MENU_KEY),
)

/**
 * The Favorites button's long press, which offers a new collection. TikTok's touch listener on the
 * button runs it from a timer that first marks the press as a long one, so letting go doesn't save
 * the video. It's a lambda with an obfuscated name. What picks it out is that it both logs the
 * long press and hands the button's place to the offer under a key naming it, and only it does.
 */
internal object FavoritesMenuFingerprint : Fingerprint(
    name = "invoke",
    returnType = "Ljava/lang/Object;",
    parameters = listOf(),
    strings = listOf(FAVORITES_MENU_KEY, FAVORITES_MENU_EVENT),
)

/**
 * The timer TikTok's touch listener on Favorites posts as a press lands, which marks the press as
 * a long one and runs the collection offer. It names itself in a trace label
 * ("QuickFavoriteManager@2914.getQuickFavoriteOnTouchDelegate$1$action$1" on 47.9.3, the number
 * changing between builds), and its constructor takes the listener it belongs to.
 */
internal object FavoritesTouchTimerFingerprint : Fingerprint(
    name = "run",
    returnType = "V",
    parameters = listOf(),
    filters = listOf(string(FAVORITES_TOUCH_LABEL, StringComparisonType.CONTAINS)),
    custom = { _, classDef -> RUNNABLE in classDef.interfaces },
)

/**
 * The touch listener a Favorites [timer] belongs to: of the types its constructor takes, the one
 * [lookup] finds is a View.OnTouchListener.
 */
internal fun favoritesTouchListenerType(timer: ClassDef, lookup: (String) -> ClassDef?): String {
    val listeners = timer.methods.filter { it.name == "<init>" }
        .flatMap { it.parameterTypes.map(CharSequence::toString) }
        .distinct()
        .filter { type -> lookup(type)?.interfaces?.contains(ON_TOUCH) == true }
    if (listeners.size != 1) {
        throw PatchException("Long-press controls: the Favorites timer ${timer.type} belongs to ${listeners.size} touch listeners, not one.")
    }
    return listeners.single()
}

/**
 * The indexes in the Favorites listener's onTouch where the answer of TikTok's icon check is
 * unboxed into a register: a Function2 call, its Boolean taken out with booleanValue and moved.
 * The index is the move's.
 */
internal fun Method.favoritesPressChecks(): List<Int> {
    val instructions = implementation?.instructions?.toList() ?: return emptyList()
    return instructions.indices.filter { index ->
        instructions[index].opcode == Opcode.INVOKE_INTERFACE &&
            instructions[index].getReference<MethodReference>()?.let {
                it.definingClass == FUNCTION2 && it.name == "invoke"
            } == true &&
            instructions.getOrNull(index + 1)?.opcode == Opcode.MOVE_RESULT_OBJECT &&
            instructions.getOrNull(index + 2)?.let {
                it.opcode == Opcode.CHECK_CAST && it.getReference<TypeReference>()?.type == BOOLEAN
            } == true &&
            instructions.getOrNull(index + 3)?.let {
                it.opcode == Opcode.INVOKE_VIRTUAL && it.getReference<MethodReference>()?.let { call ->
                    call.definingClass == BOOLEAN && call.name == "booleanValue"
                } == true
            } == true &&
            instructions.getOrNull(index + 4)?.opcode == Opcode.MOVE_RESULT
    }.map { it + 4 }
}

/**
 * Hands the answer of TikTok's icon check on Favorites to the extension (#499). Accounts in
 * TikTok's tt_interaction_area_ux_opt test at 3 or more only start the long press when a press
 * lands on the icon or its count, so a hold beside them did nothing at all. The extension answers
 * yes for any press on the button while Hold TikTok's Favorites button to download is on.
 */
internal fun MutableMethod.letFavoritesPressAnywhere() {
    val checks = favoritesPressChecks()
    if (checks.size != 1) {
        throw PatchException("Long-press controls: $definingClass->$name asks ${checks.size} press checks, not one.")
    }
    val moveAt = checks.single()
    val register = (implementation!!.instructions[moveAt] as OneRegisterInstruction).registerA
    addInstructions(
        moveAt + 1,
        """
            invoke-static/range {v$register .. v$register}, $RAIL_HOLD_EXTENSION->favoritesPressCounts(I)Z
            move-result v$register
        """,
    )
}

/**
 * Favorites' bind, run each time the button is put on a video (A4 on 47.9.3). It takes TikTok's
 * touch listener off the button, then gives it one of two things. Signed in, outside the
 * landscape feed and on a post that's out, it's the touch listener whose timer starts the long
 * press. Otherwise it's only a click listener of the assem's own, and there's no long press at
 * all (#499). The method names itself in a trace label.
 */
internal object FavoritesBindFingerprint : Fingerprint(
    definingClass = VIDEO_FAVORITE_ASSEM,
    returnType = "V",
    parameters = listOf("Ljava/lang/Object;"),
    strings = listOf(FAVORITES_BIND_LABEL),
)

/** Whether the instruction is a View.setOnTouchListener call. */
internal fun Instruction.setsTouch(): Boolean =
    opcode == Opcode.INVOKE_VIRTUAL && getReference<MethodReference>()?.let {
        it.definingClass == VIEW && it.name == "setOnTouchListener" &&
            it.parameterTypes.map(CharSequence::toString) == listOf(ON_TOUCH)
    } == true

/**
 * Favorites either gets a plain click or a native touch listener (#499). 48.3.3 inlines
 * both a cached path and the original one. Each has a clear and an install on its own
 * button. The cached path shares its null register with the original and wraps the
 * assem's click lambda in a listener instead of passing the assem to it directly.
 */
internal fun MutableMethod.giveFavoritesItsOwnHold() {
    val code = implementation?.instructions?.toList()
        ?: throw PatchException("Long-press controls: $definingClass->$name has no code.")
    val touches = code.indices.filter { code[it].setsTouch() }
    if (touches.size != 2 && touches.size != 4) {
        throw PatchException("Long-press controls: $definingClass->$name has ${touches.size} touch sites.")
    }
    val targets = branchTargets()
    val hooks = mutableListOf<Pair<Int, String>>()
    fun hook(index: Int, button: Int, action: String) {
        if (index in targets) {
            throw PatchException("Long-press controls: a jump in $definingClass->$name lands at $action.")
        }
        hooks += index to "invoke-static/range {v$button .. v$button}, $RAIL_HOLD_EXTENSION->$action($VIEW)V"
    }
    touches.chunked(2).forEachIndexed { route, (clearAt, installAt) ->
        val clear = code[clearAt] as FiveRegisterInstruction
        val install = code[installAt] as FiveRegisterInstruction
        val load = code.subList(0, clearAt).lastOrNull { it.writes(clear.registerD) }
        if (load?.opcode != Opcode.CONST_4 || (load as NarrowLiteralInstruction).narrowLiteral != 0 ||
            clear.registerC != install.registerC || clear.registerD == install.registerD) {
            throw PatchException("Long-press controls: $definingClass->$name no longer clears and binds the same Favorites button.")
        }
        val cached = touches.size == 4 && route == 0
        val end = touches.getOrNull(route * 2 + 2) ?: code.size
        val clickAt = (clearAt + 1 until end).singleOrNull { index ->
            val call = code[index] as? FiveRegisterInstruction ?: return@singleOrNull false
            val built = code[index - 1] as? FiveRegisterInstruction ?: return@singleOrNull false
            if (call.opcode != Opcode.INVOKE_STATIC || built.opcode != Opcode.INVOKE_DIRECT) return@singleOrNull false
            val setter = call.getReference<MethodReference>() ?: return@singleOrNull false
            val ctor = built.getReference<MethodReference>() ?: return@singleOrNull false
            if (setter.returnType != "V" || setter.parameterTypes.map(CharSequence::toString) != listOf(ON_CLICK, VIEW) ||
                ctor.name != "<init>" || built.registerC != call.registerC
            ) return@singleOrNull false
            val argument = ctor.parameterTypes.singleOrNull()?.toString() ?: return@singleOrNull false
            if (!cached) return@singleOrNull argument == VIDEO_FAVORITE_ASSEM
            index == clearAt + 3 && call.registerD == clear.registerC && code.take(clearAt).any { earlier ->
                earlier.opcode == Opcode.INVOKE_DIRECT && earlier.getReference<MethodReference>()?.let {
                    it.definingClass == argument && it.name == "<init>" &&
                        it.parameterTypes.singleOrNull()?.toString() == VIDEO_FAVORITE_ASSEM
                } == true && (earlier as FiveRegisterInstruction).registerC == built.registerD
            }
        } ?: throw PatchException("Long-press controls: no unique plain Favorites click on route $route of $definingClass->$name.")
        hook(clearAt + 1, clear.registerC, "favoritesBound")
        hook(clickAt, (code[clickAt] as FiveRegisterInstruction).registerD, "favoritesClickOnly")
        // Cached plain -> native goes straight to the install, bypassing the clear.
        if (cached) hook(installAt + 1, install.registerC, "favoritesBound")
    }
    hooks.sortedByDescending { it.first }.forEach { (at, smali) -> addInstructions(at, smali) }
}

/**
 * Favorites' answer to whether a press is on its button (a01 on 48.2.3), the only (FF)Z method of
 * its assem. TikTok's hold check asks it, and so does the video's long-press panel. Signed out it
 * says no before it looks, so a hold on the button the hold save gives its own long press was
 * also held at the hold speed (#499).
 */
internal fun favoritesHitTest(lookup: (String) -> ClassDef?): Method {
    val assem = lookup(VIDEO_FAVORITE_ASSEM)
        ?: throw PatchException("Long-press controls: $VIDEO_FAVORITE_ASSEM is gone.")
    val tests = assem.methods.filter { method ->
        method.returnType == "Z" && method.implementation != null &&
            method.parameterTypes.map(CharSequence::toString) == listOf("F", "F")
    }
    return tests.singleOrNull()
        ?: throw PatchException("Long-press controls: Favorites answers ${tests.size} (FF)Z asks, not one.")
}

/**
 * The index of the move of the hit test's isLogin() answer, which it asks once, first. Refused
 * when a jump lands right after it, where the hook goes.
 */
internal fun Method.favoritesSignedInAnswer(): Int {
    val instructions = implementation?.instructions?.toList()
        ?: throw PatchException("Long-press controls: $definingClass->$name has no code.")
    val asks = instructions.indices.filter { index ->
        instructions[index].getReference<MethodReference>()?.let {
            it.name == "isLogin" && it.returnType == "Z" && it.parameterTypes.isEmpty()
        } == true && instructions.getOrNull(index + 1)?.opcode == Opcode.MOVE_RESULT
    }
    val moveAt = (asks.singleOrNull()
        ?: throw PatchException("Long-press controls: $definingClass->$name asks whether you're signed in ${asks.size} times, not once.")) + 1
    if (moveAt + 1 in branchTargets()) {
        throw PatchException("Long-press controls: a jump in $definingClass->$name lands after its sign-in answer.")
    }
    return moveAt
}

/**
 * Hands the hit test's sign-in answer to the extension, which says yes signed out while the hold
 * save is on, so the test looks at where the press landed and a press on the button isn't held.
 */
internal fun MutableMethod.letFavoritesHitTestSignedOut() {
    val moveAt = favoritesSignedInAnswer()
    val register = (implementation!!.instructions[moveAt] as OneRegisterInstruction).registerA
    addInstructions(
        moveAt + 1,
        """
            invoke-static/range {v$register .. v$register}, $RAIL_HOLD_EXTENSION->favoritesChecksPress(I)Z
            move-result v$register
        """,
    )
}

/**
 * The index of the move of the hit test's one static yes-or-no call that takes nothing, TikTok's
 * tt_interaction_area_ux_opt check (08O9.LIZJ on 48.0.4): yes measures only the icon and its
 * count, no the whole button. Refused when a jump lands right after it, where the hook goes.
 */
internal fun Method.favoritesIconOnlyAnswer(): Int {
    val instructions = implementation?.instructions?.toList()
        ?: throw PatchException("Long-press controls: $definingClass->$name has no code.")
    val asks = instructions.indices.filter { index ->
        instructions[index].opcode == Opcode.INVOKE_STATIC &&
            instructions[index].getReference<MethodReference>()?.let {
                it.returnType == "Z" && it.parameterTypes.isEmpty()
            } == true && instructions.getOrNull(index + 1)?.opcode == Opcode.MOVE_RESULT
    }
    val moveAt = (asks.singleOrNull()
        ?: throw PatchException("Long-press controls: $definingClass->$name asks ${asks.size} area checks, not one.")) + 1
    if (moveAt + 1 in branchTargets()) {
        throw PatchException("Long-press controls: a jump in $definingClass->$name lands after its area check.")
    }
    return moveAt
}

/**
 * Hands the hit test's area check to the extension, which says measure the whole button while the
 * hold save is on: the save then takes a press anywhere on the button, so a press beside the icon
 * isn't held at the hold speed as well (#499).
 */
internal fun MutableMethod.letFavoritesHitTestTakeTheButton() {
    val moveAt = favoritesIconOnlyAnswer()
    val register = (implementation!!.instructions[moveAt] as OneRegisterInstruction).registerA
    addInstructions(
        moveAt + 1,
        """
            invoke-static/range {v$register .. v$register}, $RAIL_HOLD_EXTENSION->favoritesIconOnly(I)Z
            move-result v$register
        """,
    )
}

/**
 * Like's answer to TikTok's hold check and to the video's long-press panel, whether a press is on
 * the heart: the one (FF)Z method of its assem.
 */
internal fun likeHitTest(lookup: (String) -> ClassDef?): Method {
    val assem = lookup(DIGG_CLASS)
        ?: throw PatchException("Long-press controls: $DIGG_CLASS is gone.")
    val tests = assem.methods.filter { method ->
        method.returnType == "Z" && method.implementation != null &&
            method.parameterTypes.map(CharSequence::toString) == listOf("F", "F")
    }
    return tests.singleOrNull()
        ?: throw PatchException("Long-press controls: Like answers ${tests.size} (FF)Z asks, not one.")
}

/**
 * The index of the move of the hit test's first answer, its own class's static yes-or-no call that
 * takes nothing: whether a hold on Like does anything on this account (VideoDiggAssem.du on
 * 48.4.2, the held-Like repost's gates). Its long press asks the same call. Refused when the call
 * isn't the hit test's first, or a jump lands right after it, where the hook goes.
 */
internal fun Method.likeHoldGateAnswer(): Int {
    val instructions = implementation?.instructions?.toList()
        ?: throw PatchException("Long-press controls: $definingClass->$name has no code.")
    val first = instructions.firstOrNull()
    val ref = first?.getReference<MethodReference>()
    if (first?.opcode != Opcode.INVOKE_STATIC || ref == null || ref.definingClass != definingClass ||
        ref.returnType != "Z" || ref.parameterTypes.isNotEmpty() || instructions.getOrNull(1)?.opcode != Opcode.MOVE_RESULT
    ) {
        throw PatchException("Long-press controls: $definingClass->$name no longer starts by asking whether a hold on Like does anything.")
    }
    if (2 in branchTargets()) {
        throw PatchException("Long-press controls: a jump in $definingClass->$name lands after its hold question.")
    }
    return 1
}

/**
 * Hands the hit test's first answer to the extension, which says yes, so Like looks where the
 * press landed on every account and a press on the heart is never held at the hold speed (#675).
 */
internal fun MutableMethod.letLikeHitTestLook() {
    val moveAt = likeHoldGateAnswer()
    val register = (implementation!!.instructions[moveAt] as OneRegisterInstruction).registerA
    addInstructions(
        moveAt + 1,
        """
            invoke-static/range {v$register .. v$register}, $RAIL_HOLD_EXTENSION->likeChecksPress(I)Z
            move-result v$register
        """,
    )
}

/**
 * What a held Like asks first, the yes-or-no Like's hit test and its long press share: TikTok's
 * held-Like repost, off for most accounts (VideoDiggAssem.Pu on 48.4.2).
 */
internal fun likeHoldGate(hitTest: Method, lookup: (String) -> ClassDef?): Method {
    hitTest.likeHoldGateAnswer()
    val asked = hitTest.implementation!!.instructions.first().getReference<MethodReference>()!!
    return lookup(asked.definingClass)?.methods?.singleOrNull {
        it.implementation != null && it.name == asked.name && it.returnType == "Z" && it.parameterTypes.isEmpty()
    } ?: throw PatchException("Long-press controls: $asked is gone.")
}

/**
 * The index of the move of the gate's one app test, tt_upvote_long_press_experiment, which it reads
 * as a kept Boolean. Its other questions stay TikTok's: reposts switched off, and accounts whose
 * column already has a Repost button.
 */
internal fun Method.heldRepostTestAnswer(): Int {
    val code = implementation?.instructions?.toList()
        ?: throw PatchException("Long-press controls: $definingClass->$name has no code.")
    val read = code.indices.singleOrNull {
        val call = code[it].getReference<MethodReference>()
        call?.definingClass == "Ljava/lang/Boolean;" && call.name == "booleanValue"
    }
    if (read == null || code.getOrNull(read + 1)?.opcode != Opcode.MOVE_RESULT || read + 2 in branchTargets()) {
        throw PatchException("Long-press controls: $definingClass->$name reads its test another way.")
    }
    return read + 1
}

/** Lets a switch give this account TikTok's own repost panel on a held Like (#675). */
internal fun MutableMethod.offerHeldRepost() {
    val moveAt = heldRepostTestAnswer()
    val register = (implementation!!.instructions[moveAt] as OneRegisterInstruction).registerA
    addInstructions(
        moveAt + 1,
        """
            invoke-static/range {v$register .. v$register}, $RAIL_HOLD_EXTENSION->offersHeldRepost(Z)Z
            move-result v$register
        """,
    )
}

/** Whether the instruction is a Handler.removeCallbacks(Runnable) call. */
internal fun Instruction.dropsCallbacks(): Boolean =
    opcode == Opcode.INVOKE_VIRTUAL && getReference<MethodReference>()?.let {
        it.definingClass == HANDLER && it.name == "removeCallbacks" &&
            it.parameterTypes.map(CharSequence::toString) == listOf(RUNNABLE)
    } == true

/** Whether the instruction is a Handler.postDelayed(Runnable, long) call. */
internal fun Instruction.postsLater(): Boolean =
    opcode == Opcode.INVOKE_VIRTUAL && getReference<MethodReference>()?.let {
        it.definingClass == HANDLER && it.name == "postDelayed" &&
            it.parameterTypes.map(CharSequence::toString) == listOf(RUNNABLE, "J")
    } == true

/** Whether the instruction asks the hold ability's (FF)Z check. */
internal fun Instruction.asksHoldCheck(): Boolean =
    opcode == Opcode.INVOKE_INTERFACE && getReference<MethodReference>()?.let {
        it.definingClass == EDGE_SPEEDUP_ABILITY && it.returnType == "Z" &&
            it.parameterTypes.map(CharSequence::toString) == listOf("F", "F")
    } == true

/**
 * TikTok's hold gesture's touch listener. As a press lands it runs the hold check and, when the
 * check lets the press through, posts the hold's start for 300 ms later. It drops that post with
 * removeCallbacks when the finger moves off the spot, when a second finger lands and when the
 * press ends. The class is obfuscated. It is the only touch listener that asks the hold ability's
 * check.
 */
internal object HoldTouchFingerprint : Fingerprint(
    name = "onTouch",
    returnType = "Z",
    parameters = listOf(VIEW, "Landroid/view/MotionEvent;"),
    filters = listOf(
        methodCall(
            opcode = Opcode.INVOKE_INTERFACE,
            definingClass = EDGE_SPEEDUP_ABILITY,
            returnType = "Z",
            parameters = listOf("F", "F"),
        ),
    ),
    custom = { method, classDef ->
        "Landroid/view/View\$OnTouchListener;" in classDef.interfaces &&
            method.implementation?.instructions?.any { it.asksHoldCheck() } == true &&
            method.implementation?.instructions?.any { it.dropsCallbacks() } == true
    },
)

/**
 * The touch listener some accounts get on the whole video, which opens the menu from a timer of its
 * own. As a press lands it asks the hold ability's check too, with the press's place on the screen,
 * and sets no timer for a hold. TikTok merges such listeners into one class, so this is the static
 * method behind it: the one that takes a press and asks with its raw place.
 */
internal object MenuTimerTouchFingerprint : Fingerprint(
    returnType = "Z",
    filters = listOf(
        methodCall(
            opcode = Opcode.INVOKE_INTERFACE,
            definingClass = EDGE_SPEEDUP_ABILITY,
            returnType = "Z",
            parameters = listOf("F", "F"),
        ),
    ),
    custom = { method, _ ->
        method.parameterTypes.map(CharSequence::toString).takeLast(2) == listOf(VIEW, "Landroid/view/MotionEvent;") &&
            method.implementation?.instructions?.let { code ->
                code.any { it.asksHoldCheck() } && code.any { it.readsRawPlace() } && code.none { it.postsLater() }
            } == true
    },
)

private fun Instruction.readsRawPlace() = opcode == Opcode.INVOKE_VIRTUAL &&
    getReference<MethodReference>()?.let { it.definingClass == "Landroid/view/MotionEvent;" && it.name == "getRawX" } == true

/** The Share button's view setup, which gives it and two of its children their long presses. */
internal object ShareViewCreatedFingerprint : Fingerprint(
    definingClass = VIDEO_SHARE_ASSEM,
    name = "onViewCreated",
    returnType = "V",
    parameters = listOf(VIEW),
    custom = { method, _ -> method.implementation?.instructions?.any { it.setsLongClick() } == true },
)

/**
 * The indexes in TikTok's hold check of the asks to [ability] whether a press is on its button:
 * an interface call taking the press's two floats and answering Z, its answer moved straight
 * into a register. The index is the move's.
 */
internal fun Method.railHitTests(ability: String): List<Int> {
    val instructions = implementation?.instructions?.toList() ?: return emptyList()
    return instructions.indices.filter { index ->
        val instruction = instructions[index]
        instruction.opcode == Opcode.INVOKE_INTERFACE && instruction.getReference<MethodReference>()?.let {
            it.definingClass == ability && it.returnType == "Z" &&
                it.parameterTypes.map(CharSequence::toString) == listOf("F", "F")
        } == true && instructions.getOrNull(index + 1)?.opcode == Opcode.MOVE_RESULT
    }.map { it + 1 }
}

/**
 * Hands each Comment, Share and Favorites ask in TikTok's hold check to the extension, which
 * answers "not on it" for a button a hold plays at the hold speed on. Inserted after each answer's
 * move, last one first so the indexes found hold.
 */
internal fun MutableMethod.answerRailHitTests() {
    val asks = railHitTests(COMMENT_ABILITY).map { it to "commentStopsHold" } +
        railHitTests(SHARE_ABILITY).map { it to "shareStopsHold" } +
        railHitTests(FAVORITES_ABILITY).map { it to "favoritesStopsHold" }
    for (answer in listOf("commentStopsHold", "shareStopsHold", "favoritesStopsHold")) {
        if (asks.none { it.second == answer }) {
            throw PatchException("Long-press controls: the hold check no longer asks the button $answer answers for.")
        }
    }
    asks.sortedByDescending { it.first }.forEach { (moveAt, answer) ->
        val register = (implementation!!.instructions[moveAt] as OneRegisterInstruction).registerA
        addInstructions(
            moveAt + 1,
            """
                invoke-static/range {v$register .. v$register}, $RAIL_HOLD_EXTENSION->$answer(Z)Z
                move-result v$register
            """,
        )
    }
}

/**
 * TikTok's long press on Like: its like panel, which likes the video as the press ends, or a
 * plain like where the panel is off ("long press rollback to click like"). Its touch listener
 * and its long-click listener both call it, the first after marking the press as a long one so
 * letting go isn't a tap. Two of its log lines pick it out of the class.
 */
internal object LikeLongPressFingerprint : Fingerprint(
    definingClass = DIGG_CLASS,
    returnType = "Z",
    parameters = listOf(VIEW),
    strings = listOf(LIKE_LONG_PRESS_LOG, LIKE_LONG_PRESS_ROLLBACK),
)

/**
 * Answers TikTok's plain like on a long press as handled, before it logs or likes anything, while
 * a hold saves the video (#499): with no like panel, a hold on Like beside the save button liked
 * the video with nothing on screen. The like panel stays TikTok's, so its Repost works (#642).
 *
 * The question goes right in front of the plain like's log line, and its answer lands in the
 * register that line loads the text into, which nothing reads before the load writes it.
 */
internal fun MutableMethod.takeLikeHoldWhenSaving() {
    val instructions = implementation?.instructions?.toList()
        ?: throw PatchException("Long-press controls: $definingClass->$name has no code.")
    val logs = instructions.indices.filter { index ->
        (instructions[index].opcode == Opcode.CONST_STRING || instructions[index].opcode == Opcode.CONST_STRING_JUMBO) &&
            instructions[index].getReference<StringReference>()?.string == LIKE_LONG_PRESS_ROLLBACK
    }
    val log = logs.singleOrNull()
        ?: throw PatchException("Long-press controls: $definingClass->$name logs its plain like ${logs.size} times, not once.")
    if (log in branchTargets()) {
        throw PatchException("Long-press controls: a jump in $definingClass->$name lands on its plain like's log line.")
    }
    val register = (instructions[log] as OneRegisterInstruction).registerA
    val handled = if (register < 16) "const/4 v$register, 0x1" else "const/16 v$register, 0x1"
    addInstructionsWithLabels(
        log,
        """
            invoke-static {}, $RAIL_HOLD_EXTENSION->likeHoldTaken()Z
            move-result v$register
            if-eqz v$register, :rail_hold_plain_like
            $handled
            return v$register
        """,
        ExternalLabel("rail_hold_plain_like", getInstruction(log)),
    )
}

/** Returns from the Comment button's long press before the emoji row when the press is held. */
internal fun MutableMethod.skipCommentMenuWhenHeld() =
    guardAtEntry("Long-press controls", "invoke-static {}, $RAIL_HOLD_EXTENSION->skipCommentMenu()Z", "return-void")

/**
 * Leaves the Favorites long press before it logs or offers anything when the press is held. The
 * lambda answers Kotlin's Unit, whose field name is obfuscated too, so the skip jumps to where
 * the lambda itself loads Unit and returns it.
 */
internal fun MutableMethod.skipFavoritesMenuWhenHeld() {
    val instructions = implementation!!.instructions.toList()
    val unit = instructions.indices.lastOrNull { index ->
        instructions[index].opcode == Opcode.SGET_OBJECT &&
            instructions[index].getReference<FieldReference>()?.type == "Lkotlin/Unit;" &&
            instructions.getOrNull(index + 1)?.opcode == Opcode.RETURN_OBJECT &&
            (instructions[index] as OneRegisterInstruction).registerA ==
            (instructions[index + 1] as OneRegisterInstruction).registerA
    } ?: throw PatchException("Long-press controls: $definingClass->$name no longer returns Unit at its end.")
    requireLocals("Long-press controls", 1)
    addInstructionsWithLabels(
        0,
        """
            invoke-static {}, $RAIL_HOLD_EXTENSION->skipFavoritesMenu()Z
            move-result v0
            if-nez v0, :rail_hold_unit
        """,
        ExternalLabel("rail_hold_unit", getInstruction(unit)),
    )
}

/**
 * Sends each of the hold listener's drops through the extension, which drops the post the same
 * way and forgets every pass, so a press TikTok won't hold opens its button's menu as before.
 */
internal fun MutableMethod.routeHoldDrops() {
    val sites = implementation!!.instructions.withIndex().filter { it.value.dropsCallbacks() }.map { it.index }
    if (sites.isEmpty()) throw PatchException("Long-press controls: $definingClass->$name no longer drops its hold.")
    sites.forEach { index ->
        val call = implementation!!.instructions[index] as FiveRegisterInstruction
        replaceInstruction(
            index,
            "invoke-static {v${call.registerC}, v${call.registerD}}, $RAIL_HOLD_EXTENSION->holdDropped($HANDLER$RUNNABLE)V",
        )
    }
}

/**
 * Sends the hold listener's one post, which starts the speed-up 300 ms after a press the check let
 * through, through the extension, so a long press on that touch knows TikTok is holding it (#780).
 */
internal fun MutableMethod.routeHoldStart() {
    val sites = implementation!!.instructions.withIndex().filter { it.value.postsLater() }.map { it.index }
    if (sites.size != 1) throw PatchException("Long-press controls: $definingClass->$name posts its hold in ${sites.size} places, not one.")
    val call = implementation!!.instructions[sites.single()] as FiveRegisterInstruction
    replaceInstruction(
        sites.single(),
        "invoke-static {v${call.registerC}, v${call.registerD}, v${call.registerE}, v${call.registerF}}, " +
            "$RAIL_HOLD_EXTENSION->holdPosted($HANDLER${RUNNABLE}J)Z",
    )
}

/**
 * Hands the hold check's answer to the extension as the press lands, with the cell the press is
 * placed in and the press, so a hold never starts on a button that's drawn away from where TikTok
 * looks for it (#675). The cell and the press are read from the listener's own parameters, so a
 * build that writes over either is refused.
 */
internal fun MutableMethod.checkHoldAgainstDrawnButtons() {
    val code = implementation!!.instructions.toList()
    val asks = code.indices.filter { code[it].asksHoldCheck() }
    if (asks.size != 1) throw PatchException("Long-press controls: $definingClass->$name runs its hold check in ${asks.size} places, not one.")
    val moveAt = asks.single() + 1
    if (code.getOrNull(moveAt)?.opcode != Opcode.MOVE_RESULT || moveAt + 1 in branchTargets()) {
        throw PatchException("Long-press controls: $definingClass->$name no longer reads its hold check's answer on its own.")
    }
    val registers = implementation!!.registerCount
    val press = registers - 1
    val cell = registers - 2
    if (press > 15) throw PatchException("Long-press controls: $definingClass->$name keeps its press past the registers the hook can reach.")
    if (code.any { it.writes(press) || it.writes(cell) }) {
        throw PatchException("Long-press controls: $definingClass->$name writes over its press or its cell.")
    }
    val answer = (code[moveAt] as OneRegisterInstruction).registerA
    addInstructions(
        moveAt + 1,
        """
            invoke-static {v$answer, v$cell, v$press}, $RAIL_HOLD_EXTENSION->holdStarts(I${VIEW}Landroid/view/MotionEvent;)Z
            move-result v$answer
        """,
    )
}

/** Hands the menu timer's answer from the hold check to the extension, which knows a press the hold already has. */
internal fun MutableMethod.keepMenuTimerOffHeldPress() {
    val code = implementation!!.instructions.toList()
    val asks = code.indices.filter { code[it].asksHoldCheck() }
    if (asks.size != 1) throw PatchException("Long-press controls: $definingClass->$name runs its hold check in ${asks.size} places, not one.")
    val moveAt = asks.single() + 1
    if (code.getOrNull(moveAt)?.opcode != Opcode.MOVE_RESULT || moveAt + 1 in branchTargets()) {
        throw PatchException("Long-press controls: $definingClass->$name no longer reads its hold check's answer on its own.")
    }
    val answer = (code[moveAt] as OneRegisterInstruction).registerA
    if (answer > 15) throw PatchException("Long-press controls: $definingClass->$name keeps its answer past the registers the hook can reach.")
    addInstructions(
        moveAt + 1,
        """
            invoke-static {v$answer}, $RAIL_HOLD_EXTENSION->heldForMenu(Z)Z
            move-result v$answer
        """,
    )
}

/** Sends each of the method's long-click sets through [hook], which wraps TikTok's listener. */
internal fun MutableMethod.routeLongClicks(hook: String) {
    val sites = implementation!!.instructions.withIndex().filter { it.value.setsLongClick() }.map { it.index }
    if (sites.isEmpty()) throw PatchException("Long-press controls: $definingClass->$name sets no long press.")
    sites.forEach { index ->
        val call = implementation!!.instructions[index] as FiveRegisterInstruction
        replaceInstruction(
            index,
            "invoke-static {v${call.registerC}, v${call.registerD}}, $RAIL_HOLD_EXTENSION->$hook($VIEW$ON_LONG_CLICK)V",
        )
    }
}
