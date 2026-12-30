/*
 * Copyright 2026 icysymmetra/tiktok-patches-for-morphe contributors
 * https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/e1fb74c7
 */
package app.morphe.patches.tiktok.misc.commentsort

import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.misc.navigation.branchTargets
import app.morphe.patches.tiktok.misc.translation.CommentListLoadedFingerprint
import app.morphe.patches.tiktok.shared.callThroughLocals
import app.morphe.patches.tiktok.shared.objectIn
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import app.morphe.util.indexOfLiteralCallResult

private const val EXTENSION_CLASS_DESCRIPTOR =
    "Lapp/morphe/extension/tiktok/commentsort/CommentSortControls;"

@Suppress("unused")
val commentSortControlsPatch = bytecodePatch(
    name = "Comment sort controls",
    description = "Shows TikTok's full comment sort menu on every video, with hot, newest, " +
        "media and creator options, even when your account only got a cut-down version. It can " +
        "also leave out the options you don't use and put each new batch of hot comments in " +
        "order of likes. Starts off. Turn it on in Hushfeed settings > Comments.",
) {
    category("Comments")
    dependsOn(settingsPatch, sharedExtensionPatch)

    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableCommentSortControls()V",
        )

        // The style the rollout hands out decides whether the full sheet or the cut-down row is
        // built, so the value is read on its way out of the settings lookup. The insert lands
        // inside the method's try block, so anything thrown out of the extension is swallowed by
        // the host's own handler and the stock style is used: it fails to the unpatched
        // behaviour rather than taking the comment sheet down, but it fails silently.
        val style = CommentSortOptionStyleFingerprint.method
        val styleInstructions = style.implementation!!.instructions.toList()
        val stringIndex = styleInstructions.indexOfFirst {
            (it.opcode == Opcode.CONST_STRING || it.opcode == Opcode.CONST_STRING_JUMBO) &&
                it.getReference<StringReference>()?.string == "comment_sort_opt_style"
        }
        check(stringIndex >= 0) {
            "comment_sort_opt_style is not in the method the fingerprint matched"
        }
        // The answer of the call the key is handed to, followed through the key's register rather
        // than the first move-result after the string, which any call in between would own.
        val resultIndex = style.indexOfLiteralCallResult(stringIndex)
        val styleRegister = (styleInstructions[resultIndex] as OneRegisterInstruction).registerA
        style.addInstructions(
            resultIndex + 1,
            """
                invoke-static/range {v$styleRegister .. v$styleRegister}, $EXTENSION_CLASS_DESCRIPTOR->forceOptionStyle(I)I
                move-result v$styleRegister
            """,
        )

        // A post also has to pass an eligibility check of its own, so the style alone is not
        // enough. Answering true early leaves the original body in place for the switch-off case.
        resolveCommentSortEligibility().apply {
            // v0 is written and then, with the switch off, the original body runs on. It has to
            // be a local: on a frame with none, v0 is the first parameter the body still reads.
            requireLocals("Comment sort controls", 1)
            addInstructionsWithLabels(
                0,
                """
                    invoke-static {}, $EXTENSION_CLASS_DESCRIPTOR->shouldForceSortEligibility()Z
                    move-result v0
                    if-eqz v0, :morphe_stock_comment_sort_eligibility
                    return v0
                """,
                ExternalLabel("morphe_stock_comment_sort_eligibility", getInstruction(0)),
            )
        }

        hideSortOptions()
        orderTopPagesByLikes()
    }
}

/**
 * The menu's Newest, media and creator rows, each left out while its switch is on, and a sort
 * that was picked before its row was hidden moved back to Top when the menu next opens (#858).
 */
private fun hideSortOptions() {
    val menu = CommentSortMenuFingerprint.method
    val sortType = menu.currentSortType()
    val rows = menu.sortRowSites(sortType) { classDefByOrNull(it) }
    val hooked = rows.filter { it.sort in HIDEABLE_SORTS }
    if (hooked.map { it.sort }.sorted() != HIDEABLE_SORTS.keys.sorted() || rows.none { it.sort == TOP_SORT }) {
        throw PatchException("Comment sort controls: the menu's rows are ${rows.map { it.sort }}, not Top and the three others")
    }
    val fallback = menu.sortFallbackSite(sortType) { classDefByOrNull(it) }
    if (fallback.index > rows.minOf { it.index }) {
        throw PatchException("Comment sort controls: the sort change callback is made after the menu's rows")
    }
    val targets = menu.branchTargets()
    (hooked.map { it.index } + fallback.index).firstOrNull { it in targets }?.let {
        throw PatchException("Comment sort controls: the menu branches onto the hook at $it")
    }

    // From the bottom up, so the earlier indexes still point where they did.
    hooked.sortedByDescending { it.index }.forEach { site ->
        val row = "v${site.register}"
        menu.addInstructions(
            site.index,
            """
                invoke-static/range {$row .. $row}, $EXTENSION_CLASS_DESCRIPTOR->${HIDEABLE_SORTS.getValue(site.sort)}(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object $row
                check-cast $row, ${site.rowType}
            """,
        )
    }
    val sort = "v${fallback.sortRegister}"
    val ask = menu.callThroughLocals(
        "Comment sort controls",
        "invoke-static",
        "$EXTENSION_CLASS_DESCRIPTOR->fallBackFromHiddenSort(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",
        false,
        objectIn(sort),
        objectIn("v${fallback.changeRegister}"),
    )
    menu.addInstructions(
        fallback.index,
        """
            $ask
            move-result-object $sort
            check-cast $sort, $sortType
        """,
    )
}

/**
 * Each page a Top list loads, put in order of likes before it's shown (#858). The loader for a
 * sort mode holds that mode in its one field of the sort enum, which the extension reads.
 */
private fun orderTopPagesByLikes() {
    val sortType = CommentSortMenuFingerprint.originalMethod.currentSortType()
    val monitor = CommentPageMonitorFingerprint.originalMethod
    val loader = classDefByOrNull(monitor.definingClass)
        ?: throw PatchException("Comment sort controls: the comment list loader is missing")
    val sortFields = loader.fields.count { !AccessFlags.STATIC.isSet(it.accessFlags) && it.type == sortType }
    if (sortFields != 1) {
        throw PatchException("Comment sort controls: the comment list loader has $sortFields fields of the sort, not one")
    }
    val page = CommentListLoadedFingerprint.method
    if (page.definingClass != monitor.definingClass) {
        throw PatchException("Comment sort controls: the page handler isn't on the comment list loader")
    }
    val site = page.likeOrderSite(monitor)
    if (site.index in page.branchTargets()) {
        throw PatchException("Comment sort controls: the page handler branches onto the hook")
    }
    page.addInstructions(
        site.index,
        page.callThroughLocals(
            "Comment sort controls",
            "invoke-static",
            "$EXTENSION_CLASS_DESCRIPTOR->orderPageByLikes(Ljava/lang/Object;Ljava/lang/Object;)V",
            false,
            objectIn("v${site.loaderRegister}"),
            objectIn("v${site.pageRegister}"),
        ),
    )
}
