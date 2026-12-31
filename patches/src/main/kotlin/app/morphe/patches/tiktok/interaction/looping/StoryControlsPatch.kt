/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.looping

import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.findMutableMethodOf
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val EXTENSION = "Lapp/morphe/extension/tiktok/interaction/StoryControls;"

/** The story pager, a real class name on every declared build. */
internal const val STORY_PAGER =
    "Lcom/ss/android/ugc/aweme/story/feed/common/collection/component/StoryCollectionViewPagerComponent;"

/** The constants of the pager's play mode enum, real names on every declared build. */
internal val STORY_PLAY_MODE_CONSTANTS = setOf(
    "AUTO_PLAY_NEXT_USER",
    "LOOP_CURRENT_USER",
    "LOOP_CURRENT_VIDEO",
    "LOOP_LAST_VIDEO_AFTER_ONE_USER_FINISH",
    "QUIT_AFTER_FINISH",
)

/** True when the class is the play mode enum: an enum that declares every constant above. */
internal fun isStoryPlayModeEnum(classDef: ClassDef): Boolean {
    if (classDef.superclass != "Ljava/lang/Enum;") return false
    val names = classDef.staticFields.map { it.name }.toSet()
    return names.containsAll(STORY_PLAY_MODE_CONSTANTS)
}

/** The like button on someone else's story, a real class name on every declared build. */
internal const val STORY_LIKE_BUTTON =
    "Lcom/ss/android/ugc/aweme/story/feed/immersive/digg/ImmersiveStoryDiggAssem;"

/**
 * The story like button's bind: its one instance method that takes the item as an Object and
 * returns nothing. The item check beside it returns a boolean and is a bridge.
 */
internal object StoryLikeBindFingerprint : Fingerprint(
    definingClass = STORY_LIKE_BUTTON,
    returnType = "V",
    parameters = listOf("Ljava/lang/Object;"),
    custom = { method, _ ->
        !AccessFlags.STATIC.isSet(method.accessFlags) &&
            !AccessFlags.BRIDGE.isSet(method.accessFlags) &&
            !AccessFlags.SYNTHETIC.isSet(method.accessFlags)
    },
)

private const val STORY_CLEAR_DISPLAY =
    "Lapp/morphe/extension/tiktok/interaction/StoryClearDisplay;"

private const val STORY_CELL = "Lcom/ss/android/ugc/aweme/story/feed/immersive/component"

/**
 * The parts a story cell lays over the story, each a component whose onViewCreated is handed its
 * own part of the cell: the top area with the progress bars, the name and Close, the middle, the
 * row above the reply box and the bottom bar. One cell holds a person's video and photo stories.
 */
internal val STORY_OVERLAYS = listOf(
    "$STORY_CELL/toparea/StoryImmersiveTopAreaComponent;",
    "$STORY_CELL/StoryImmersiveLeftAreaComponent;",
    "$STORY_CELL/StoryImmersiveBottomAreaComponent;",
    "$STORY_CELL/StoryBottomBarContainerComponent;",
)

/** The shades behind the top and the bottom: its onViewCreated finds both and keeps them in fields. */
internal const val STORY_SHADES = "$STORY_CELL/StoryImmersiveGradualComponent;"

/** The message box in the bottom bar, a slot component handed the box it made. */
internal const val STORY_REPLY_BOX =
    "Lcom/ss/android/ugc/aweme/story/feed/immersive/dm/StoryQuickDMBottomBarAssem;"

/** A component's onViewCreated(View), its own and not one it inherits. */
internal fun ClassDef.viewCreated() = methods.singleOrNull {
    it.name == "onViewCreated" && it.returnType == "V" &&
        it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/view/View;") &&
        !AccessFlags.STATIC.isSet(it.accessFlags) && it.implementation != null
}

/** Where a method keeps a view it found in one of its class's own View fields. */
internal fun ClassDef.viewsKept(
    instructions: Iterable<com.android.tools.smali.dexlib2.iface.instruction.Instruction>,
): List<Int> = instructions.mapIndexedNotNull { index, instruction ->
    val field = (instruction as? ReferenceInstruction)?.reference as? FieldReference
    if (instruction.opcode == Opcode.IPUT_OBJECT && field?.definingClass == type &&
        field.type == "Landroid/view/View;"
    ) index else null
}

private object StoryPlayModeEnumFingerprint : Fingerprint(
    filters = listOf(
        fieldAccess(name = "LOOP_LAST_VIDEO_AFTER_ONE_USER_FINISH"),
    ),
    custom = { _, classDef -> isStoryPlayModeEnum(classDef) },
)

/** The pager's play-completed callback: it takes the player's id string and returns nothing. */
internal fun ClassDef.playCompletedMethod() =
    methods.singleOrNull {
        it.name == "onPlayCompleted" && it.returnType == "V" &&
            it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;") &&
            !AccessFlags.STATIC.isSet(it.accessFlags)
    }

/** Indexes in a method's instructions that read an instance field of the enum's type. */
internal fun Iterable<com.android.tools.smali.dexlib2.iface.instruction.Instruction>.playModeReads(
    enumType: String,
): List<Int> = mapIndexedNotNull { index, instruction ->
    val field = (instruction as? ReferenceInstruction)?.reference as? FieldReference
    if (instruction.opcode == Opcode.IGET_OBJECT && field?.type == enumType) index else null
}

@Suppress("unused")
val storyControlsPatch = bytecodePatch(
    name = "Story controls",
    description = "Lets a story replay when it ends instead of moving on and keeps a photo " +
        "story on screen until you tap or swipe. It can also show the like count under the like " +
        "button on someone else's story. Starts off. Turn it on in Hushfeed settings > Playback.",
    default = true,
) {
    category("Playback")
    dependsOn(settingsPatch, sharedExtensionPatch)
    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableStoryControls()V",
        )

        val pager = classDefByOrNull(STORY_PAGER)
            ?: throw PatchException("Story controls: no $STORY_PAGER.")
        val enumType = findPlayModeEnum()
        val mutablePager = mutableClassDefBy(pager)

        // Loop a story: every place the pager reads its play mode gets the switch's answer.
        var reads = 0
        for (method in mutablePager.methods.toList()) {
            val indexes = method.implementation?.instructions?.playModeReads(enumType).orEmpty()
            for (index in indexes.asReversed()) {
                val register = method.getInstruction<OneRegisterInstruction>(index).registerA
                if (register > 15) {
                    throw PatchException("Story controls: the play mode register v$register does not fit the hook.")
                }
                method.addInstructions(
                    index + 1,
                    """
                        invoke-static {v$register}, $EXTENSION->playMode(Ljava/lang/Enum;)Ljava/lang/Enum;
                        move-result-object v$register
                        check-cast v$register, $enumType
                    """,
                )
                reads++
            }
        }
        if (reads == 0) throw PatchException("Story controls: the story pager no longer reads its play mode.")

        // Hold a photo story: the play-completed callback is what moves a story on by itself.
        val completed = pager.playCompletedMethod()
            ?: throw PatchException("Story controls: the story pager has no onPlayCompleted(String).")
        val hook: MutableMethod = mutablePager.findMutableMethodOf(completed)
        val registers = hook.implementation!!.registerCount
        if (registers < 3) {
            throw PatchException(
                "Story controls: onPlayCompleted has $registers registers, none free below its parameters.",
            )
        }
        hook.addInstructionsWithLabels(
            0,
            """
                invoke-static {p0}, $EXTENSION->holdPhotoStory(Ljava/lang/Object;)Z
                move-result v0
                if-eqz v0, :morphe_story_native
                return-void
            """,
            ExternalLabel("morphe_story_native", hook.getInstruction(0)),
        )

        // Show likes on stories (#586): the like button's bind hands over the story's params.
        StoryLikeBindFingerprint.method.addInstruction(
            0,
            "invoke-static/range { p0 .. p1 }, " +
                "Lapp/morphe/extension/tiktok/interaction/StoryLikeCount;->onBound(Ljava/lang/Object;Ljava/lang/Object;)V",
        )

        // Clear display for stories (#836) and Hide the reply box on stories (#732).
        STORY_OVERLAYS.forEach { type ->
            storyComponent(type).addInstruction(
                0,
                "invoke-static/range { p1 .. p1 }, $STORY_CLEAR_DISPLAY->onOverlay(Landroid/view/View;)V",
            )
        }
        storyComponent(STORY_REPLY_BOX).addInstruction(
            0,
            "invoke-static/range { p1 .. p1 }, $STORY_CLEAR_DISPLAY->onReplyBox(Landroid/view/View;)V",
        )
        val shades = storyComponent(STORY_SHADES)
        val kept = classDefByOrNull(STORY_SHADES)!!.viewsKept(shades.implementation!!.instructions)
        if (kept.isEmpty()) throw PatchException("Story controls: $STORY_SHADES keeps no shade.")
        kept.asReversed().forEach { index ->
            val register = shades.getInstruction<TwoRegisterInstruction>(index).registerA
            shades.addInstruction(
                index + 1,
                "invoke-static/range { v$register .. v$register }, $STORY_CLEAR_DISPLAY->onOverlay(Landroid/view/View;)V",
            )
        }
    }
}

/** A story component's onViewCreated, open for a hook. */
private fun storyComponent(type: String): MutableMethod {
    val component = classDefByOrNull(type) ?: throw PatchException("Story controls: no $type.")
    val created = component.viewCreated()
        ?: throw PatchException("Story controls: $type has no onViewCreated(View) of its own.")
    return mutableClassDefBy(component).findMutableMethodOf(created)
}

private fun findPlayModeEnum(): String {
    val found = StoryPlayModeEnumFingerprint.matchAll()
        .map { it.originalClassDef.type }
        .distinct()
    if (found.size != 1) {
        throw PatchException("Story controls: expected one story play mode enum, found ${found.size}.")
    }
    return found.single()
}
