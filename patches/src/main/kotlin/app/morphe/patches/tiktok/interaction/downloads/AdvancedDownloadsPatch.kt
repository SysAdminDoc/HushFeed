/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.patches.tiktok.interaction.downloads

import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.methodCall
import app.morphe.patcher.string
import app.morphe.util.addInstruction
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.findInstructionIndicesReversedOrThrow
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.interaction.blockauthor.blockAuthorPatch
import app.morphe.patches.tiktok.interaction.engagement.ProfileGridHolderBindFingerprint
import app.morphe.patches.tiktok.interaction.publishdate.RepostGridBindFingerprint
import app.morphe.patches.tiktok.interaction.engagement.profileGridCountPatch
import app.morphe.patches.tiktok.interaction.sharesheet.SHARE_SAVE_COVER
import app.morphe.patches.tiktok.interaction.sharesheet.SHARE_SAVE_EPISODES
import app.morphe.patches.tiktok.interaction.sharesheet.SHARE_SAVE_SOUND
import app.morphe.patches.tiktok.interaction.sharesheet.addOwnedShareAction
import app.morphe.patches.tiktok.interaction.sharesheet.ownedShareActionsPatch
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.theme.declaredVersions
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.getReference
import app.morphe.util.implementationOrPatchException
import app.morphe.util.numberOfParameterRegisters
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Field
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val VIDEO = "Lcom/ss/android/ugc/aweme/feed/model/Video;"
private const val URL = "Lcom/ss/android/ugc/aweme/base/model/UrlModel;"
private const val EXTENSION = "Lapp/morphe/extension/tiktok/download/"
private const val VIEW = "Landroid/view/View;"

/**
 * The captured receiver, which R8 puts in the listener's one Object field.
 *
 * <p>It is called `l0` on 46.2.3, 46.7.3 and 46.8.3, and that name was written into the injected
 * smali. The class holds exactly one Object field on all three, so it is read rather than named.
 */
/**
 * The one object the listener captured, whatever it is typed as. A merged listener group up to
 * 46.8.3 keeps it as `l0:Object` beside the `$t:I` that picks the body; the listener class of
 * its own that 46.9.3 leaves this one as keeps it as the assem's own type. The extension takes
 * an Object either way.
 */
private fun MutableClass.avatarCaptureField(): Field =
    fields.singleOrNull { !AccessFlags.STATIC.isSet(it.accessFlags) && it.type.startsWith("L") }
        ?: throw PatchException(
            "Advanced downloads: $type does not hold exactly one captured object.",
        )

internal fun MutableMethod.interceptProfileAvatarLongPress(capture: Field) {
    check(isAvatarLongPressShape(definingClass) && returnType == "V") {
        "Advanced downloads: unexpected avatar callback signature."
    }
    requireLocals("Advanced downloads", 1)
    check(implementationOrPatchException("Advanced downloads").registerCount <= 16) {
        "Advanced downloads: avatar callback registers no longer fit the native gesture hook."
    }
    // p0 is the listener whichever shape it has: the group instance handed to a static body, or
    // `this` on an ordinary onClick. p1 is the view in both.
    addInstructionsWithLabels(0, """
        iget-object v0, p0, ${capture.definingClass}->${capture.name}:${capture.type}
        invoke-static { v0, p1 }, ${EXTENSION}ProfileAvatarSaver;->onAvatarLongPress(Ljava/lang/Object;Landroid/view/View;)Z
        move-result v0
        if-eqz v0, :native_avatar_hold
        return-void
    """, ExternalLabel("native_avatar_hold", getInstruction(0)))
}

private object DownloadAddressFingerprint : Fingerprint(
    definingClass = VIDEO, name = "getDownloadAddr", parameters = emptyList(), returnType = URL,
)
private object CleanDownloadAddressFingerprint : Fingerprint(
    definingClass = VIDEO, name = "getDownloadNoWatermarkAddr", parameters = emptyList(), returnType = URL,
)
/**
 * Legacy profile fetch. Modern avatar gestures resolve the user from their own component.
 */
private object ProfileUserResponseFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/profile/UserResponse;",
    name = "getUser",
    parameters = emptyList(),
    returnType = "Lcom/ss/android/ugc/aweme/profile/model/User;",
)

/**
 * Older header insertion callback. Modern avatar gestures have separate native listeners below.
 */
private object ProfileAvatarBindFingerprint : Fingerprint(
    definingClass = "/ProfileHeaderAvatarBaseComponent;",
    parameters = listOf("I", "Landroid/view/View;", "Ljava/lang/String;"),
    returnType = "V",
    // p2 is the View only on an instance method; on a static one it would be the String.
    custom = { method, _ -> method.accessFlags and AccessFlags.STATIC.value == 0 },
)

/**
 * The listener body, whichever way R8 shaped it. Up to 46.8.3 the click listeners of one
 * screen are merged into a group class and each body is a static `(group, View)V` taking its
 * own instance first; 46.9.3 leaves the own-profile one as an ordinary `onClick(View)V` on a
 * class of its own while the other-profile one stays in a group. Both read the captured assem
 * out of `p0` and take the view as `p1`, which is all the hook asks of them.
 */
private fun Method.isAvatarLongPressShape(owner: String): Boolean {
    val parameters = parameterTypes.map(CharSequence::toString)
    return if (AccessFlags.STATIC.isSet(accessFlags)) parameters == listOf(owner, VIEW)
    else parameters == listOf(VIEW)
}

private fun Method.containsString(value: String) =
    implementation?.instructions?.any {
        it.getReference<StringReference>()?.string?.contains(value) == true
    } == true

private const val AVATAR = "Lcom/ss/android/ugc/profile/business/avatar/"

/**
 * 48.3.3 and 48.4.2 pass the actual image preview to a zero-argument lambda. The View needed for the
 * save menu still belongs to the outer long-press listener. Match its receiver and the call
 * that schedules the preview. The ordinary tap and the social avatar have different actions.
 * 48.3.3's listener is a merged group that casts its Object capture to the assem; 48.4.2 gives it a
 * class of its own (`LX/0NaA;`) whose field is typed as the assem, so either names the component.
 */
internal class AvatarHoldFingerprint(component: String) : Fingerprint(
    returnType = "V",
    strings = listOf("long_press"),
    custom = { method, classDef ->
        val code = method.implementation?.instructions
        method.isAvatarLongPressShape(classDef.type) && code != null &&
            code.any {
                (it.opcode == Opcode.CHECK_CAST && it.getReference<TypeReference>()?.type == AVATAR + component) ||
                    (it.opcode == Opcode.IGET_OBJECT && it.getReference<FieldReference>()?.type == AVATAR + component)
            } &&
            code.any {
                val call = it.getReference<MethodReference>()
                call?.definingClass == AVATAR + "ProfileAvatarAssem;" && call.returnType == "V" &&
                    call.parameterTypes.singleOrNull()?.toString() == "Lkotlin/jvm/functions/Function0;"
            }
    },
)

internal val ownProfileAvatarHold = AvatarHoldFingerprint("MyProfileAvatarAssem;")
internal val otherProfileAvatarHold = AvatarHoldFingerprint("OtherProfileAvatarAssem;")

private const val AWEME = "Lcom/ss/android/ugc/aweme/feed/model/Aweme;"
private const val STORY_PLAY_AREA = "/StoryImmersivePlayAreaComponent;"

/** The story's own view, which is what a press and hold lands on. */
private object StoryPlayAreaViewFingerprint : Fingerprint(
    definingClass = STORY_PLAY_AREA,
    name = "onViewCreated",
    parameters = listOf("Landroid/view/View;"),
    returnType = "V",
)

/**
 * The play area is handed a story and the position it belongs to. Two methods take that shape,
 * both obfuscated, and both are hooked. The component is passed along with the story because the
 * viewer binds the pages either side of the one on screen: without knowing which play area was
 * told, a press would save whichever story was bound last.
 */
private object StoryPlayAreaBindFingerprint : Fingerprint(
    definingClass = STORY_PLAY_AREA,
    parameters = listOf("I", AWEME),
    returnType = "V",
    custom = { method, _ -> method.accessFlags and AccessFlags.STATIC.value == 0 },
)

/** The two concrete page bind methods named by [StoryPlayAreaBindFingerprint]'s contract. */
internal fun requireStoryBindMethods(matches: Iterable<MutableMethod>): List<MutableMethod> {
    val signatureMatches = matches.toList()
    if (signatureMatches.size != 2) {
        throw PatchException(
            "Advanced downloads: expected exactly two StoryImmersivePlayAreaComponent bind " +
                "methods taking (Int, Aweme), found ${signatureMatches.size}.",
        )
    }
    val bodyless = signatureMatches.filter { it.implementation == null }
    if (bodyless.isNotEmpty()) {
        throw PatchException(
            "Advanced downloads: ${bodyless.size} of the two story bind methods has no " +
                "implementation to hook.",
        )
    }
    return signatureMatches
}

private object StartDownloadFingerprint : Fingerprint(
    strings = listOf("download_method", "download_action"),
    parameters = listOf("Lcom/ss/android/ugc/aweme/feed/model/Aweme;", "Landroid/content/Context;", "I", "Ljava/lang/String;", "Z", "Lcom/ss/android/ugc/aweme/sharer/model/SharePackage;"),
    returnType = "V",
)

private const val STRING = "Ljava/lang/String;"
private const val SET = "Ljava/util/Set;"
private const val FUNCTION1 = "Lkotlin/jvm/functions/Function1;"

/**
 * TikTok's photo save job: static, void, (its own class, String, String, ?, Aweme, the Set of
 * photo indices asked for, ?, the live-video flag, Function1, the default-arguments mask).
 *
 * <p>On 47.0.3 a photo post's Download never reaches [StartDownloadFingerprint]. It is its own
 * share action (`save_photo`), and every way it saves runs this job: "Download image" in the
 * sheet it asks with (`setOf(0)`), a single photo saved without asking, the photos picked in
 * TikTok's selection sheet, and a TikTok Now save; "Download video" on a live photo comes
 * through with the flag set. It is `X.0CYc.LJIIJJI` on 47.0.3 and one method of this shape on
 * each of the five fixtures, always named LJIIJJI; only 46.2.3's lacks the "initializeJob"
 * log strings, so the shape is the anchor.
 */
internal fun Method.isPhotoSaveJob(classDef: ClassDef): Boolean {
    if (accessFlags and AccessFlags.STATIC.value == 0 || returnType != "V") return false
    val types = parameterTypes.map { it.toString() }
    return types.size == 10 && types[0] == classDef.type && types[1] == STRING && types[2] == STRING &&
        types[4] == AWEME && types[5] == SET && types[7] == "Z" && types[8] == FUNCTION1 && types[9] == "I"
}

private object PhotoSaveJobFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L", STRING, STRING, "L", AWEME, SET, "L", "Z", FUNCTION1, "I"),
    // The job reads the post's id. The call narrows the search to classes that make it.
    filters = listOf(methodCall(definingClass = AWEME, name = "getAid")),
    custom = { method, classDef -> method.isPhotoSaveJob(classDef) },
)

/**
 * Hands the photo save job everything it was given, so the extension can hold it for the
 * already-saved check and start it again unchanged (#197). The live-video flag goes over as an
 * int, since a hook never takes a boolean.
 */
internal fun MutableMethod.interceptPhotoSaveJob() {
    check(implementation != null && numberOfParameterRegisters == 10) {
        "Advanced downloads: the photo save job no longer takes ten single-register arguments."
    }
    requireLocals("Advanced downloads", 1)
    addInstructionsWithLabels(0, """
        invoke-static/range { p0 .. p9 }, ${EXTENSION}OriginalPhotos;->startPhotoJob(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;Ljava/util/Set;Ljava/lang/Object;ILjava/lang/Object;I)Z
        move-result v0
        if-eqz v0, :original
        return-void
    """, ExternalLabel("original", getInstruction(0)))
}

private const val OBJECT = "Ljava/lang/Object;"

/**
 * The coroutine that copies a photo save's files to the gallery. On Android 10 and later it
 * returns the content Uris that landed (null before that), and the post it belongs to is still
 * the job's static one when it does.
 */
internal fun Method.isPhotoGalleryCopy(): Boolean =
    name == "invokeSuspend" && returnType == OBJECT &&
        parameterTypes.map(CharSequence::toString) == listOf(OBJECT) &&
        containsString(".copyMultiPhotoToGallery")

internal object PhotoGalleryCopyFingerprint : Fingerprint(
    name = "invokeSuspend",
    returnType = OBJECT,
    parameters = listOf(OBJECT),
    filters = listOf(string(".copyMultiPhotoToGallery", StringComparisonType.CONTAINS)),
    custom = { method, _ -> method.isPhotoGalleryCopy() },
)

/**
 * Reports what the gallery copy hands back, right before each return. The copy itself goes over
 * first: TikTok runs the same copy for a DM's or a share's photos, and only the job's own is
 * handed the job's static map.
 */
internal fun MutableMethod.recordPhotoGalleryCopy() {
    check(isPhotoGalleryCopy()) { "Advanced downloads: unexpected gallery copy signature or markers." }
    findInstructionIndicesReversedOrThrow { opcode == Opcode.RETURN_OBJECT }.forEach { index ->
        val landed = getInstruction<OneRegisterInstruction>(index).registerA
        addInstructionsAtControlFlowLabel(
            index,
            """
                invoke-static/range { p0 .. p0 }, ${EXTENSION}NativePhotoSaves;->copyEnding(Ljava/lang/Object;)V
                invoke-static/range { v$landed .. v$landed }, ${EXTENSION}NativePhotoSaves;->copied(Ljava/lang/Object;)V
            """,
        )
    }
}

private val PHOTO_VIDEO_CONVERSION_STRINGS = listOf(
    "photo_mode_save_image_as_video", "photo_mode_save_live_photo_as_video", "saveImageAsVideo start aid=",
)

/** The conversion job, separate from the image picker and generic video download. */
internal fun Method.isPhotoVideoConversion(): Boolean =
    AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" &&
        parameterTypes.map(CharSequence::toString) == listOf(AWEME, STRING, FUNCTION1) &&
        PHOTO_VIDEO_CONVERSION_STRINGS.all { containsString(it) }

internal object PhotoVideoConversionFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(AWEME, STRING, FUNCTION1),
    strings = PHOTO_VIDEO_CONVERSION_STRINGS,
    custom = { method, _ -> method.isPhotoVideoConversion() },
)

internal fun MutableMethod.interceptPhotoVideoConversion() {
    check(isPhotoVideoConversion()) { "Advanced downloads: unexpected photo conversion signature or markers." }
    requireLocals("Advanced downloads", 1)
    // Before the native method-id frame and busy/progress state. The native Function1
    // accepts an MP4 path, so it is not passed to an image job and never gets a fake result.
    addInstructionsWithLabels(0, """
        invoke-static/range { p0 .. p0 }, ${EXTENSION}OriginalPhotos;->startImageAsVideo(Ljava/lang/Object;)Z
        move-result v0
        if-eqz v0, :native_photo_conversion
        return-void
    """, ExternalLabel("native_photo_conversion", getInstruction(0)))
}

@Suppress("unused")
val advancedDownloadsPatch = bytecodePatch(
    name = "Advanced downloads",
    description = "Adds more ways to save: pick the video quality, save full-size photos, the " +
        "sound on its own or a photo post as one video, hold a profile picture or story to save " +
        "it, save a story, a video's cover or a mini drama's episodes from the share sheet, put " +
        "a save button on the video, and pick videos on a profile grid to save in one run (or " +
        "delete your own picked posts). A video already on the phone saves with no connection. " +
        "Starts off. Turn it on in " +
        "Hushfeed settings > Downloads. The save button's switch is in Feed screen > Buttons " +
        "on videos.",
) {
    category("Downloads")
    compatibleWith(*AppCompatibilities.tiktok())
    // The grid cell's count, for the check mark on videos saved here. The native Report carrier,
    // for the share sheet's Save cover (#146). The on-video controls, for the save button (#299).
    dependsOn(settingsPatch, sharedExtensionPatch, profileGridCountPatch, ownedShareActionsPatch, blockAuthorPatch)
    execute {
        listOf(DownloadAddressFingerprint, CleanDownloadAddressFingerprint).forEach { fingerprint ->
            fingerprint.method.apply {
                requireLocals("Advanced downloads", 1)
                addInstructionsWithLabels(0, """
                    invoke-static/range { p0 .. p0 }, ${EXTENSION}QualitySelector;->download(Ljava/lang/Object;)$URL
                    move-result-object v0
                    if-eqz v0, :original
                    return-object v0
                """, ExternalLabel("original", getInstruction(0)))
            }
        }
        StartDownloadFingerprint.method.apply {
            requireLocals("Advanced downloads", 1)
            addInstructionsWithLabels(0, """
                invoke-static/range { p1 .. p2 }, ${EXTENSION}OriginalPhotos;->start(Ljava/lang/Object;Landroid/content/Context;)Z
                move-result v0
                if-eqz v0, :original
                return-void
            """, ExternalLabel("original", getInstruction(0)))
        }
        // A photo post's own saves, which the start above never sees on 47.0.3. The job is
        // handed the post (p4), the photos asked for (p5) and the live-video flag (p7); the
        // extension keeps a live photo's video and anything it can't take TikTok's, and with
        // the already-saved check on it checks and records those too (#197).
        PhotoSaveJobFingerprint.method.interceptPhotoSaveJob()
        // Only the record needs the gallery copy, so a build where it moved keeps the rest.
        val galleryCopy = if (packageMetadata.versionName in declaredVersions()) {
            PhotoGalleryCopyFingerprint.method
        } else {
            PhotoGalleryCopyFingerprint.methodOrNull
        }
        galleryCopy?.recordPhotoGalleryCopy()
        // With no connection, the menus' Download goes ahead for a video the phone holds whole,
        // which the save above then copies from TikTok's player cache (#647). It passes two
        // checks: the menu's question to the action, then the download's own question to the
        // phone. Only that needs them, so a build where either moved keeps the rest.
        val declared = packageMetadata.versionName in declaredVersions()
        val shareActionRun = if (declared) ShareActionRunFingerprint.method else ShareActionRunFingerprint.methodOrNull
        shareActionRun?.askPlayerCacheBeforeTheNetwork()
        val downloadCheck = if (declared) DownloadCheckFingerprint.method else DownloadCheckFingerprint.methodOrNull
        downloadCheck?.countAHeldVideoAsOnline()
        PhotoVideoConversionFingerprint.method.interceptPhotoVideoConversion()
        ProfileUserResponseFingerprint.method.addInstruction(
            0,
            "invoke-static/range { p0 .. p0 }, ${EXTENSION}ProfileAvatarSaver;->" +
                "recordProfileResponse(Ljava/lang/Object;)V",
        )
        ProfileAvatarBindFingerprint.method.addInstruction(
            0,
            "invoke-static/range { p2 .. p2 }, ${EXTENSION}ProfileAvatarSaver;->" +
                "attachAvatar(Landroid/view/View;)V",
        )
        val avatarHandlers = listOf(
            ownProfileAvatarHold,
            otherProfileAvatarHold,
        ).map { it.method }
        val firstAvatarHandler = avatarHandlers.firstOrNull()
            ?: throw PatchException("Advanced downloads: no profile avatar hold handler resolved.")
        // The two gestures cannot share a listener body.
        if (avatarHandlers.distinctBy { "${it.definingClass}->${it.name}" }.size != avatarHandlers.size) {
            throw PatchException(
                "Advanced downloads: both profile avatar handlers resolved to " +
                    "${firstAvatarHandler.definingClass}->${firstAvatarHandler.name}.",
            )
        }
        avatarHandlers.forEach { handler ->
            handler.interceptProfileAvatarLongPress(
                mutableClassDefBy(handler.definingClass).avatarCaptureField(),
            )
        }

        StoryPlayAreaViewFingerprint.method.addInstruction(
            0,
            "invoke-static/range { p0 .. p1 }, ${EXTENSION}StoryDownloads;->" +
                "attachPlayArea(Ljava/lang/Object;Landroid/view/View;)V",
        )
        requireStoryBindMethods(StoryPlayAreaBindFingerprint.matchAll().map { it.method })
            .forEach { method ->
                method.addInstruction(
                    0,
                    "invoke-static/range { p0 .. p2 }, ${EXTENSION}StoryDownloads;->" +
                        "recordStory(Ljava/lang/Object;ILjava/lang/Object;)V",
                )
            }

        holdStoryReleaseForPicker(resolveStoryLongPressTimer().interceptStoryLongPress())
        hookStoryShareSave()
        addOwnedShareAction(SHARE_SAVE_COVER)
        // Save sound, just the video's sound, right after Save cover in the same row (#562).
        addOwnedShareAction(SHARE_SAVE_SOUND)
        // Save episodes on a short drama episode's share sheet: a checklist of the drama (#444).
        addOwnedShareAction(SHARE_SAVE_EPISODES)
        // The grid cell holder's bind, which the count hook above already found, for picking
        // several posts on a profile, Liked or Favorites grid and saving them in one run (#27).
        ProfileGridHolderBindFingerprint.method.hookGridPick { classDefByOrNull(it)?.superclass }
        // A Favorites collection folder draws its posts with a holder of its own.
        CollectionGridHolderBindFingerprint.method.hookGridPickFromField { classDefByOrNull(it)?.superclass }
        // So does the Reposts tab.
        val repost = if (declared) RepostGridBindFingerprint.method else RepostGridBindFingerprint.methodOrNull
        repost?.hookRepostPick { classDefByOrNull(it)?.superclass }
        val playlist = if (declared) PlaylistRowFingerprint.method else PlaylistRowFingerprint.methodOrNull
        playlist?.hookPlaylistPick { classDefByOrNull(it)?.superclass }
        // A mini drama's own episode list: holding a square there picks episodes to save (#463).
        val square = if (declared) EpisodeSquareBindFingerprint.method else EpisodeSquareBindFingerprint.methodOrNull
        square?.hookEpisodeSquare({ classDefByOrNull(it)?.superclass }) { classDefByOrNull(it) }
        // Export on someone's Followers and Following lists, read from the rows TikTok loaded (#549).
        hookFollowListExport()

        SettingsStatusLoadFingerprint.method.addInstruction(0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableAdvancedDownloads()V")
    }
}
