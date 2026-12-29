/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Based on max-chad's pull request #853.
 */
package app.morphe.patches.tiktok.interaction.captions

import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.feedfilter.feedFilterPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.util.addInstruction

/**
 * Skip sponsor reads (#853): Subtitle tools already sends every progress tick to PromoSkip, so
 * this patch only turns on the switch that lets PromoSkip look for sponsor reads in the captions.
 */
@Suppress("unused")
val skipSponsorReadsPatch = bytecodePatch(
    name = "Skip sponsor reads",
    description = "Skips the part of a video where its English or Russian captions read out a " +
        "sponsor message or ask you to use a promo code or link, and shows Undo. Works without " +
        "Promo words, and a video without captions plays as usual. Starts off. Turn it on in " +
        "Hushfeed settings > Feed filter.",
    default = false,
) {
    category("Playback")
    compatibleWith(*AppCompatibilities.tiktok())
    dependsOn(feedFilterPatch, subtitleToolsPatch)
    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableSponsorReads()V")
    }
}
