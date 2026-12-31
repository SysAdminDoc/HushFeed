/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.interaction.feedtoolbar

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.addInstructions
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val LITE_TOP_BAR = "Lapp/morphe/extension/tiktok/featurecontrols/LiteTopBar;"
private const val LIST = "Ljava/util/List;"

/** TikTok Lite's top bar takes its icons in two methods: one builds the bar, one adds to it later. */
internal const val LITE_ICON_LISTS = 2

/**
 * The item TikTok Lite describes a top bar icon with (`LX/K2h;` on 47.8.2, #860). It still names
 * itself, and its icon, when it's written out, which is also how the extension tells LIVE's.
 */
internal object LiteTopBarIconFingerprint : Fingerprint(
    name = "toString",
    returnType = "Ljava/lang/String;",
    parameters = listOf(),
    strings = listOf("TopAttachConfig(attachName="),
)

/** Whether [method] is one of the two the top bar (`LX/JnX;`) takes a list of [icon] items in. */
internal fun takesLiteTopBarIcons(method: Method, owner: ClassDef, icon: String): Boolean =
    method.returnType == "V" && method.parameterTypes.map(CharSequence::toString) == listOf(LIST) &&
        owner.superclass == "Landroid/widget/FrameLayout;" &&
        owner.fields.any { it.type == "Landroid/widget/HorizontalScrollView;" } &&
        method.implementation?.instructions?.any {
            it.opcode == Opcode.CHECK_CAST && it.getReference<TypeReference>()?.type == icon
        } == true

/** The bar takes its icon lists through the extension, which leaves LIVE's item out while the switch is on. */
internal fun MutableMethod.filterLiteTopBarIcons() {
    addInstructions(
        0,
        """
            invoke-static/range { p1 .. p1 }, $LITE_TOP_BAR->icons($LIST)$LIST
            move-result-object p1
        """,
    )
}

/** Finds both of the bar's icon lists before it writes to either. */
internal fun hookLiteLiveButton() {
    val icon = LiteTopBarIconFingerprint.classDef.type
    val lists = Fingerprint(
        returnType = "V",
        parameters = listOf(LIST),
        custom = { method, owner -> takesLiteTopBarIcons(method, owner, icon) },
    ).matchAllOrNull().orEmpty().map { it.method }
    if (lists.size != LITE_ICON_LISTS) {
        throw PatchException("Hide feed LIVE button on TikTok Lite: expected $LITE_ICON_LISTS icon lists, found ${lists.size}.")
    }
    lists.forEach { it.filterLiteTopBarIcons() }
}
