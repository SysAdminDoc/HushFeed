/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.searchautoplay

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstruction
import app.morphe.util.addInstructionsWithLabels
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val PATCH = "Stop search autoplay"
private const val EXTENSION = "Lapp/morphe/extension/tiktok/search/SearchAutoplay;"

/**
 * The search results list's autoplay check, which picks the visible result to play and starts
 * it. Renamed on every build (0J9I.LIZIZ on 47.0.3, 0JFz.LIZIZ on 47.1.3, 0JG3.LIZIZ on 47.1.4),
 * and the only method that carries its main-thread assertion message. It already returns
 * early while the list is hidden, so returning at entry is a state TikTok handles: nothing in
 * the results starts by itself.
 */
internal object SearchAutoplayCheckFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("Z", "L"),
    strings = listOf("checkLogic() is not called on main thread"),
)

/**
 * The search player's controller, where every request to play a result lands (#669). The
 * Videos tab's grid sends its tiles here as it scrolls, its first tile comes here straight
 * from the page when the results load, and the Top tab's list and the search music player
 * send theirs here too. It sorts what it gets by type (0GaW.LIZ on 48.2.3): a play request
 * carries the results to start, and the rest pause, resume or track what's on screen. It's
 * the one method that asks TikTok's own autoplay gates `isEnable()` and drives the player's
 * `pause()` and `resume()`. When a gate says no, TikTok pauses the player in place of playing,
 * so a pause is a state the player already handles.
 */
internal object SearchPlayerControllerFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L"),
    custom = { method, _ ->
        val instructions = method.implementation?.instructions
        instructions != null && instructions.firstOrNull()?.opcode == Opcode.INSTANCE_OF &&
            instructions.mapNotNull { instruction ->
                ((instruction as? ReferenceInstruction)?.reference as? MethodReference)
                    ?.takeIf { instruction.opcode == Opcode.INVOKE_INTERFACE && it.parameterTypes.isEmpty() }
                    ?.let { it.name + it.returnType }
            }.toSet().containsAll(listOf("isEnableZ", "pauseV", "resumeV"))
    },
)

/**
 * What the hold needs from the controller: the play request's type (the first one the
 * controller tests for), the field holding the player, and the player's `pause()`.
 */
internal class SearchPlayHold(val playRequest: String, val player: String, val pause: String) {
    companion object {
        fun of(controller: Method): SearchPlayHold {
            val instructions = controller.implementation?.instructions?.toList()
                ?: throw PatchException("$PATCH: the search player's controller has no code")
            val playRequest = (instructions.first().takeIf { it.opcode == Opcode.INSTANCE_OF } as? ReferenceInstruction)
                ?.let { (it.reference as TypeReference).type }
                ?: throw PatchException("$PATCH: the search player's controller no longer starts by testing the request's type")
            val pause = instructions.firstNotNullOfOrNull { instruction ->
                ((instruction as? ReferenceInstruction)?.reference as? MethodReference)?.takeIf {
                    instruction.opcode == Opcode.INVOKE_INTERFACE && it.name == "pause" && it.parameterTypes.isEmpty() && it.returnType == "V"
                }
            } ?: throw PatchException("$PATCH: the search player's controller no longer pauses the player")
            val player = instructions.firstNotNullOfOrNull { instruction ->
                ((instruction as? ReferenceInstruction)?.reference as? FieldReference)?.takeIf {
                    instruction.opcode == Opcode.IGET_OBJECT && it.definingClass == controller.definingClass && it.type == pause.definingClass
                }
            } ?: throw PatchException("$PATCH: the search player's controller keeps no player of the type it pauses")
            return SearchPlayHold(
                playRequest = playRequest,
                player = "${player.definingClass}->${player.name}:${player.type}",
                pause = "${pause.definingClass}->pause()V",
            )
        }
    }
}

/**
 * While the switch is on, a play request pauses the player and goes no further. TikTok's own
 * gate pauses and then keeps the request to play once the gate opens; the hold keeps nothing,
 * so the player has no current result and nothing pending, and the resume requests that follow
 * find nothing to start. Every other request runs as it always did.
 */
internal fun MutableMethod.holdSearchPlayRequests(hold: SearchPlayHold) {
    requireLocals(PATCH, 1)
    addInstructionsWithLabels(
        0,
        """
            invoke-static {}, $EXTENSION->shouldSkip()Z
            move-result v0
            if-eqz v0, :morphe_search_play_through
            instance-of v0, p1, ${hold.playRequest}
            if-eqz v0, :morphe_search_play_through
            iget-object v0, p0, ${hold.player}
            if-eqz v0, :morphe_search_play_held
            invoke-interface {v0}, ${hold.pause}
            :morphe_search_play_held
            return-void
            :morphe_search_play_through
            nop
        """,
    )
}

@Suppress("unused")
val stopSearchAutoplayPatch = bytecodePatch(
    name = PATCH,
    description = "Stops videos in search results from playing by themselves. Each one shows " +
        "its cover until you open it, so searching stays quiet. Starts off. Turn it on in " +
        "Hushfeed settings > App.",
) {
    category("Search")
    dependsOn(settingsPatch, sharedExtensionPatch)
    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        val check = SearchAutoplayCheckFingerprint.method
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableSearchAutoplay()V",
        )
        check.guardAtEntry(
            PATCH,
            "invoke-static {}, $EXTENSION->shouldSkip()Z",
            "return-void",
        )
        val controller = SearchPlayerControllerFingerprint.method
        controller.holdSearchPlayRequests(SearchPlayHold.of(controller))
    }
}
