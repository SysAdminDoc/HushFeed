/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.diagnostics

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.patch.patch
import app.morphe.patches.tiktok.feedfilter.LITE_FEED_ITEM_LIST_CLASS
import app.morphe.patches.tiktok.feedfilter.LITE_OPENED_LIST_BUILDERS
import app.morphe.patches.tiktok.misc.inbox.TOKEN_RESULT
import app.morphe.patches.tiktok.misc.settings.isTikTokLite
import com.android.tools.smali.dexlib2.iface.ClassDef

/**
 * Obfuscated methods that patches call by name, as the supported compile of TikTok 48.3.3 names
 * them. TikTok can publish a second, separately compiled build under the same version code:
 * APKMirror added an arm64-v8a-only 47.7.3 APK on 2026-11-12 whose R8 names differ almost
 * everywhere, so a handful of patches failed on it and others would have wired to the wrong
 * methods (#402). A retarget swaps these for methods the new compile's patches call by name.
 */
internal val TARGET_BUILD_ANCHORS = listOf(
    TOKEN_RESULT,
    "LX/03QV;->LJIIIIZZ(IILjava/lang/String;Ljava/lang/String;)V",
    "LX/03Vc;->LIZJ()Lcom/ss/android/ugc/aweme/ILoginService;",
)

/** The APKMirror files that carry the supported compile, as the refusal names them. */
internal const val TARGET_BUILD_FILES = "the bundle (.apkm) or the APK marked arm64-v8a + armeabi-v7a"

/**
 * TikTok Lite's anchors (#48): the Feed filter's opened-list builders, which it finds by their
 * obfuscated names in Lite 47.8.2. Lite is compiled apart from TikTok, so TikTok's names mean
 * nothing there, and another compile of Lite would leave these out or name them otherwise.
 */
internal val LITE_TARGET_BUILD_ANCHORS = LITE_OPENED_LIST_BUILDERS.map {
    "${it.definingClass}->${it.name}(${it.parameter})$LITE_FEED_ITEM_LIST_CLASS"
}

/** The APKMirror file that carries Lite's supported compile, as the refusal names it. */
internal const val LITE_TARGET_BUILD_FILES = "the universal APK from the \"TikTok Lite - Save Data\" listing"

/** The anchors for one app: Lite's own on TikTok Lite, TikTok's everywhere else. */
internal fun targetBuildAnchors(packageName: String): List<String> =
    if (isTikTokLite(packageName)) LITE_TARGET_BUILD_ANCHORS else TARGET_BUILD_ANCHORS

/** The TikTok anchors this APK doesn't define, by class and exact method signature. */
internal fun missingTargetAnchors(lookup: (String) -> ClassDef?): List<String> =
    missingTargetAnchors(TARGET_BUILD_ANCHORS, lookup)

/** The [anchors] this APK doesn't define, by class and exact method signature. */
internal fun missingTargetAnchors(anchors: List<String>, lookup: (String) -> ClassDef?): List<String> =
    anchors.filter { anchor ->
        val owner = anchor.substringBefore("->")
        val member = anchor.substringAfter("->")
        lookup(owner)?.methods?.none { "${it.name}(${it.parameterTypes.joinToString("")})${it.returnType}" == member } ?: true
    }

internal fun checkTargetBuild(version: String?, lookup: (String) -> ClassDef?) =
    checkTargetBuild(version, TARGET_BUILD_ANCHORS, lookup = lookup)

internal fun checkTargetBuild(
    version: String?,
    anchors: List<String>,
    app: String = "TikTok",
    files: String = TARGET_BUILD_FILES,
    lookup: (String) -> ClassDef?,
) {
    if (missingTargetAnchors(anchors, lookup).isEmpty()) return
    val release = version?.let { " $it" }.orEmpty()
    throw PatchException(
        "This $app$release file is a different build from the one Hushfeed was made for, and its patches " +
            "would land in the wrong places. APKMirror can list more than one file per release. " +
            "Patch $files instead."
    )
}

/** Checks the APK [packageName] names against its own app's anchors. */
internal fun checkTargetBuild(packageName: String, version: String?, lookup: (String) -> ClassDef?) =
    if (isTikTokLite(packageName)) {
        checkTargetBuild(version, LITE_TARGET_BUILD_ANCHORS, "TikTok Lite", LITE_TARGET_BUILD_FILES, lookup)
    } else {
        checkTargetBuild(version, TARGET_BUILD_ANCHORS, lookup = lookup)
    }

/** Runs first under the shared extension, so the wrong compile stops before any patch touches it. */
internal val targetBuildPatch = patch {
    execute {
        checkTargetBuild(packageMetadata.packageName, packageMetadata.versionName) { classDefByOrNull(it) }
    }
}
