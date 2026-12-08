/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.confirmation

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal const val ASK_BEFORE = "Lapp/morphe/extension/tiktok/interaction/AskBefore;"
internal const val BASE_SHARE_PACKAGE = "Lcom/ss/android/ugc/aweme/share/base/model/BaseSharePackage;"
internal const val RELATION_VIEW_DELEGATE = "Lcom/ss/android/ugc/aweme/relation/follow/logic/RelationViewDelegate;"
private const val AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
private const val CONTEXT = "Landroid/content/Context;"
private const val FUNCTION2 = "Lkotlin/jvm/functions/Function2;"

/**
 * TikTok's Not interested in a video's share and long press menu (#639): the click of the menu
 * action whose key is "dislike" and which holds the video. TikTok's other two dislike actions, a
 * comment's and one for another kind of item, hold no video. On 48.1.3 the click takes the package
 * first, reads the menu's secondary actions flag and logs the share panel as where it came from;
 * the action's other two package-first methods are a default dispatch and an empty one.
 */
internal object DislikeShareClickFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf(BASE_SHARE_PACKAGE, CONTEXT),
    strings = listOf("enable_secondary_actions", "click_share_button", "share_panel"),
    custom = { _, classDef -> classDef.isVideoDislikeAction() },
)

internal fun ClassDef.isVideoDislikeAction(): Boolean =
    fields.any { it.type == AWEME && !AccessFlags.STATIC.isSet(it.accessFlags) } &&
        methods.any { it.name == "key" && it.returnsOnly("dislike") }

private fun Method.returnsOnly(value: String): Boolean {
    if (parameterTypes.isNotEmpty() || returnType != "Ljava/lang/String;" || AccessFlags.STATIC.isSet(accessFlags)) return false
    val code = implementation?.instructions?.toList() ?: return false
    return code.size == 2 && code[0].opcode in setOf(Opcode.CONST_STRING, Opcode.CONST_STRING_JUMBO) &&
        code[0].getReference<StringReference>()?.string == value && code[1].opcode == Opcode.RETURN_OBJECT
}

/**
 * The request behind TikTok's follow button, which follows and unfollows alike (#639): it reads
 * the account's follow status, works out the next one and hands both to the button's view model.
 * A plain tap, the tap after a sign-in and TikTok's own Unfollow sheet for a friend all come here,
 * and the button's own class only adds to the tap.
 */
internal object RelationRequestFingerprint : Fingerprint(
    definingClass = RELATION_VIEW_DELEGATE,
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf(FUNCTION2, "Z"),
    strings = listOf("click_rec_label", "config in RelationViewDelegate is null"),
)

/** Asks before TikTok's Not interested click runs, handing over the action, the package and the context. */
internal fun MutableMethod.askBeforeNotInterested(patch: String) = guardAtEntry(
    patch,
    "invoke-static/range { p0 .. p2 }, $ASK_BEFORE->holdNotInterested(Ljava/lang/Object;Ljava/lang/Object;$CONTEXT)Z",
    "return-void",
)

/** Asks before the follow button's request unfollows, handing over the button's logic, its callback and its flag. */
internal fun MutableMethod.askBeforeUnfollow(patch: String) = guardAtEntry(
    patch,
    "invoke-static/range { p0 .. p2 }, $ASK_BEFORE->holdUnfollow(Ljava/lang/Object;Ljava/lang/Object;I)Z",
    "return-void",
)

/** The extension's stand-in, filled in to run the same Not interested click again after a Yes. */
internal fun MutableMethod.fillNotInterestedBridge(click: Method) = addInstructions(
    0,
    """
        check-cast p0, ${click.definingClass}
        check-cast p1, $BASE_SHARE_PACKAGE
        invoke-virtual { p0, p1, p2 }, ${click.definingClass}->${click.name}($BASE_SHARE_PACKAGE$CONTEXT)V
        return-void
    """,
)

/** The extension's stand-in, filled in to send the same follow button request again after a Yes. */
internal fun MutableMethod.fillUnfollowBridge(request: Method) = addInstructions(
    0,
    """
        check-cast p0, $RELATION_VIEW_DELEGATE
        check-cast p1, $FUNCTION2
        invoke-virtual { p0, p1, p2 }, $RELATION_VIEW_DELEGATE->${request.name}(${FUNCTION2}Z)V
        return-void
    """,
)

/**
 * Ask before's two hooks on TikTok's own clicks, each with its bridge back. A build without one
 * leaves it out and says so, unless it's a build the patches declare.
 */
internal fun hookAskBefore(patch: String, declared: Boolean) {
    val bridges = mutableClassDefBy(ASK_BEFORE)
    // Each bridge is filled before its hook goes in, so a hook never stops a click it can't run again.
    try {
        val click = DislikeShareClickFingerprint.method
        bridges.methods.single { it.name == "runNotInterested" }.fillNotInterestedBridge(click)
        click.askBeforeNotInterested(patch)
    } catch (problem: Exception) {
        if (declared) throw problem
        println("[$patch] Left out Ask before on TikTok's Not interested: ${problem.message}")
    }
    try {
        val request = RelationRequestFingerprint.method
        bridges.methods.single { it.name == "runUnfollow" }.fillUnfollowBridge(request)
        request.askBeforeUnfollow(patch)
    } catch (problem: Exception) {
        if (declared) throw problem
        println("[$patch] Left out Ask before on TikTok's unfollow: ${problem.message}")
    }
}
