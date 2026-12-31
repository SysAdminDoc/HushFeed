/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.telemetry

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.diagnostics.BUILD_DETAILS_ASSET
import app.morphe.patches.tiktok.misc.diagnostics.BuildDetails
import app.morphe.patches.tiktok.misc.diagnostics.buildDetailsPatch
import app.morphe.util.releaseResourceTable
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * TikTok's network traffic report service, in TikTok and TikTok Lite. TikTok binds it by name and
 * never reads the answer (48.4.2 `LX/0sWU;->LIZ(ZZ)V` and `LX/0sWm;->start()V`), so one switched
 * off only fails to bind.
 *
 * The heap dump upload job beside it can't go the same way: TikTok schedules it by name, and
 * JobScheduler.schedule throws for a disabled service. `Disable telemetry` stops that one in code.
 */
internal const val TRAFFIC_REPORT_SERVICE = "com.bytedance.apm6.traffic.TrafficTransportService"

/**
 * The manifest flags TikTok 48.4.2 ships to keep Google's Firebase Analytics from collecting,
 * all set to false. TikTok Lite 47.8.2 ships none of them, while its Firebase Analytics reads
 * them (`firebase_analytics_collection_enabled` in `LX/2CX;->LFI()I`).
 */
internal val ANALYTICS_OFF_FLAGS = listOf(
    "firebase_analytics_collection_enabled",
    "google_analytics_automatic_screen_reporting_enabled",
    "google_analytics_default_allow_analytics_storage",
    "google_analytics_default_allow_ad_storage",
    "google_analytics_default_allow_ad_user_data",
    "google_analytics_default_allow_ad_personalization_signals",
)

private const val NAME = "android:name"

/**
 * Switches the traffic report service off and sets every flag in [ANALYTICS_OFF_FLAGS] to false
 * on the application, adding the ones the manifest lacks. Answers what it changed, which is
 * nothing on a manifest that already has it all. Push, sign-in and Firebase's own plumbing
 * aren't touched.
 */
internal fun switchOffReportServices(xml: Document): List<String> {
    val application = xml.getElementsByTagName("application").item(0) as? Element
        ?: throw PatchException("Switch off TikTok's report services: the manifest has no application")
    val changed = mutableListOf<String>()
    val services = xml.getElementsByTagName("service")
    for (i in 0 until services.length) {
        val service = services.item(i) as Element
        if (service.getAttribute(NAME) != TRAFFIC_REPORT_SERVICE) continue
        if (service.getAttribute("android:enabled") == "false") continue
        service.setAttribute("android:enabled", "false")
        changed += TRAFFIC_REPORT_SERVICE
    }
    // An activity's own meta-data of the same name says nothing for the app, so only the
    // application's direct children count.
    val flags = (0 until application.childNodes.length)
        .mapNotNull { application.childNodes.item(it) as? Element }
        .filter { it.tagName == "meta-data" }
        .associateBy { it.getAttribute(NAME) }
    ANALYTICS_OFF_FLAGS.forEach { name ->
        val flag = flags[name]
        if (flag?.getAttribute("android:value") == "false") return@forEach
        val element = flag ?: xml.createElement("meta-data").also {
            it.setAttribute(NAME, name)
            application.appendChild(it)
        }
        element.setAttribute("android:value", "false")
        changed += name
    }
    return changed
}

/**
 * A manifest change, so it follows neither the `Disable telemetry` switch nor Pause Hushfeed,
 * and it isn't in the default selection. Only the manifest is read and written, and the resource
 * table is let go of before the patch ends, as in Remove chosen permissions.
 */
@Suppress("unused")
val reportServicesPatch = patch(
    name = "Switch off TikTok's report services",
    description = "Turns off TikTok's network traffic report service and, in TikTok Lite, " +
        "Google's Firebase Analytics, the way TikTok already ships Firebase Analytics off. It's " +
        "set while patching, so Pause Hushfeed can't turn them back on. Patch again without it " +
        "to undo it.",
    default = false,
) {
    category("Privacy")
    compatibleWith(*AppCompatibilities.tiktokAndLite())
    dependsOn(buildDetailsPatch)

    execute {
        document("AndroidManifest.xml").use { xml -> switchOffReportServices(xml) }
        BuildDetails.applied(resourceFile(BUILD_DETAILS_ASSET), "reportServices")
        releaseResourceTable()
    }
}
