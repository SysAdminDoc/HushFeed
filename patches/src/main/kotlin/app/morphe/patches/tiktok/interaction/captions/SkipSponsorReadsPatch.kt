/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.patches.tiktok.interaction.captions

import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.feedfilter.feedFilterPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.util.addInstruction

@Suppress("unused")
val skipSponsorReadsPatch = bytecodePatch(
    name = "Skip sponsor reads",
    description = "Adds English and Russian sponsor and discount phrases to Skip promo lines. " +
        "Turn it on under Hushfeed settings > Feed filter > Skip promo lines. Your own Promo " +
        "words still work and the list can be empty. Videos without captions play normally.",
    default = false,
) {
    category("Playback")
    compatibleWith(*AppCompatibilities.tiktok())
    dependsOn(feedFilterPatch, subtitleToolsPatch)
    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableSponsorReads()V",
        )
    }
}
