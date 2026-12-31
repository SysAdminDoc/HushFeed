/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.settings

import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.PatchException
import app.morphe.util.releaseResourceTable
import org.w3c.dom.Document
import org.w3c.dom.Element

/** The package the update card's Update button opens (UpdateNotice.MANAGER in the extension). */
internal const val MORPHE_MANAGER_PACKAGE = "app.morphe.manager"

/**
 * Google's YouTube Music and Morphe's, the two Find song opens (YouTubeMusicSearch.PACKAGE and
 * MORPHE_PACKAGE in the extension, #865).
 */
internal val YOUTUBE_MUSIC_PACKAGES = listOf(
    "com.google.android.apps.youtube.music",
    "app.morphe.android.apps.youtube.music",
)

/** Every package the patched TikTok has to be able to see. */
internal val QUERIED_PACKAGES = listOf(MORPHE_MANAGER_PACKAGE) + YOUTUBE_MUSIC_PACKAGES

/**
 * Lets the patched TikTok see Morphe Manager (#377) and YouTube Music, Google's or Morphe's
 * (#865). TikTok targets Android 11 or later, so the system hides every app its manifest doesn't
 * name in a queries element: the update card's Update button gets no launch intent for an
 * installed Manager and falls back to the release page, and Find song can't reach a YouTube
 * Music the system hides. TikTok's manifest already has several queries elements; this adds one
 * more, before the application, holding whichever of these packages none of them names yet.
 */
internal fun declarePackageQueries(xml: Document) {
    val packages = xml.getElementsByTagName("package")
    val named = (0 until packages.length)
        .map { packages.item(it) as Element }
        .filter { (it.parentNode as? Element)?.tagName == "queries" }
        .map { it.getAttribute("android:name") }
        .toSet()
    val missing = QUERIED_PACKAGES.filter { it !in named }
    if (missing.isEmpty()) return
    val manifest = xml.documentElement
    val application = xml.getElementsByTagName("application").item(0)
        ?: throw PatchException("Settings: the manifest has no application")
    val queries = xml.createElement("queries")
    missing.forEach { name ->
        val element = xml.createElement("package")
        element.setAttribute("android:name", name)
        queries.appendChild(element)
    }
    manifest.insertBefore(queries, application)
}

internal val managerQueryPatch = patch {
    execute {
        document("AndroidManifest.xml").use { xml -> declarePackageQueries(xml) }
        releaseResourceTable()
    }
}
