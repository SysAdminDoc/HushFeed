/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 * Follows hxreborn/hxreborn-tiktok-patches (GPL-3.0).
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.getReference
import app.morphe.util.indexOfFirstInstructionOrThrow
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EXTENSION_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/inbox/InboxControls;"
private const val ATOMIC_BOOLEAN_DESCRIPTOR = "Ljava/util/concurrent/atomic/AtomicBoolean;"

/**
 * Both containers keep a "collapsed" flag that decides whether the list stops at a few
 * rows behind a View all button. The flag's field is found through the method that logs
 * `expandNotification()` rather than by name, then every write of it is fed from the
 * setting while preserving the native flag when expansion is off.
 */
@Suppress("unused")
val expandActivityListPatch = bytecodePatch(
    name = "Expand activity list",
    description = "Shows the whole Activity and New followers lists in the Inbox, so you " +
        "don't have to tap View all. Starts off. Turn it on in Hushfeed settings > Inbox.",
) {
    category("Inbox")
    dependsOn(settingsPatch, sharedExtensionPatch)

    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, " +
                "Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableExpandActivityList()V",
        )

        // Older builds without this template still support expanding the list.
        ActivityTextViewFingerprint.methodOrNull?.let { getter ->
            val row = mutableClassDefBy(getter.definingClass)
            if (row.methods.sumOf { it.expandActivityText() } > 0) {
                SettingsStatusLoadFingerprint.method.addInstruction(
                    0,
                    "invoke-static {}, " +
                        "Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableFullActivityText()V",
                )
            }
        }

        val collapsedField = with(ExpandNotificationListFingerprint.method) {
            getInstruction<ReferenceInstruction>(indexOfFirstInstructionOrThrow(Opcode.IPUT_BOOLEAN))
                .reference as FieldReference
        }

        // The constructor sets the flag and onCreate sets it again, so both are rewritten.
        listOf(
            NotificationWidgetContainerConstructorFingerprint,
            NotificationWidgetContainerOnCreateFingerprint,
        ).forEach { fingerprint ->
            fingerprint.method.apply {
                val index = indexOfFirstInstructionOrThrow {
                    opcode == Opcode.IPUT_BOOLEAN && getReference<FieldReference>() == collapsedField
                }

                overrideCollapsedFlag(index, getInstruction<TwoRegisterInstruction>(index).registerA)
            }
        }

        // New followers keeps the same state in an AtomicBoolean built in its constructor.
        FollowerWidgetContainerConstructorFingerprint.method.apply {
            val index = indexOfFirstInstructionOrThrow {
                opcode == Opcode.INVOKE_DIRECT &&
                    getReference<MethodReference>()?.let { reference ->
                        reference.definingClass == ATOMIC_BOOLEAN_DESCRIPTOR &&
                            reference.name == "<init>" &&
                            reference.parameterTypes.map(CharSequence::toString) == listOf("Z")
                    } == true
            }

            overrideCollapsedFlag(index, getInstruction<FiveRegisterInstruction>(index).registerD)
        }
    }
}

private object ActivityTextViewFingerprint : Fingerprint(
    name = "getNotificationAllContentFromXml",
    parameters = emptyList(),
    returnType = "Lcom/bytedance/tux/input/TuxTextView;",
)

private const val SPANNABLE = "Landroid/text/SpannableStringBuilder;"
private const val TEXT_VIEW = "Landroid/widget/TextView;"
private const val BASE_NOTICE = "Lcom/ss/android/ugc/aweme/notice/repo/list/bean/BaseNotice;"

/**
 * The Activity row binds title and content either together or separately. Both formatters take
 * the line budget fourth. Leave the width, timestamp, spans and click handling to the originals.
 * Separate titles use TextView's own limit during measurement, reset at the end of each bind.
 */
internal fun MutableMethod.expandActivityText(): Int {
    val code = implementation?.instructions ?: return 0
    if (name == "onMeasure") return 0
    var bodies = 0
    for (index in code.indices.reversed()) {
        val insn = code[index]
        val target = insn.getReference<MethodReference>() ?: continue
        if (insn.opcode == Opcode.INVOKE_VIRTUAL && target.definingClass == TEXT_VIEW &&
            target.name == "setMaxLines" && target.parameterTypes == listOf("I")
        ) {
            val view = (insn as FiveRegisterInstruction).registerC
            addInstruction(index + 1, prepareTextView(view))
            continue
        }
        if (insn.opcode != Opcode.INVOKE_STATIC_RANGE) continue
        val args = target.parameterTypes.map(CharSequence::toString)
        val body = target.returnType == "V" && args.size == 7 &&
            args.take(5) == listOf(TEXT_VIEW, SPANNABLE, BASE_NOTICE, "I", "I")
        val title = target.returnType == SPANNABLE &&
            args == listOf(SPANNABLE, "Landroid/text/TextPaint;", "I", "I", "I", "I")
        if (!body && !title) continue
        val first = (insn as RegisterRangeInstruction).startRegister
        val lines = first + 3
        val prepare = if (body) prepareTextView(first) + "\n" else ""
        addInstructionsAtControlFlowLabel(
            index,
            prepare + "invoke-static/range {v$lines .. v$lines}, " +
                "$EXTENSION_CLASS_DESCRIPTOR->activityLineLimit(I)I\nmove-result v$lines",
        )
        if (body) bodies++
    }
    return bodies
}

private fun prepareTextView(register: Int) =
    "invoke-static/range {v$register .. v$register}, $EXTENSION_CLASS_DESCRIPTOR->prepareActivityText($TEXT_VIEW)V"

internal fun MutableMethod.overrideCollapsedFlag(index: Int, flagRegister: Int) {
    addInstructions(
        index,
        """
            invoke-static/range { v$flagRegister .. v$flagRegister }, $EXTENSION_CLASS_DESCRIPTOR->shouldCollapseActivityList(Z)Z
            move-result v$flagRegister
        """,
    )
}
