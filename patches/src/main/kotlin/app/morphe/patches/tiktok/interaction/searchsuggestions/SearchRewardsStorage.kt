/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.searchsuggestions

import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByStrings
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.util.findMutableMethodOf
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val EXTENSION = "Lapp/morphe/extension/tiktok/search/SearchSuggestions;"

/** The file hybrid pages keep their storage in, named by each of TikTok's copies of the storage. */
internal const val XBRIDGE_STORAGE = "xbridge-storage"

/** Where TikTok notes for its hybrid pages whether the search coin's module is downloaded. */
internal const val COIN_PLUGIN_INSTALLED_KEY = "search_coin_plugin_installed"

/**
 * The places the coin's tasks show, which TikTok empties next to [COIN_PLUGIN_INSTALLED_KEY]
 * when the module isn't there. The extension answers the same keys.
 */
internal val COIN_TOUCH_POINT_KEYS = listOf(
    "search_task_touch_point",
    "search_task_multi_touch_point",
    "search_periodic_task_touch_point",
)

private const val SHARED_PREFERENCES = "Landroid/content/SharedPreferences;"

private fun Method.loadsString(value: String) = implementation?.instructions?.any {
    (it.opcode == Opcode.CONST_STRING || it.opcode == Opcode.CONST_STRING_JUMBO) &&
        it.getReference<StringReference>()?.string == value
} == true

/**
 * One of TikTok's copies of the hybrid pages' storage (#522): its constructor takes a Context and
 * opens exactly [XBRIDGE_STORAGE]. 48.1.3 carries three, and all three read the same file. The
 * per-page copies open "<page>-xbridge-storage" from a reader instead and are left alone.
 */
internal fun isXBridgeStorage(classDef: ClassDef): Boolean = classDef.methods.any {
    it.name == "<init>" && it.typeNames() == listOf("Landroid/content/Context;") && it.loadsString(XBRIDGE_STORAGE)
}

/** The storage's reader for one key: (String)Object on the instance, asking the file whether it holds the key. */
internal fun isXBridgeStorageReader(method: Method): Boolean =
    !AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType == "Ljava/lang/Object;" &&
        method.typeNames() == listOf("Ljava/lang/String;") &&
        method.implementation?.instructions?.any { instruction ->
            instruction.getReference<MethodReference>()?.let {
                it.definingClass == SHARED_PREFERENCES && it.name == "contains"
            } == true
        } == true

/**
 * Where TikTok stores, for the hybrid pages, its answer to whether the coin's module is
 * downloaded (#522): the call boxing that answer, right after [COIN_PLUGIN_INSTALLED_KEY] is
 * loaded, in the startup task that also asks for the "coin" feature. Its argument is the
 * register that task branches on to empty the touch points. Returns the call's index, or null
 * for any other method.
 */
internal fun coinPluginInstalledStore(method: Method): Int? {
    if (method.returnType != "Ljava/lang/Object;" || method.parameterTypes.isNotEmpty()) return null
    val instructions = method.implementation?.instructions?.toList() ?: return null
    val keyIndex = instructions.indexOfFirst {
        (it.opcode == Opcode.CONST_STRING || it.opcode == Opcode.CONST_STRING_JUMBO) &&
            it.getReference<StringReference>()?.string == COIN_PLUGIN_INSTALLED_KEY
    }
    if (keyIndex < 0) return null
    val box = instructions.getOrNull(keyIndex + 1) ?: return null
    val boxed = box.getReference<MethodReference>()
    if (box.opcode != Opcode.INVOKE_STATIC || boxed?.definingClass != "Ljava/lang/Boolean;" ||
        boxed.name != "valueOf" || boxed.typeNames() != listOf("Z")
    ) {
        return null
    }
    val loaded = (box as FiveRegisterInstruction).registerC
    // The answer is the "coin" feature check's, moved into that register before the key.
    val check = instructions.subList(0, keyIndex).indexOfLast { instruction ->
        instruction.opcode == Opcode.INVOKE_VIRTUAL && instruction.getReference<MethodReference>()?.let {
            it.returnType == "Z" && it.typeNames() == FEATURE_CHECK_PARAMETERS
        } == true
    }
    if (check < 0 || !instructions.subList(0, check).any { it.getReference<StringReference>()?.string == "coin" }) return null
    val result = instructions[check + 1]
    if (result.opcode != Opcode.MOVE_RESULT || (result as OneRegisterInstruction).registerA != loaded) return null
    return keyIndex + 1
}

private fun MethodReference.typeNames() = parameterTypes.map(CharSequence::toString)

/** Every reader of the hybrid pages' storage. A build without one fails before anything is written. */
internal fun xbridgeStorageReaders(): List<MutableMethod> {
    val readers = classDefByStrings(XBRIDGE_STORAGE)
        .filter(::isXBridgeStorage)
        .distinctBy { it.type }
        .flatMap { classDef ->
            classDef.methods.filter(::isXBridgeStorageReader).map { mutableClassDefBy(classDef).findMutableMethodOf(it) }
        }
    if (readers.isEmpty()) throw PatchException("Hide search suggestions: no reader of the hybrid pages' storage.")
    return readers
}

/** The startup task that stores whether the coin's module is downloaded, and where its answer is boxed. */
internal fun coinPluginInstalledStoreMethod(): Pair<MutableMethod, Int> {
    val found = classDefByStrings(COIN_PLUGIN_INSTALLED_KEY).distinctBy { it.type }.flatMap { classDef ->
        classDef.methods.mapNotNull { method -> coinPluginInstalledStore(method)?.let { Triple(classDef, method, it) } }
    }
    val (classDef, method, index) = found.singleOrNull()
        ?: throw PatchException("Hide search suggestions: ${found.size} tasks store $COIN_PLUGIN_INSTALLED_KEY, not one.")
    return mutableClassDefBy(classDef).findMutableMethodOf(method) to index
}

/**
 * With search rewards hidden, the reader hands back what TikTok stores when the coin's module
 * isn't downloaded for the keys the extension names, and reads the file as before otherwise.
 */
internal fun MutableMethod.answerRewardsStorageOff() {
    requireLocals("Hide search suggestions", 1)
    addInstructionsWithLabels(
        0,
        """
            invoke-static/range {p1 .. p1}, $EXTENSION->rewardsStorageAnswer(Ljava/lang/String;)Ljava/lang/Object;
            move-result-object v0
            if-eqz v0, :morphe_rewards_storage_kept
            return-object v0
        """,
        ExternalLabel("morphe_rewards_storage_kept", getInstruction(0)),
    )
}

/**
 * Passes the stored answer through the switch, so hidden rewards are stored as not downloaded
 * and TikTok's own branch empties the touch points. The feature check before it, which can ask
 * for the download, still sees TikTok's answer.
 */
internal fun MutableMethod.askBeforeStoringCoinPluginInstalled(boxIndex: Int) {
    val loaded = getInstruction<FiveRegisterInstruction>(boxIndex).registerC
    addInstructions(
        boxIndex,
        """
            invoke-static/range {v$loaded .. v$loaded}, $EXTENSION->filterRewardsLoaded(Z)Z
            move-result v$loaded
        """,
    )
}
