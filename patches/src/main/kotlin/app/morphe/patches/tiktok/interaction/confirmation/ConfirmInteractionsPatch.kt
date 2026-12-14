/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.patches.tiktok.interaction.confirmation

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.checkCast
import app.morphe.util.addInstruction
import app.morphe.util.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.interaction.blockauthor.blockAuthorPatch
import app.morphe.patches.tiktok.interaction.quickactions.LongPressRepostGateFingerprint
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.follow.followDiagnosticsPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.misc.theme.declaredVersions
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.findFreeRegister
import app.morphe.util.getReference
import app.morphe.util.indexOfFirstInstructionOrThrow
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val TAP_CONFIRMATION = "Lapp/morphe/extension/tiktok/interaction/TapConfirmation;"

private object FollowClickFingerprint : Fingerprint(
    strings = listOf("VIDEO_CANCEL_REPORT_SKIP_BEHAVIOR", "click_add", "guide_dm"),
    parameters = listOf("Landroid/view/View;"),
    returnType = "V",
    custom = { method, _ -> method.name == "onClick" },
)

private object LikeClickFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/feed/assem/digg/VideoDiggAssem;",
    strings = listOf("click_like", "long_press_like"),
    parameters = listOf("Landroid/view/View;", "Ljava/lang/String;"),
    returnType = "V",
)

/** TikTok logs this as a comment's like is tapped, from each of the three comment like controls. */
internal const val COMMENT_LIKE_LOG = "onLikeClicked: comment id "
internal const val COMMENT_MODEL = "Lcom/ss/android/ugc/aweme/comment/model/Comment;"

/**
 * The comment list's like and dislike view (TikTok's log calls it LikeAndHateView), a
 * FrameLayout of its own. Its like handler takes where the like came from: click_button for a
 * tap on the heart, double_tap for a double tap on the comment.
 */
internal object CommentLikeClickFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf(COMMENT_LIKE_LOG),
    // Up to 48.1.3 the handler took the comment id (LJ(String)V); 48.2.1's reads it itself (LJFF()V).
    // The hook only hands over the view, so either shape takes it.
    custom = { method, classDef ->
        classDef.superclass == "Landroid/widget/FrameLayout;" &&
            method.parameterTypes.map(CharSequence::toString) in listOf(listOf("Ljava/lang/String;"), emptyList())
    },
)

internal const val PHOTO_COMMENT_DIGG_ASSEM = "Lcom/ss/android/ugc/aweme/comment/photocomment/CommentInnerDiggAssem;"

/**
 * A photo post's comment like. It doesn't keep the comment where the list's view does: it reads it
 * off the item the photo post's like component is bound to, before anything else happens. 48.1.3
 * folded the component's handler into one of TikTok's generated click listeners, a static method
 * that casts the listener's captured object to the component (LY/ACListenerS130S0100000_35_I1;
 * onClick$19 then, LY/ACListenerS111S0100000_32_I1; onClick$38 on 48.2.3), and dropped the second
 * version (CommentInnerDiggAssemV2) 48.0.4 still had.
 */
internal object PhotoCommentLikeClickFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L", "Landroid/view/View;"),
    strings = listOf(COMMENT_LIKE_LOG),
    filters = listOf(checkCast(PHOTO_COMMENT_DIGG_ASSEM)),
    custom = { method, _ -> AccessFlags.STATIC.isSet(method.accessFlags) },
)

internal const val STORY_DIGG_ASSEM = "Lcom/ss/android/ugc/aweme/story/feed/immersive/digg/ImmersiveStoryDiggAssem;"
private const val VIDEO_DIGG_VM = "Lcom/ss/android/ugc/aweme/feed/assem/digg/VideoDiggVM;"
private const val VIDEO_ITEM_PARAMS = "Lcom/ss/android/ugc/aweme/feed/model/VideoItemParams;"

/**
 * A story's like. The story's like buttons share one of TikTok's generated click listeners,
 * whose onClick serves many call sites told apart by an index, and each index leads to a static
 * method of its own. This is the one that casts to the story's like component, reads the story's
 * video and asks the like view model to toggle it. The listener class, the index and the method
 * name all change between builds (84 on 47.0.3, 99 on 46.9.3, 48 on 46.2.3); what it does doesn't.
 */
internal object StoryLikeClickFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L", "Landroid/view/View;"),
    filters = listOf(checkCast(STORY_DIGG_ASSEM)),
    custom = { method, _ -> AccessFlags.STATIC.isSet(method.accessFlags) && method.isStoryLikeToggle() },
)

internal fun Method.isStoryLikeToggle(): Boolean {
    val instructions = implementation?.instructions ?: return false
    var story = false
    var video = false
    var toggle = false
    for (instruction in instructions) {
        if (instruction.opcode == Opcode.CHECK_CAST &&
            instruction.getReference<TypeReference>()?.type == STORY_DIGG_ASSEM
        ) story = true
        val call = instruction.getReference<MethodReference>() ?: continue
        if (call.definingClass == VIDEO_ITEM_PARAMS && call.name == "getAweme") video = true
        if (call.definingClass == VIDEO_DIGG_VM &&
            call.parameterTypes.map(CharSequence::toString) == listOf("Lkotlin/jvm/functions/Function2;")
        ) toggle = true
    }
    return story && video && toggle
}

/**
 * TikTok's one-tap repost from the bar under a feed video. The bar's repost button calls it with the
 * flag set and the repost guide on the same bar calls it with the flag clear. Either way the repost
 * goes out at once: the flag only picks the log label, quick_repost or normal. A repost with a note
 * is sent by its own panel and never comes here.
 */
internal object QuickRepostFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/upvote/detail/whitebar/UpvoteVideoAssemNew;",
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "Z", "Lkotlin/jvm/functions/Function1;"),
    strings = listOf("quick_repost"),
)

/** The first read of a comment in this method, or -1. */
internal fun Method.firstCommentRead(): Int = implementation?.instructions?.indexOfFirst {
    it.opcode == Opcode.IGET_OBJECT && it.getReference<FieldReference>()?.type == COMMENT_MODEL
} ?: -1

/** The register p0 names: `this` in an instance method, the first parameter in a static one. */
internal fun Method.firstParameterRegister(): Int = implementation!!.registerCount -
    parameterTypes.sumOf { if (it.toString() == "J" || it.toString() == "D") 2 else 1 } -
    (if (AccessFlags.STATIC.isSet(accessFlags)) 0 else 1)

/**
 * Asks with the comment the method has just read, before it has done anything else. p0 is what the
 * second tap has to come from: the like component on a build that keeps the handler there, the
 * generated listener that holds it on one that folds the handler into a static method (48.1.3 on).
 */
internal fun MutableMethod.hookAfterCommentRead() {
    val read = firstCommentRead()
    if (read < 0) throw PatchException("Confirm interactions: $definingClass no longer reads the comment it likes")
    val comment = getInstruction<TwoRegisterInstruction>(read).registerA
    val owner = firstParameterRegister()
    val at = read + 1
    val answer = findFreeRegister(at, comment, owner)
    addInstructionsWithLabels(at, """
        invoke-static { p0, v$comment }, $TAP_CONFIRMATION->commentLike(Ljava/lang/Object;Ljava/lang/Object;)Z
        move-result v$answer
        if-nez v$answer, :allow_comment_like
        return-void
    """, ExternalLabel("allow_comment_like", getInstruction(at)))
}

/**
 * Asks after the story's video is read, so the extension judges that story rather than the
 * feed video behind the story viewer, and before TikTok asks the view model to like it.
 */
internal fun MutableMethod.hookStoryLike() {
    val read = indexOfFirstInstructionOrThrow {
        getReference<MethodReference>()?.let { it.definingClass == VIDEO_ITEM_PARAMS && it.name == "getAweme" } == true
    }
    val result = getInstruction(read + 1)
    if (result.opcode != Opcode.MOVE_RESULT_OBJECT || result !is OneRegisterInstruction) {
        throw PatchException("Confirm interactions: the story like no longer keeps the video it reads")
    }
    val video = result.registerA
    val at = read + 2
    val answer = findFreeRegister(at, video)
    addInstructionsWithLabels(at, """
        invoke-static { p1, v$video }, $TAP_CONFIRMATION->storyLike(Landroid/view/View;Ljava/lang/Object;)Z
        move-result v$answer
        if-nez v$answer, :allow_story_like
        return-void
    """, ExternalLabel("allow_story_like", getInstruction(at)))
}

/** What the Like button's long-click logs on the branch where TikTok reposts the held video (#642). */
internal const val HELD_LIKE_REPOST_LOG = "repost_button_show"

/** Whether [instruction] writes [register], the high half of a wide write included. */
private fun writes(instruction: com.android.tools.smali.dexlib2.iface.instruction.Instruction, register: Int): Boolean {
    if (!instruction.opcode.setsRegister()) return false
    val target = (instruction as? OneRegisterInstruction)?.registerA ?: return false
    return target == register || (instruction.opcode.setsWideRegister() && target + 1 == register)
}

/**
 * #642: on 48.2.1 and 48.2.3 a hold on the feed's Like has TikTok like the video and repost it
 * about half a second in, with no panel and nothing to release. It happens in the Like button's
 * long-click, the method Disable the long press repost stops at its top. On the branch where
 * TikTok reposts, the long-click logs [HELD_LIKE_REPOST_LOG] and posts the repost right after; the
 * other branch turns the hold into a plain like and is left alone. The ask goes in front of that
 * log, with the button and the video the long-click read at its start, and a stopped hold answers
 * true, which says the press was handled, so letting go isn't turned into a tap that likes.
 */
internal fun MutableMethod.hookHeldLikeRepost() {
    val patch = "Confirm interactions"
    val code = implementation!!.instructions.toList()
    // 48.2.3 loads the log's name with const-string/jumbo; 48.2.1 used a plain const-string.
    val at = code.indexOfFirst {
        (it.opcode == Opcode.CONST_STRING || it.opcode == Opcode.CONST_STRING_JUMBO) &&
            it.getReference<StringReference>()?.string == HELD_LIKE_REPOST_LOG
    }
    if (at < 0) throw PatchException("$patch: $definingClass->$name no longer logs the repost a held Like sends")
    val read = code.indexOfFirst {
        it.getReference<MethodReference>()?.let { call -> call.definingClass == VIDEO_ITEM_PARAMS && call.name == "getAweme" } == true
    }
    val kept = code.getOrNull(read + 1)
    if (read !in 0 until at || kept?.opcode != Opcode.MOVE_RESULT_OBJECT || kept !is OneRegisterInstruction) {
        throw PatchException("$patch: $definingClass->$name no longer reads its video before it reposts")
    }
    if (AccessFlags.STATIC.isSet(accessFlags)) throw PatchException("$patch: $definingClass->$name is static now, so p1 isn't its button")
    val video = kept.registerA
    val button = firstParameterRegister() + 1
    // Both are read late, so nothing on the way there may have put something else in them.
    if (code.subList(read + 2, at).any { writes(it, video) } || code.subList(0, at).any { writes(it, button) }) {
        throw PatchException("$patch: $definingClass->$name reuses its button's or its video's register before it reposts")
    }
    if (video > 15 || button > 15) throw PatchException("$patch: $definingClass->$name keeps its button or its video past v15")
    if (code.any { (it as? BuilderOffsetInstruction)?.target?.location?.index == at }) {
        throw PatchException("$patch: something in $definingClass->$name branches onto the repost's log")
    }
    val answer = findFreeRegister(at, video, button)
    addInstructionsWithLabels(at, """
        invoke-static { p1, v$video }, $TAP_CONFIRMATION->likeHoldRepost(Landroid/view/View;Ljava/lang/Object;)Z
        move-result v$answer
        if-nez v$answer, :allow_held_like_repost
        const/4 v$answer, 0x1
        return v$answer
    """, ExternalLabel("allow_held_like_repost", getInstruction(at)))
}

@Suppress("unused")
val confirmInteractionsPatch = bytecodePatch(
    name = "Confirm feed interactions",
    description = "Asks for a second tap before Follow, a like, or a quick repost goes " +
        "through, so a stray tap doesn't count, and can ask if you're sure before Not interested, " +
        "an unfollow or a block. It can also count the likes, follows and comments you send each " +
        "day, warn you about a burst in the last hour, keep a history of each day you can export, " +
        "and hold a like or follow that comes too soon after the last. Starts off. Turn it on in " +
        "Hushfeed settings > Feed screen.",
) {
    category("Interaction")
    compatibleWith(*AppCompatibilities.tiktok())
    dependsOn(settingsPatch, sharedExtensionPatch, blockAuthorPatch, followDiagnosticsPatch)
    execute {
        listOf(FollowClickFingerprint to "follow", LikeClickFingerprint to "like").forEach { (fingerprint, callback) ->
            val method = fingerprint.method
            method.requireLocals("Confirm interactions", 1)
            method.addInstructionsWithLabels(0, """
                invoke-static/range { p1 .. p1 }, $TAP_CONFIRMATION->$callback(Landroid/view/View;)Z
                move-result v0
                if-nez v0, :original
                return-void
            """, ExternalLabel("original", method.getInstruction(0)))
        }
        // The comment list's like view reads its comment late, after its tracing has started, so
        // it asks on the way in and the extension reads the comment off the view.
        CommentLikeClickFingerprint.method.apply {
            requireLocals("Confirm interactions", 1)
            addInstructionsWithLabels(0, """
                invoke-static/range { p0 .. p0 }, $TAP_CONFIRMATION->commentLike(Ljava/lang/Object;)Z
                move-result v0
                if-nez v0, :original
                return-void
            """, ExternalLabel("original", getInstruction(0)))
        }
        PhotoCommentLikeClickFingerprint.method.hookAfterCommentRead()
        StoryLikeClickFingerprint.method.hookStoryLike()
        // Every repost the bar sends asks, from its repost button and from its guide alike.
        QuickRepostFingerprint.method.apply {
            requireLocals("Confirm interactions", 1)
            addInstructionsWithLabels(0, """
                invoke-static/range { p0 .. p0 }, $TAP_CONFIRMATION->quickRepost(Ljava/lang/Object;)Z
                move-result v0
                if-nez v0, :original
                return-void
            """, ExternalLabel("original", getInstruction(0)))
        }
        // A hold on Like that TikTok answers with a repost asks too (#642). A build without that
        // branch leaves it out and says so, unless it's a build the patches declare.
        try {
            LongPressRepostGateFingerprint.method.hookHeldLikeRepost()
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[Confirm feed interactions] Left out the ask on a held Like's repost: ${problem.message}")
        }
        // Ask before (#639): TikTok's own Not interested in its share and long press menu, its follow
        // button's unfollow, and the unfollow a profile's Follow button sends (its sheet's Unfollow row).
        hookAskBefore("Confirm feed interactions", packageMetadata.versionName in declaredVersions())
        SettingsStatusLoadFingerprint.method.addInstruction(0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableConfirmInteractions()V")
    }
}
