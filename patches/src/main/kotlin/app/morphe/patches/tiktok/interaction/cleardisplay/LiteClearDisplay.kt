/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.cleardisplay

import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.misc.optimizer.isBranchTarget
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.getReference
import app.morphe.util.readOnly
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

/** TikTok Lite's home feed fragment, the one that ends clear mode as it moves to a new video. */
internal const val LITE_HOME_FEED = "Lcom/ss/android/ugc/aweme/main/homepage/fragment/FeedFragment;"
private const val LITE_CLEAR_EXTENSION = "Lapp/morphe/extension/tiktok/cleardisplay/LiteClearDisplay;"
private const val LITE_CLEAR_AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
private const val LITE_CLEAR_CONTEXT = "Landroid/content/Context;"
private const val LITE_CLEAR_FRAGMENT = "Landroidx/fragment/app/Fragment;"
private const val LITE_CLEAR_WHAT = "Keep Clear display across videos on TikTok Lite"

/**
 * Where TikTok Lite's home feed ends clear mode for a new video (#630), and Lite's own pieces the
 * hook needs to hand that video the clear mode instead.
 *
 * Lite keeps one clear mode state for the app ([state], an enum of [stateType]), and only the
 * video cell whose key matches the one [setOwner] stores applies it. [setOwner] stores a key
 * from a context and a video, the way a press and hold does. The cells learn of a change from
 * the event [eventType] Lite posts through [bus] and [post], built by [eventInit] from the
 * event's name and the new state. [switchVideo] is the feed method that sets the state back to
 * closed with "switch_video", and [checkAt] is where it reads the state to decide.
 */
internal class LiteClearSwitchSite(
    val switchVideo: Method,
    val checkAt: Int,
    val state: FieldReference,
    val stateType: String,
    val onScreen: MethodReference,
    val setOwner: MethodReference,
    val bus: MethodReference,
    val eventType: String,
    val eventInit: MethodReference,
    val post: MethodReference,
)

private fun fail(why: String): Nothing = throw PatchException("$LITE_CLEAR_WHAT: $why")

private fun Instruction.string() = getReference<StringReference>()?.string

private fun Method.code(): List<Instruction> = implementation?.instructions?.toList() ?: emptyList()

private fun MethodReference.takes(vararg types: String) =
    parameterTypes.map(CharSequence::toString) == types.toList()

/** Finds [LiteClearSwitchSite] in Lite's classes, or fails the patch by name. */
internal fun planLiteClearSwitch(classDefOf: (String) -> ClassDef?): LiteClearSwitchSite {
    val feed = classDefOf(LITE_HOME_FEED) ?: fail("TikTok Lite's home feed fragment isn't there.")
    val switches = feed.methods.map(Method::readOnly).filter { method ->
        method.returnType == "V" && method.parameterTypes.map(CharSequence::toString) == listOf("Z") &&
            method.code().any { it.opcode == Opcode.CONST_STRING && it.string() == "switch_video" }
    }
    val switchVideo = switches.singleOrNull()
        ?: fail("expected one method of the home feed that ends clear mode for a new video, found ${switches.size}.")
    val code = switchVideo.code()
    val named = code.indexOfFirst { it.opcode == Opcode.CONST_STRING && it.string() == "switch_video" }
    val closeAt = (named + 1 until code.size).firstOrNull { code[it].opcode == Opcode.INVOKE_STATIC }
        ?: fail("the home feed no longer hands \"switch_video\" to a call.")
    val close = code[closeAt].getReference<MethodReference>()!!
    if (close.returnType != "V" || close.parameterTypes.size != 4 ||
        close.parameterTypes[1].toString() != "Ljava/lang/String;" ||
        close.parameterTypes[2].toString() != "Z" || close.parameterTypes[3].toString() != LITE_CLEAR_AWEME
    ) {
        fail("the call taking \"switch_video\" isn't clear mode's setter: $close")
    }
    val stateType = close.parameterTypes[0].toString()
    val checkAt = (0 until named).firstOrNull { index ->
        code[index].opcode == Opcode.SGET_OBJECT && code[index].getReference<FieldReference>()?.let {
            it.definingClass == close.definingClass && it.type == stateType
        } == true
    } ?: fail("the home feed no longer reads clear mode's state before ending it.")
    if (switchVideo.isBranchTarget(checkAt)) fail("something in the home feed lands on its read of clear mode's state.")
    val state = code[checkAt].getReference<FieldReference>()!!
    val onScreen = code.getOrNull(closeAt - 2)?.takeIf { it.opcode == Opcode.INVOKE_VIRTUAL }
        ?.getReference<MethodReference>()
        ?.takeIf { it.definingClass == LITE_HOME_FEED && it.returnType == LITE_CLEAR_AWEME && it.parameterTypes.isEmpty() }
        ?: fail("the video handed to clear mode's setter no longer comes from the feed's own getter.")

    val owner = classDefOf(close.definingClass) ?: fail("clear mode's class ${close.definingClass} isn't there.")
    val states = classDefOf(stateType) ?: fail("clear mode's state $stateType isn't there.")
    if (states.fields.none { it.name == "OPEN" && it.type == stateType && AccessFlags.STATIC.isSet(it.accessFlags) }) {
        fail("clear mode's state $stateType has no OPEN.")
    }
    val setters = owner.methods.filter { method ->
        AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType == "V" &&
            method.parameterTypes.map(CharSequence::toString) == listOf(LITE_CLEAR_CONTEXT, LITE_CLEAR_AWEME)
    }
    val setOwner = setters.singleOrNull()?.let(Method::readOnly)
        ?: fail("expected one call in ${owner.type} that stores which video clear mode is on, found ${setters.size}.")

    val setter = owner.methods.map(Method::readOnly).firstOrNull {
        it.name == close.name && it.parameterTypes.map(CharSequence::toString) == close.parameterTypes.map(CharSequence::toString)
    } ?: fail("clear mode's setter isn't in ${owner.type}.")
    val setterCode = setter.code()
    val event = setterCode.indexOfFirst { it.opcode == Opcode.CONST_STRING && it.string() == "clear_mode" }
    if (event < 2) fail("clear mode's setter no longer posts \"clear_mode\".")
    val bus = setterCode[event - 2].takeIf { it.opcode == Opcode.INVOKE_STATIC && setterCode[event - 1].opcode == Opcode.MOVE_RESULT_OBJECT }
        ?.getReference<MethodReference>()?.takeIf { it.parameterTypes.isEmpty() }
        ?: fail("the event bus clear mode's setter posts to isn't read just before \"clear_mode\".")
    val eventType = setterCode.getOrNull(event + 1)?.takeIf { it.opcode == Opcode.NEW_INSTANCE }
        ?.getReference<TypeReference>()?.type
        ?: fail("clear mode's setter no longer builds its event right after \"clear_mode\".")
    val eventInit = setterCode.getOrNull(event + 2)?.takeIf { it.opcode == Opcode.INVOKE_DIRECT }
        ?.getReference<MethodReference>()
        ?.takeIf { it.definingClass == eventType && it.name == "<init>" && it.takes("Ljava/lang/String;", "Ljava/lang/Object;") }
        ?: fail("clear mode's event isn't built from its name and the state.")
    val post = setterCode.getOrNull(event + 3)?.takeIf { it.opcode == Opcode.INVOKE_VIRTUAL }
        ?.getReference<MethodReference>()
        ?.takeIf { it.definingClass == bus.returnType && it.returnType == "V" && it.takes(eventType) }
        ?: fail("clear mode's event isn't posted to the bus right after it's built.")
    return LiteClearSwitchSite(switchVideo, checkAt, state, stateType, onScreen, setOwner, bus, eventType, eventInit, post)
}

/**
 * Before the home feed reads clear mode's state to end it: with the switch on, the feed showing
 * and clear mode open, the video the feed moved to becomes clear mode's video and gets Lite's own
 * "clear_mode" event with the state open, so its cell hides its controls as a press and hold
 * would make it. The state stays open, so Lite's tabs stay hidden and nothing is logged as a new
 * entry. Otherwise the feed carries on and ends clear mode as before. A destroyed or hidden feed
 * isn't resumed, so it still ends clear mode on its way out.
 */
internal fun MutableMethod.hookLiteClearSwitch(site: LiteClearSwitchSite) {
    requireLocals(LITE_CLEAR_WHAT, 3)
    val open = "${site.stateType}->OPEN:${site.stateType}"
    val setOwner = "${site.setOwner.definingClass}->${site.setOwner.name}($LITE_CLEAR_CONTEXT$LITE_CLEAR_AWEME)V"
    addInstructionsWithLabels(
        site.checkAt,
        """
            invoke-static {}, $LITE_CLEAR_EXTENSION->keepAcrossVideos()Z
            move-result v0
            if-eqz v0, :hush_clear_switch
            invoke-virtual {p0}, $LITE_CLEAR_FRAGMENT->isResumed()Z
            move-result v0
            if-eqz v0, :hush_clear_switch
            sget-object v0, ${site.state.definingClass}->${site.state.name}:${site.state.type}
            sget-object v1, $open
            if-ne v0, v1, :hush_clear_switch
            invoke-virtual {p0}, ${site.onScreen.definingClass}->${site.onScreen.name}()$LITE_CLEAR_AWEME
            move-result-object v0
            invoke-virtual {p0}, $LITE_CLEAR_FRAGMENT->getContext()$LITE_CLEAR_CONTEXT
            move-result-object v1
            invoke-static {v1, v0}, $setOwner
            new-instance v2, ${site.eventType}
            const-string v1, "clear_mode"
            sget-object v0, $open
            invoke-direct {v2, v1, v0}, ${site.eventType}-><init>(Ljava/lang/String;Ljava/lang/Object;)V
            invoke-static {}, ${site.bus.definingClass}->${site.bus.name}()${site.bus.returnType}
            move-result-object v0
            invoke-virtual {v0, v2}, ${site.post.definingClass}->${site.post.name}(${site.eventType})V
            return-void
        """,
        ExternalLabel("hush_clear_switch", getInstruction(site.checkAt)),
    )
}
