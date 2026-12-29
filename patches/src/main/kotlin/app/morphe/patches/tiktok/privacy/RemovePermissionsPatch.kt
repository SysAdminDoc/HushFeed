/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.privacy

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import app.morphe.patcher.patch.stringOption
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.interaction.backgroundplay.LITE_BACKGROUND_PLAY_PERMISSIONS
import app.morphe.patches.tiktok.interaction.live.SCREEN_RECORD_PERMISSIONS
import app.morphe.patches.tiktok.misc.diagnostics.BUILD_DETAILS_ASSET
import app.morphe.patches.tiktok.misc.diagnostics.BuildDetails
import app.morphe.patches.tiktok.misc.diagnostics.buildDetailsPatch
import app.morphe.patches.tiktok.misc.inbox.AUTO_STREAK_PERMISSIONS
import app.morphe.util.releaseResourceTable
import org.w3c.dom.Document
import org.w3c.dom.Element

/** The manifest elements that ask Android for a permission, on any API level. */
private val PERMISSION_TAGS = listOf("uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m")

/** The prefix a short name like READ_CONTACTS stands for. */
private const val ANDROID_PERMISSION = "android.permission."

/** Without it TikTok can't load a single video, so the list can't take it away. */
private const val INTERNET = "android.permission.INTERNET"

/**
 * What Hushfeed's own patches add to the manifest when a build lacks it. The patches run in no
 * set order, so taking one out could undo what another just added; the list refuses them instead.
 */
internal val HUSHFEED_PERMISSIONS: Set<String> =
    (LITE_BACKGROUND_PLAY_PERMISSIONS + SCREEN_RECORD_PERMISSIONS + AUTO_STREAK_PERMISSIONS.keys).toSet()

/**
 * Only the manifest is read and written, and the resource table is let go of before the patch
 * ends. Measured 2026-12-28 on TikTok 48.4.2 with the desktop CLI 2.9.0 and nothing else picked,
 * it finished under a 384 MB heap (474 MB at its fullest under 512 MB), while Disable screen
 * capture detection alone hadn't finished under 512 MB after six minutes. So it adds nothing to
 * the memory a usual selection already needs, unlike the 768 MB AntiRecordingPatch.kt recorded
 * in 2026-09 for taking a permission out on an older patcher.
 */
@Suppress("unused")
val removePermissionsPatch = patch(
    name = "Remove chosen permissions",
    description = "Takes the permissions you list, like READ_CONTACTS or ACCESS_FINE_LOCATION, " +
        "out of TikTok, so Android never asks you for them or grants them. Type them in this " +
        "patch's options, separated by commas. INTERNET and the ones Hushfeed's own patches add " +
        "can't be taken out. It needs little memory to patch: on its own it fits in 384 MB. " +
        "TikTok can close when it reaches for one you took away.",
    default = false,
) {
    category("Privacy")
    compatibleWith(*AppCompatibilities.tiktokAndLite())
    dependsOn(buildDetailsPatch)
    val permissions by stringOption(
        key = "permissions",
        default = "",
        title = "Permissions",
        description = "Permission names separated by commas. A short name like READ_CONTACTS " +
            "means android.permission.READ_CONTACTS.",
        required = true,
    )

    execute {
        // Checked before the manifest is opened, so a refused list changes nothing.
        val wanted = chosenPermissions(permissions)
        document("AndroidManifest.xml").use { xml -> removePermissions(xml, wanted) }
        BuildDetails.applied(resourceFile(BUILD_DETAILS_ASSET), "removePermissions")
        releaseResourceTable()
    }
}

/** The full permission names the option lists, in its order, or a refusal that says what to change. */
internal fun chosenPermissions(raw: String?): List<String> {
    val names = raw.orEmpty().split(',', ';', ' ', '\n', '\t')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { if ('.' in it) it else ANDROID_PERMISSION + it.uppercase() }
        .distinct()
    if (names.isEmpty()) {
        throw PatchException("Remove chosen permissions: type the permissions to take out in this patch's options.")
    }
    if (INTERNET in names) {
        throw PatchException("Remove chosen permissions: TikTok can't load anything without INTERNET, so take it off the list.")
    }
    val needed = names.filter { it in HUSHFEED_PERMISSIONS }
    if (needed.isNotEmpty()) {
        throw PatchException(
            "Remove chosen permissions: Hushfeed's own patches add ${needed.joinToString()}, so take " +
                (if (needed.size == 1) "it" else "them") + " off the list.",
        )
    }
    return names
}

/**
 * Takes every element asking for one of [names] out of [manifest] and returns the names it found.
 * A list that matches nothing TikTok asks for is refused, since that's a typo far more often than
 * a choice.
 */
internal fun removePermissions(manifest: Document, names: List<String>): List<String> {
    val asked = PERMISSION_TAGS.flatMap { tag ->
        val found = manifest.getElementsByTagName(tag)
        (0 until found.length).mapNotNull { found.item(it) as? Element }
    }
    val removed = asked.filter { it.getAttribute("android:name") in names }
    if (removed.isEmpty()) {
        throw PatchException("Remove chosen permissions: TikTok doesn't ask for any of ${names.joinToString()}. Check the spelling.")
    }
    for (element in removed) element.parentNode.removeChild(element)
    return names.filter { name -> removed.any { it.getAttribute("android:name") == name } }
}
