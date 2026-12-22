/*
 * Thanks to lyyako for the original implementation and help with this patch.
 *
 * Originally adapted for TikTok 43.8.3; ported to TikTok 46.2.3:
 * https://github.com/icysymmetra/tiktok-patches-for-morphe
 */
package app.morphe.patches.tiktok.misc.externalbrowser

import app.morphe.util.addInstruction
import app.morphe.util.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.findFreeRegister
import com.android.tools.smali.dexlib2.Opcode

private const val EXTENSION_CLASS_DESCRIPTOR =
    "Lapp/morphe/extension/tiktok/externalbrowser/ExternalBrowserPatch;"

@Suppress("unused")
val openExternalLinksPatch = bytecodePatch(
    name = "Open external links directly",
    description = "Opens website links from profiles, stories, chats and videos in your phone's own " +
        "browser instead of TikTok's built-in one. On by default. Turn it off in Hushfeed settings > " +
        "Privacy.",
    default = true,
) {
    category("Interaction")
    dependsOn(settingsPatch, sharedExtensionPatch)

    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, " +
                "Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableExternalBrowser()V",
        )

        SparkThirdRouterOpenFingerprint.method.requireLocals("Open links in external browser", 1)
        SparkThirdRouterOpenFingerprint.method.addInstructionsWithLabels(
            0,
            """
                invoke-static/range {p0 .. p1}, $EXTENSION_CLASS_DESCRIPTOR->openSparkThirdContext(Landroid/content/Context;Ljava/lang/Object;)Z
                move-result v0
                if-eqz v0, :external_browser_spark_router_original
                return-void
            """,
            ExternalLabel(
                "external_browser_spark_router_original",
                SparkThirdRouterOpenFingerprint.method.getInstruction(0),
            ),
        )

        StoryLinkSheetFingerprint.method.requireLocals("Open links in external browser", 1)
        StoryLinkSheetFingerprint.method.addInstructionsWithLabels(
            0,
            """
                invoke-static/range {p0 .. p1}, $EXTENSION_CLASS_DESCRIPTOR->openStoryLink(Ljava/lang/Object;Ljava/lang/Object;)Z
                move-result v0
                if-eqz v0, :external_browser_story_original
                return-void
            """,
            ExternalLabel(
                "external_browser_story_original",
                StoryLinkSheetFingerprint.method.getInstruction(0),
            ),
        )

        NewsLinkOpenFingerprint.method.openInBrowserFirst("openNewsLink", "Ljava/lang/String;")
        ArticleStickerOpenFingerprint.method.openInBrowserFirst("openArticleSticker", "Ljava/lang/String;")
        ChatLinkOpenFingerprint.method.openInBrowserFirst("openChatLink", "Ljava/lang/String;Z")

        val superOnCreateIndex = SparkActivityOnCreateFingerprint.method.implementation!!.instructions
            .indexOfFirst { it.opcode == Opcode.INVOKE_SUPER }
        check(superOnCreateIndex >= 0) {
            "Could not find SparkActivity super.onCreate call"
        }
        // Past index 0 a local can be live: whatever the host loaded before super.onCreate
        // and reads after it. The register is one nothing is holding at that point, not v0.
        // Only move-result and if-eqz name it, and both reach v255, so any free register does.
        val sparkResult = SparkActivityOnCreateFingerprint.method.findFreeRegister(superOnCreateIndex + 1)
        SparkActivityOnCreateFingerprint.method.addInstructionsWithLabels(
            superOnCreateIndex + 1,
            """
                invoke-static/range {p0 .. p0}, $EXTENSION_CLASS_DESCRIPTOR->openSparkActivity(Landroid/app/Activity;)Z
                move-result v$sparkResult
                if-eqz v$sparkResult, :external_browser_spark_activity_original
                return-void
            """,
            ExternalLabel(
                "external_browser_spark_activity_original",
                SparkActivityOnCreateFingerprint.method.getInstruction(superOnCreateIndex + 1),
            ),
        )
    }
}

/**
 * Asks the extension before anything in this method runs, and leaves when it opened the link.
 * [arguments] are the parameters handed over after the context, which are the method's first ones.
 */
internal fun MutableMethod.openInBrowserFirst(hook: String, arguments: String) {
    requireLocals("Open links in external browser", 1)
    val last = if (arguments.endsWith("Z")) "p3" else "p2"
    addInstructionsWithLabels(
        0,
        """
            invoke-static/range {p1 .. $last}, $EXTENSION_CLASS_DESCRIPTOR->$hook(Landroid/content/Context;$arguments)Z
            move-result v0
            if-eqz v0, :external_browser_original
            return-void
        """,
        ExternalLabel("external_browser_original", getInstruction(0)),
    )
}
