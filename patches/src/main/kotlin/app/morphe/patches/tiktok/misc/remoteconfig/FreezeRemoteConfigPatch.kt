/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.remoteconfig

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.shared.guardAtEntry
import app.morphe.patches.tiktok.shared.returnVoidWhenOn
import app.morphe.util.addInstruction
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val PATCH = "Freeze TikTok's experiments"
internal const val REMOTE_CONFIG_SWITCH =
    "Lapp/morphe/extension/tiktok/misc/RemoteConfigFreeze;->holdsStore()Z"

/**
 * The store of a whole A/B settings response. It parses a response that already arrived, then
 * writes its feature flags into the values TikTok reads, logging each step under these names.
 * 47.9.3 has the same code twice, `X.0GTD.LIZ` for FetchABTestCommonTask and a runnable's `LIZ$0`
 * for FetchABTestCommonRequest, so [responseStores] takes every match.
 */
internal object ResponseStoreFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(),
    isStatic = false,
    strings = listOf("ab_common_request_response_parse", "ab_common_request_start_to_store_feature_flags"),
)

/**
 * The store of one chunk of a chunked response (`X.1PHm.LIZ`, which FetchABTestCommonChunkTask's
 * runnable calls). It merges the chunk into what was stored before and saves the result.
 */
internal object ChunkStoreFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(),
    isStatic = false,
    strings = listOf("ABTestChunk ChunkAll update originalData: size: ", "ab_common_request_save_config_data_finish_to_end"),
)

/**
 * The store of a chunk on the optimized path (`X.08Hn.LIZLLL`), which the chunk observer's onNext
 * calls with the parsed chunk. It writes the typed values itself or hands them to the main AB
 * store, so it's the one point every optimized chunk passes.
 */
internal object OptimizedChunkStoreFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L", "L", "L", "L", "L", "L"),
    isStatic = false,
    strings = listOf("ABTestChunk resp data key size: ", "value_group_hash"),
)

/**
 * Where a request_combine response lands (`X.04f7.LJ` on 48.4.2). It marks the local cache, keeps
 * the response for ColdLaunchRequestCombiner's readers and hands each part (`/aweme/v1/settings/`,
 * `/service/settings/v3/`, the compliance and LIVE settings and the rest) to the store registered
 * for its path. Both callers are the cold-launch request's onNext, directly or through the runnable
 * it posts, so only a response from the network reaches it.
 */
internal object CombineStoreFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(
        "Landroid/content/Context;",
        "Lcom/ss/android/ugc/aweme/request_combine/model/SettingCombineModel;",
    ),
    isStatic = true,
    strings = listOf("setting_repo_sp", "key_has_local_cache"),
)

/**
 * Where a `/service/settings/v2/` response lands (`X.03xt.LIZIZ` on 48.4.2). FetchTTSettingTask
 * asks TTSettingDataApi for it when the saved copy is over six hours old, and the request's
 * onResponse hands this the parsed TTSettingData with its raw JSON: it keeps the JSON for TikTok's
 * readers, saves it in the Keva repo TTSettingData and stamps last_get_setting_time. Both callers
 * are that onResponse, directly or through the runnable it posts.
 */
internal object TTSettingStoreFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(
        "Lcom/bytedance/ies/ugc/aweme/ttsetting/model/TTSettingDataResponse;",
        "Ljava/lang/String;",
    ),
    isStatic = true,
    strings = listOf("TTSettingData", "last_get_setting_time"),
)

/**
 * The TTSetting store's sibling that loads the saved copy instead (`X.03xt.LIZ` on 48.4.2): the
 * static no-argument methods of [storeClass] that open the TTSettingData repo. TikTok runs it when
 * the request fails, when the answer is empty and when the saved copy is fresh enough.
 */
internal fun ttSettingCacheLoads(storeClass: ClassDef): List<Method> = storeClass.methods.filter { method ->
    AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType == "V" && method.parameterTypes.isEmpty() &&
        method.implementation?.instructions?.any { it.getReference<StringReference>()?.string == "TTSettingData" } == true
}

@Suppress("unused")
val freezeRemoteConfigPatch = bytecodePatch(
    // A literal, not PATCH: DefaultSelectionPolicyTest reads the declarations as text.
    name = "Freeze TikTok's experiments",
    description = "Lets you keep the settings TikTok's servers sent it so far. TikTok tests new " +
        "layouts and features on people by sending new ones all the time, and with this on it " +
        "ignores them. Starts off. Turn it on in Hushfeed settings > App.",
) {
    category("Settings")
    dependsOn(sharedExtensionPatch, settingsPatch)
    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        installRemoteConfigFreeze()
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableRemoteConfigFreeze()V",
        )
    }
}

/**
 * The patch's hooks, without its settings row, so a test can put them on a build that carries no
 * extension. Each store returns before it writes anything while the switch answers true, and runs
 * as TikTok wrote it otherwise.
 */
internal fun installRemoteConfigFreeze() {
    for (store in responseStores()) store.returnVoidWhenOn(PATCH, REMOTE_CONFIG_SWITCH)
    ChunkStoreFingerprint.method.returnVoidWhenOn(PATCH, REMOTE_CONFIG_SWITCH)
    OptimizedChunkStoreFingerprint.method.returnVoidWhenOn(PATCH, REMOTE_CONFIG_SWITCH)
    CombineStoreFingerprint.method.returnVoidWhenOn(PATCH, REMOTE_CONFIG_SWITCH)
    holdTTSettings()
}

/**
 * The TTSetting store asks the same switch, but a held response loads the saved copy rather than
 * returning bare. TikTok fills its TTSetting readers only from this store or from that loader, so
 * a plain return would leave them empty for the whole run; loading the copy is what TikTok does
 * itself when the request fails.
 */
private fun holdTTSettings() {
    val store = TTSettingStoreFingerprint.method
    val loader = ttSettingCacheLoads(TTSettingStoreFingerprint.classDef).singleOrNull()
        ?: throw PatchException("$PATCH: found no single loader of the saved TTSetting copy beside ${store.definingClass}->${store.name}.")
    store.guardAtEntry(
        PATCH,
        "invoke-static {}, $REMOTE_CONFIG_SWITCH",
        "invoke-static {}, ${loader.definingClass}->${loader.name}()V\nreturn-void",
    )
}

/**
 * Every store of a whole response. Holding only the first one the patcher finds would let the
 * other request's responses through, so each copy gets the guard.
 */
internal fun responseStores(): List<MutableMethod> {
    val stores = ResponseStoreFingerprint.matchAllOrNull().orEmpty().map { it.method }
    if (stores.isEmpty()) throw PatchException("$PATCH: found no store of a whole server settings response.")
    return stores
}
