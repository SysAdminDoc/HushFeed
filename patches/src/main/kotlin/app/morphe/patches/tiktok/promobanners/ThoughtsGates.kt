/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.promobanners

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.checkBooleanWhenOn
import app.morphe.patches.tiktok.shared.isLazyAbRead
import app.morphe.patches.tiktok.shared.resolveLazyAbGate
import app.morphe.patches.tiktok.shared.returnBooleanWhenOn

internal const val THOUGHTS_SWITCH = "Lapp/morphe/extension/tiktok/profile/ThoughtsGate;->isOn()Z"

/**
 * The AB key behind writing a Thought (#186): the "Share your thoughts..." prompt on your own
 * profile and the composer it opens. Its default is 1, so an account without it has been sent 0.
 */
internal const val THOUGHTS_PUBLISH_KEY = "enable_thought_redesign_creation"

/**
 * The AB key behind seeing Thoughts (#186): the bubble above a profile picture and the Thoughts
 * row in the inbox. Same default and same shape as [THOUGHTS_PUBLISH_KEY].
 */
internal const val THOUGHTS_CONSUMPTION_KEY = "enable_thought_redesign_consumption"

private const val THOUGHTS_WHAT = "Turn on Thoughts"

/**
 * 48.3.2 removed both story_note keys. The two redesign gates now read the lazy
 * creation and consumption flags directly. They have separate owners and each
 * compares its own numeric value to one. The age and account checks stay separate.
 */
internal class ThoughtsGates(val publish: MutableMethod, val consumption: MutableMethod)

private fun resolveThoughtsGate(key: String): MutableMethod =
    resolveLazyAbGate(THOUGHTS_WHAT, key) { method, _ ->
        method.returnType == "Z" && method.parameterTypes.none() && method.isLazyAbRead()
    }

/** Both gates, checked for the hook before either is written. Throws when either is missing. */
internal fun resolveThoughtsGates(): ThoughtsGates {
    val publish = resolveThoughtsGate(THOUGHTS_PUBLISH_KEY)
    val consumption = resolveThoughtsGate(THOUGHTS_CONSUMPTION_KEY)
    if (publish.definingClass == consumption.definingClass && publish.name == consumption.name) {
        throw PatchException("$THOUGHTS_WHAT: both keys led to ${publish.definingClass}->${publish.name}")
    }
    publish.checkBooleanWhenOn(THOUGHTS_WHAT)
    consumption.checkBooleanWhenOn(THOUGHTS_WHAT)
    return ThoughtsGates(publish, consumption)
}

/**
 * With the switch on both gates answer yes, and with it off, or while Hushfeed is paused, TikTok
 * reads its own values. Whether a Thought written this way posts is still up to TikTok's servers.
 */
internal fun ThoughtsGates.installThoughtsSwitch() {
    publish.returnBooleanWhenOn(THOUGHTS_WHAT, THOUGHTS_SWITCH, true)
    consumption.returnBooleanWhenOn(THOUGHTS_WHAT, THOUGHTS_SWITCH, true)
}
