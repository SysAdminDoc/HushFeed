/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.theme

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.decode
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.patch.resourceFile
import app.morphe.patches.tiktok.misc.branding.readXml
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.util.addInstruction
import java.io.File
import java.util.Locale
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * Every name the accent picker in Hushfeed settings adds starts with this (#591). The extension
 * finds them by name, which is why an APK already holding one is refused rather than patched twice.
 */
internal const val ACCENT_PICK_PREFIX = "hushfeed_accent_pick_"

/**
 * The colors the picker offers, keyed the way the extension saves the pick: the patch option's
 * presets, each under the first word of its name.
 */
internal val ACCENT_PICKS: Map<String, String> = ACCENT_PRESETS.entries
    .associateTo(LinkedHashMap()) { (name, color) -> name.substringBefore(' ').lowercase(Locale.ROOT) to color }

/** The attribute every palette style sets to [key]'s shade of its own value of accent token [index]. */
internal fun accentPickValue(key: String, index: Int) = "$ACCENT_PICK_PREFIX${key}_value_$index"

/** The style pointing accent token [index] at [key]'s value attribute. */
internal fun accentPickTokenStyle(key: String, index: Int) = "$ACCENT_PICK_PREFIX${key}_token_$index"

/** The style pointing every accent token at [key]'s value attributes at once. */
internal fun accentPickStyle(key: String) = "$ACCENT_PICK_PREFIX$key"

/**
 * What a palette item's value becomes under [color]: a red takes the same shade of it that the
 * patch option gives it, and anything else (high contrast's white, a reference) stays. TikTok's
 * own red keeps the literal exactly.
 */
internal fun accentPickShade(value: String, color: String): String {
    val literal = value.trim()
    if (color == TIKTOK_ACCENT || !isRedLiteral(literal)) return literal
    return accentShade(literal, color)
}

/**
 * Next to every item of an accent token, one item per picker color holding that color's shade of
 * the item's value, so whichever palette style a theme applied last also says what each color
 * gives the token. Answers the tokens it found, whatever their value.
 */
internal fun addAccentPickSiblings(styles: Document, tokens: List<String>): Set<String> {
    val index = tokens.withIndex().associate { it.value to it.index }
    val found = mutableSetOf<String>()
    amoledElements(styles, "item").forEach { item ->
        val name = item.getAttribute("name")
        val at = index[name] ?: return@forEach
        found += name
        // Each goes in before what followed the token, so the siblings keep the picker's order.
        val after = item.nextSibling
        for ((key, color) in ACCENT_PICKS) {
            item.parentNode.insertBefore(styles.createElement("item").apply {
                setAttribute("name", accentPickValue(key, at))
                textContent = accentPickShade(item.textContent, color)
            }, after)
        }
    }
    return found
}

/** A value attribute per picker color and accent token, as a color or a reference to one. */
internal fun declareAccentPickAttributes(attrs: Document, tokens: Int) {
    for (key in ACCENT_PICKS.keys) {
        for (index in 0 until tokens) {
            attrs.documentElement.appendChild(attrs.createElement("attr").apply {
                setAttribute("name", accentPickValue(key, index))
                setAttribute("format", "reference|color")
            })
        }
    }
}

/**
 * The styles the extension applies for the picked color: one per accent token, and one with them
 * all, each pointing the token at the color's value attribute (`?attr/...`), which the theme
 * answers with the value of whichever palette style it applied last.
 */
internal fun addAccentPickStyles(styles: Document, tokens: List<String>) {
    for (key in ACCENT_PICKS.keys) {
        val all = styles.createElement("style").apply { setAttribute("name", accentPickStyle(key)) }
        tokens.forEachIndexed { index, token ->
            fun item() = styles.createElement("item").apply {
                setAttribute("name", token)
                textContent = "?attr/${accentPickValue(key, index)}"
            }
            styles.documentElement.appendChild(styles.createElement("style").apply {
                setAttribute("name", accentPickTokenStyle(key, index))
                appendChild(item())
            })
            all.appendChild(item())
        }
        styles.documentElement.appendChild(all)
    }
}

/** The names among [documents]' attrs and styles that a picker resource would take. */
internal fun accentPickNamesTaken(documents: List<Document>): List<String> =
    documents.flatMap { document -> listOf("attr", "style").flatMap { amoledElements(document, it) } }
        .map { it.getAttribute("name") }
        .filter { it.startsWith(ACCENT_PICK_PREFIX) }

/** Every palette item named in [tokens] that [styles] holds, whatever its value. */
internal fun accentTokenItems(styles: Document, tokens: Set<String>): List<Element> =
    amoledElements(styles, "item").filter { it.getAttribute("name") in tokens }

/**
 * The picker's read-only half: this build's accent tokens in a fixed order, or a refusal, with
 * nothing written. Every token has to be in a palette style, and no picker name may be taken.
 */
internal fun checkAccentPick(): List<String> {
    val tokens = accentTokens(packageMetadata.versionName)
    decode("res/values*/styles.xml", "res/values/attrs.xml")
    val documents = accentStyleFiles().map(::readXml)
    val found = documents.flatMapTo(mutableSetOf()) { styles -> accentTokenItems(styles, tokens).map { it.getAttribute("name") } }
    if (found != tokens) throw PatchException(incompleteAccentRefusal(tokens - found))
    val attrs = resourceFile("res/values/attrs.xml")
    val taken = accentPickNamesTaken(documents + listOfNotNull(attrs.takeIf { it.isFile }?.let(::readXml)))
    if (taken.isNotEmpty()) {
        throw PatchException(
            "Accent color: this TikTok already has resources named ${taken.take(3)}, so nothing was changed. " +
                "Patch an unpatched APK.",
        )
    }
    return tokens.toList()
}

/** Every styles.xml the decoder wrote, in `res/values` and each of its qualified folders. */
internal fun accentStyleFiles(): List<File> = resourceFile("res").listFiles().orEmpty()
    .filter { it.isDirectory && it.name.startsWith("values") }
    .map { it.resolve("styles.xml") }.filter { it.exists() }

/** The picker's attributes and styles, after the siblings went into every palette style. */
internal fun writeAccentPickResources(tokens: List<String>) {
    document("res/values/attrs.xml").use { declareAccentPickAttributes(it, tokens.size) }
    document("res/values/styles.xml").use { addAccentPickStyles(it, tokens) }
}

/**
 * The picker's switch in Hushfeed settings and the hooks it rides on (#591), while [active] (the
 * patch's inAppPicker option). The hooks are AMOLED dark mode's: every theme TikTok builds
 * passes through the extension, which applies the picked color's style. Both patches can ask for
 * them, and they go in once.
 */
internal fun accentPickSwitchPatch(active: () -> Boolean) = bytecodePatch {
    dependsOn(settingsPatch, sharedExtensionPatch)
    execute {
        if (!active()) return@execute
        hookThemeSwitchesOnce()
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableAccentPick()V",
        )
    }
}
