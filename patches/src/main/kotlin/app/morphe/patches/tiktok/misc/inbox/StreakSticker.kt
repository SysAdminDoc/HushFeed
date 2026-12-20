/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.Method

internal const val STICKER_ITEM = "Lcom/ss/android/ugc/aweme/im/common/model/StickerItem;"

internal object StreakStickerFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf(STICKER_ITEM),
    custom = { method, _ ->
        method.implementation?.instructions?.any {
            it.getReference<MethodReference>()?.name == "getImStickerMessageService"
        } == true
    },
)

/** The compact chat send already supplies the application context and an unmodified StickerItem.
 * Follow its provider and dispatch, substituting the Saved tab origin and our send listener. */
internal fun stickerBridge(method: Method, listener: String, hasOrigin: (String) -> Boolean = { true }): String {
    fun moved(): Nothing = throw PatchException("Keep a streak going: sticker dispatch changed")
    val code = method.implementation?.instructions?.toList() ?: moved()
    val calls = code.mapNotNull { it.getReference<MethodReference>() }
    val fields = code.filter { it.opcode == Opcode.SGET_OBJECT }.mapNotNull { it.getReference<FieldReference>() }
    val service = calls.singleOrNull { it.name == "getImStickerMessageService" } ?: moved()
    val provider = calls.singleOrNull { it.returnType == service.definingClass && it.parameterTypes.isEmpty() } ?: moved()
    val api = fields.singleOrNull { it.type == provider.definingClass } ?: moved()
    val origin = fields.singleOrNull { it.name == "AUTO_CONSECUTIVE_SA_STICKERS" }?.type ?: moved()
    val send = calls.singleOrNull { it.definingClass == service.returnType && it.parameterTypes.size == 13 } ?: moved()
    val args = send.parameterTypes.map { it.toString() }
    if (send.returnType != "V" || args[0] != "Landroid/content/Context;" || args[1] != listener ||
        args[4] != STICKER_ITEM || args[8] != "Ljava/lang/String;" || args.last() != "Z" ||
        args.dropLast(1).any { !it.startsWith("L") } || !hasOrigin(origin)
    ) moved()
    val style = calls.singleOrNull {
        it.name == "<init>" && it.definingClass == args[5] && it.parameterTypes.size == 1 &&
            it.parameterTypes.first().startsWith("L")
    } ?: moved()
    return """
        sget-object p0, $api
        invoke-virtual {p0}, $provider
        move-result-object p0
        if-eqz p0, :missing
        invoke-interface {p0}, $service
        move-result-object p0
        if-eqz p0, :missing
        check-cast p2, $listener
        const/16 p3, 0x0
        sget-object p4, $origin->FAVOURITE_TAB_FAVOURITES:$origin
        check-cast p4, ${args[3]}
        check-cast p5, $STICKER_ITEM
        new-instance p6, ${args[5]}
        invoke-direct {p6, p3}, $style
        const/16 p7, 0x0
        const/16 p8, 0x0
        const/16 p10, 0x0
        const/16 p11, 0x0
        const/16 p12, 0x0
        const/16 p13, 0x0
        invoke-interface/range {p0 .. p13}, $send
        const/4 p0, 0x1
        return p0
        :missing
        const/4 p0, 0x0
        return p0
    """
}
