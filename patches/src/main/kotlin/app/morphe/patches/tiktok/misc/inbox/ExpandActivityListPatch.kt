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
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.misc.theme.declaredVersions
import app.morphe.util.getReference
import app.morphe.util.indexOfFirstInstructionOrThrow
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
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

        // The same switch lets the Inbox list's own rows wrap to a second line (#717).
        val rows = listOf(NoticeRowBindFingerprint, ActivityRowBindFingerprint).sumOf { fingerprint ->
            fingerprint.methodOrNull?.wrapRowPreviews() ?: 0
        }
        if (rows == 0) {
            val version = packageMetadata.versionName
            check(version !in declaredVersions()) {
                "Expand activity list: no Inbox row on $version sets its preview text where it did."
            }
            println("[Expand activity list] Left out the Inbox rows' second line on $version")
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

/** The bind of a notification row in the Inbox list: Activity, New followers, System notifications. */
internal object NoticeRowBindFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(ENTRANCE_POD),
    filters = listOf(fieldAccess(definingClass = ENTRANCE_UI, name = "contentStruct", opcode = Opcode.IGET_OBJECT)),
    custom = { method, _ -> method.implementation?.instructions?.previewTexts().orEmpty().isNotEmpty() },
)

/** The bind of the row accounts without the notification rows get, one Activity row for them all. */
internal object ActivityRowBindFingerprint : Fingerprint(
    returnType = "V",
    filters = listOf(fieldAccess(definingClass = ACTIVITY_POD, name = "newNoticeContent", opcode = Opcode.IGET_OBJECT)),
    custom = { method, _ ->
        method.parameterTypes.size == 1 &&
            method.implementation?.instructions?.previewTexts().orEmpty().isNotEmpty()
    },
)

private object ActivityTextViewFingerprint : Fingerprint(
    name = "getNotificationAllContentFromXml",
    parameters = emptyList(),
    returnType = "Lcom/bytedance/tux/input/TuxTextView;",
)

private const val SPANNABLE = "Landroid/text/SpannableStringBuilder;"
private const val TEXT_VIEW = "Landroid/widget/TextView;"
private const val ENTRANCE_POD = "Lcom/ss/android/ugc/aweme/inbox/widget/multi/InboxEntrancePod;"
private const val ENTRANCE_UI = "Lcom/ss/android/ugc/aweme/notice/repo/list/bean/InboxEntranceCellUIInfo;"
private const val ACTIVITY_POD = "Lcom/ss/android/ugc/aweme/inbox/widget/multi/ActivityPod;"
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

/**
 * Where an Inbox row hands its preview to the TextView. A notification row reads the cell's
 * contentStruct and then sets the text on one of two routes, both after that read and both on the
 * view one getter answers. The unread count's text comes later on a view of its own, which stays
 * on one line. The single Activity row passes the very text it read from the pod.
 */
internal fun Iterable<Instruction>.previewTexts(): List<Int> {
    val code = toList()
    val cell = code.indexOfFirst { it.reads(ENTRANCE_UI, "contentStruct") }
    val pod = code.indexOfFirst { it.reads(ACTIVITY_POD, "newNoticeContent") }
    if (cell < 0 && pod < 0) return emptyList()
    val text = if (pod < 0) null else (code[pod] as TwoRegisterInstruction).registerA
    val texts = code.indices.filter { index ->
        val call = code[index].getReference<MethodReference>()
        index > maxOf(cell, pod) && call != null && call.definingClass == TEXT_VIEW && call.name == "setText" &&
            call.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/CharSequence;") &&
            (code[index] as? FiveRegisterInstruction)?.let { text == null || it.registerD == text } == true
    }
    if (text != null) return texts
    val preview = texts.firstOrNull()?.let { code.viewGetter(it) } ?: return emptyList()
    return texts.filter { code.viewGetter(it) == preview }
}

/** The call that answered the view [index] sets text on. */
private fun List<Instruction>.viewGetter(index: Int): MethodReference? {
    val view = (this[index] as FiveRegisterInstruction).registerC
    val answer = (index - 1 downTo 1).firstOrNull {
        this[it].opcode == Opcode.MOVE_RESULT_OBJECT && (this[it] as OneRegisterInstruction).registerA == view
    } ?: return null
    return this[answer - 1].getReference<MethodReference>()
}

private fun Instruction.reads(owner: String, name: String) = opcode == Opcode.IGET_OBJECT &&
    getReference<FieldReference>()?.let { it.definingClass == owner && it.name == name } == true

/** Hands each preview's TextView over just before its text is set. Returns how many there were. */
internal fun MutableMethod.wrapRowPreviews(): Int {
    val texts = implementation!!.instructions.previewTexts()
    texts.asReversed().forEach { index ->
        val view = getInstruction<FiveRegisterInstruction>(index).registerC
        addInstructionsAtControlFlowLabel(
            index,
            "invoke-static/range {v$view .. v$view}, $EXTENSION_CLASS_DESCRIPTOR->prepareRowPreview($TEXT_VIEW)V",
        )
    }
    return texts.size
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
