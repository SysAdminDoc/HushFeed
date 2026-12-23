/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.videooverlays

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal const val TAG_CONTAINER = "Lcom/ss/android/ugc/aweme/feed/model/banner/StandardTagContainerStruct;"
internal const val TAG_ROW_MODEL = "Lcom/ss/android/ugc/aweme/feed/model/banner/ClientStandardModel;"
internal const val NEARBY_PLACE_TAG_GATE = "isPoiTagShow"
private const val NEARBY_FEED = "homepage_nearby"
private const val STRIP = "Lcom/ss/android/ugc/aweme/feed/model/AnchorCommonStruct;"
private const val STRIP_IN_SEARCH = "getShowInSearchResult"
private const val LOCATION_BADGE_FILTER = "Lapp/morphe/extension/tiktok/feedfilter/LocationBadgeFilter;"

/**
 * What draws a row of a video's standard tags, the ones around the creator's name (#773): one
 * static that turns the list the server sent into the row's model. The place a video was filmed at
 * comes here as `high_tag_poi_check_in` or `meta_tag_poi_check_in`, beside the strips
 * `Aweme.getAnchors()` holds. Its class is renamed on every build, so it's found by its types.
 */
internal object TagRowModelFingerprint : Fingerprint(
    returnType = TAG_ROW_MODEL,
    parameters = listOf(TAG_CONTAINER),
    filters = listOf(fieldAccess(definingClass = TAG_CONTAINER, name = "tags")),
    custom = { method, _ -> isTagRowModel(method) },
)

/** TikTok's questions about whether a video has any such tags, or one by its key. */
internal object TagRowQuestionFingerprint : Fingerprint(
    returnType = "Z",
    filters = listOf(fieldAccess(definingClass = TAG_CONTAINER, name = "tags")),
    custom = { method, _ -> isTagRowQuestion(method) },
)

/** Whether a video in the Nearby feed gets that feed's own place tag. Both of its triggers ask. */
internal object NearbyPlaceTagGateFingerprint : Fingerprint(
    name = NEARBY_PLACE_TAG_GATE,
    returnType = "Z",
    parameters = listOf("Ljava/lang/String;", AWEME),
    strings = listOf(NEARBY_FEED),
    custom = { method, _ -> isNearbyPlaceTagGate(method) },
)

/**
 * Whether a search result's card gets the place, and the offers there, over its picture. The cards
 * of Top, Videos and Photos all ask this one static, which also says no to a video TikTok lists
 * with a shop strip. Its class is renamed on every build, so it's found by what it asks.
 */
internal object SearchCardPlaceGateFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf(AWEME),
    filters = listOf(methodCall(definingClass = STRIP, name = STRIP_IN_SEARCH)),
    custom = { method, _ -> isSearchCardPlaceGate(method) },
)

/** Where [method] reads a tag row's list. */
internal fun tagReads(method: Method): List<Int> =
    method.implementation?.instructions?.withIndex()?.filter { (_, instruction) ->
        instruction.opcode == Opcode.IGET_OBJECT && instruction.getReference<FieldReference>()?.let {
            it.definingClass == TAG_CONTAINER && it.name == "tags" && it.type == "Ljava/util/List;"
        } == true
    }?.map { it.index } ?: emptyList()

internal fun isTagRowModel(method: Method): Boolean =
    AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType == TAG_ROW_MODEL &&
        method.parameterTypes.map(CharSequence::toString) == listOf(TAG_CONTAINER) &&
        tagReads(method).size == 1

internal fun isTagRowQuestion(method: Method): Boolean {
    if (!AccessFlags.STATIC.isSet(method.accessFlags) || method.returnType != "Z") return false
    val parameters = method.parameterTypes.map(CharSequence::toString)
    if (parameters != listOf(AWEME) && parameters != listOf(AWEME, "Ljava/lang/String;")) return false
    return tagReads(method).isNotEmpty()
}

internal fun isNearbyPlaceTagGate(method: Method): Boolean =
    method.name == NEARBY_PLACE_TAG_GATE && method.returnType == "Z" &&
        method.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/String;", AWEME) &&
        method.implementation?.instructions?.any { it.getReference<StringReference>()?.string == NEARBY_FEED } == true

internal fun isSearchCardPlaceGate(method: Method): Boolean =
    AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType == "Z" &&
        method.parameterTypes.map(CharSequence::toString) == listOf(AWEME) &&
        method.implementation?.instructions?.any { instruction ->
            instruction.getReference<MethodReference>()?.let {
                it.definingClass == STRIP && it.name == STRIP_IN_SEARCH
            } == true
        } == true

/**
 * Hands every list of tags [this] reads to the extension's [hook], which answers with the same list
 * or one without the place. The video's own list is never written to.
 */
internal fun MutableMethod.filterPlaceTags(patch: String, hook: String) {
    val reads = tagReads(this)
    if (reads.isEmpty()) throw PatchException("$patch: $definingClass->$name no longer reads a video's tags.")
    // The last read first, so the ones before it keep their places.
    for (read in reads.asReversed()) {
        val register = (implementation!!.instructions[read] as TwoRegisterInstruction).registerA
        addInstructions(
            read + 1,
            """
                invoke-static/range { v$register .. v$register }, $LOCATION_BADGE_FILTER->$hook(Ljava/util/List;)Ljava/util/List;
                move-result-object v$register
            """.trimIndent(),
        )
    }
}

/** With the switch on the Nearby feed's place tag gate answers what a video with no place gets. */
internal fun MutableMethod.hideNearbyPlaceTag(patch: String) = guardAtEntry(
    patch,
    "invoke-static {}, Lapp/morphe/extension/tiktok/feed/FeedOverlayControls;->shouldHideNearbyPlaceTag()Z",
    """
        const/4 v0, 0x0
        return v0
    """,
)

/** With the switch on a search result's card is told what one of a video with no place is told. */
internal fun MutableMethod.hideSearchCardPlace(patch: String) = guardAtEntry(
    patch,
    "invoke-static {}, Lapp/morphe/extension/tiktok/feed/FeedOverlayControls;->shouldHideSearchCardPlace()Z",
    """
        const/4 v0, 0x0
        return v0
    """,
)

/** Every hook on TikTok's place tags, found before any is written. */
internal class PlaceTagHooks(
    private val row: MutableMethod,
    private val questions: List<MutableMethod>,
    private val nearby: MutableMethod,
    private val searchCard: MutableMethod,
) {
    fun apply(patch: String) {
        row.filterPlaceTags(patch, "drawnTags")
        questions.forEach { it.filterPlaceTags(patch, "visibleTags") }
        nearby.hideNearbyPlaceTag(patch)
        searchCard.hideSearchCardPlace(patch)
    }
}
