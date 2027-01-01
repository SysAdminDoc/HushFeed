/*
 * Copyright 2026 icysymmetra/tiktok-patches-for-morphe contributors
 * https://github.com/icysymmetra/tiktok-patches-for-morphe
 */
package app.morphe.patches.tiktok.misc.navigation

import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.packageMetadata
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.tiktok.misc.absettings.APP_AB_TYPED_OBJECT
import app.morphe.patches.tiktok.misc.absettings.appAbClass
import app.morphe.patches.tiktok.misc.absettings.methodsOfShape
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.isTikTokLite
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.misc.theme.declaredVersions
import app.morphe.patches.tiktok.shared.callThroughLocals
import app.morphe.patches.tiktok.shared.objectIn
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.patches.tiktok.shared.valueIn
import app.morphe.util.addInstructionsAtControlFlowLabel
import app.morphe.util.classesCalling
import app.morphe.util.classesCallingMethods
import app.morphe.util.findMutableMethodOf
import app.morphe.util.getReference
import app.morphe.util.numberOfParameterRegisters
import app.morphe.util.returnEarly
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val TOP_TAB_LAYOUT_ABILITY =
    "Lcom/ss/android/ugc/aweme/homepage/ui/view/tab/top/TopTabLayoutAbility;"

private const val EXTENSION_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/navigation/NavigationTabsFilter;"
private const val TAB_BADGES_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/navigation/TabBadges;"
private const val FEED_REFRESH_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/navigation/FeedRefresh;"
private const val FEED_LOCK_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/wellbeing/FeedLock;"
private const val START_PAGE_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/navigation/StartPage;"
private const val BACK_EXIT_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/navigation/BackExit;"
private const val FEED_BUTTONS_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/navigation/FeedButtons;"
private const val PROFILE_TAB_WATCH_HISTORY_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/navigation/ProfileTabWatchHistory;"
private const val BOTTOM_TAB_ICONS_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/navigation/BottomTabIcons;"
private const val DISCOVER_TAB_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/navigation/DiscoverTab;"
private const val ADDED_TOP_TABS_CLASS_DESCRIPTOR = "Lapp/morphe/extension/tiktok/navigation/AddedTopTabs;"

/** A method reference the way smali writes it after the invoke's registers. */
private fun com.android.tools.smali.dexlib2.iface.reference.MethodReference.smali(): String =
    "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

/** A field reference the way smali writes it after the instruction's registers. */
private fun com.android.tools.smali.dexlib2.iface.reference.FieldReference.smali(): String =
    "$definingClass->$name:$type"

internal fun isTopTabLayoutConstructor(method: com.android.tools.smali.dexlib2.iface.Method): Boolean =
    method.definingClass == TOP_TAB_LAYOUT_ABILITY &&
        method.name == "<init>" &&
        method.returnType == "V" &&
        method.parameterTypes.size == 2 &&
        method.parameterTypes[0].startsWith("L") &&
        method.parameterTypes[1] == "Landroid/widget/FrameLayout;"

private object TopTabLayoutConstructorFingerprint : app.morphe.patcher.Fingerprint(
    definingClass = TOP_TAB_LAYOUT_ABILITY,
    returnType = "V",
    custom = { method, _ -> isTopTabLayoutConstructor(method) },
)

/**
 * TikTok's Back on the start page's terms (#360). The tab Back starts on goes to the start page;
 * on the tab the app opens on, the start page puts the app in the background and answers the
 * guide check yes, so TikTok's handler ends there; from another tab, its "HOME" becomes that tab.
 */
internal fun MutableMethod.answerBackWithStartPage() {
    val back = backPress()
        ?: throw PatchException("Feed tab navigation: TikTok's Back no longer names its tab and switches to Home where it did.")
    // Latest first, so the earlier indexes still point where they did.
    addInstructions(
        back.homeAt,
        """
            invoke-static/range {v${back.home} .. v${back.home}}, $START_PAGE_CLASS_DESCRIPTOR->backTab(Ljava/lang/String;)Ljava/lang/String;
            move-result-object v${back.home}
        """,
    )
    addInstructions(
        back.handledAt,
        """
            invoke-static/range {v${back.handled} .. v${back.handled}}, $START_PAGE_CLASS_DESCRIPTOR->leaveOnBack(I)I
            move-result v${back.handled}
        """,
    )
    addInstruction(
        back.namedAt,
        "invoke-static/range {v${back.tag} .. v${back.tag}}, $START_PAGE_CLASS_DESCRIPTOR->backPressedOn(Ljava/lang/String;)V",
    )
}

/**
 * Exit with one Back (#489) in TikTok's press-twice-to-quit check: every Back reads as one past
 * the gap, so the check never quits on its own, and its "Tap again to exit" toast is skipped the
 * way TikTok skips it for a finishing activity. The start page then leaves from Home. BackExit
 * hands both answers back untouched while the switch is off.
 */
internal fun MutableMethod.leaveOnFirstBack() {
    val back = backAgain()
        ?: throw PatchException("Feed tab navigation: TikTok's press-twice-to-quit check no longer reads where it did.")
    // Latest first, so the earlier indexes still point where they did.
    addInstructions(
        back.toastAt,
        """
            invoke-static/range {v${back.finishing} .. v${back.finishing}}, $BACK_EXIT_CLASS_DESCRIPTOR->skipAgainToast(I)I
            move-result v${back.finishing}
        """,
    )
    addInstructions(
        back.firstBackAt,
        """
            invoke-static/range {v${back.compared} .. v${back.compared}}, $BACK_EXIT_CLASS_DESCRIPTOR->pastTheGap(I)I
            move-result v${back.compared}
        """,
    )
}

/** Each answer of the LIVE button's bottom tab check goes through [EXTENSION_CLASS_DESCRIPTOR] on its way out. */
internal fun app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.answerLiveBottomTab() {
    val returns = implementation!!.instructions.withIndex()
        .filter { it.value.opcode == Opcode.RETURN }
        .map { it.index }
    if (returns.isEmpty()) throw PatchException("Feed tab navigation: $definingClass->$name never returns.")
    returns.asReversed().forEach { returnIndex ->
        val register = (implementation!!.instructions[returnIndex] as OneRegisterInstruction).registerA
        addInstructionsAtControlFlowLabel(
            returnIndex,
            """
                invoke-static/range {v$register .. v$register}, $EXTENSION_CLASS_DESCRIPTOR->liveHasBottomTab(Z)Z
                move-result v$register
            """,
        )
    }
}

/**
 * Answer every one of the button's LIVE top-tab comparisons from the filtered tab model, by
 * taking the mode where it is read. 47.0.3 reads it right before comparing it with the two LIVE
 * modes; 47.1.3 reads it at the top of the method and compares it twice, once for a diagnostic
 * reason list and once for the button itself.
 */
internal fun app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.answerLiveTopTabMode() {
    val read = liveTopTabModeRead()
        ?: throw PatchException("Feed tab navigation: the LIVE button's top-tab mode read moved.")
    addInstructions(
        read.index + 1,
        """
            invoke-static/range {v${read.register} .. v${read.register}}, $EXTENSION_CLASS_DESCRIPTOR->liveTopTabMode(Ljava/lang/String;)Ljava/lang/String;
            move-result-object v${read.register}
        """,
    )
}

/** The LIVE top-tab modes the corner button compares TikTok's mode with. */
internal val LIVE_TOP_TAB_MODES = setOf("live_tab_single", "live_tab_double")

/** Where the mode string lands: the move-result-object at [index], into [register]. */
internal class LiveTopTabModeRead(val index: Int, val register: Int)

/**
 * The read every comparison with a LIVE mode compares, or null when the method no longer has
 * that shape: each mode loaded and handed straight to a static boolean equality check with one
 * other register, the same register in every check, last written by the move-result-object of
 * a call returning a String, and not written again before the last check.
 */
internal fun com.android.tools.smali.dexlib2.iface.Method.liveTopTabModeRead(): LiveTopTabModeRead? {
    val instructions = implementation?.instructions?.toList() ?: return null
    val compared = mutableSetOf<Int>()
    val modes = mutableSetOf<String>()
    var first = -1
    var last = -1
    for ((index, instruction) in instructions.withIndex()) {
        if (instruction.opcode != Opcode.CONST_STRING && instruction.opcode != Opcode.CONST_STRING_JUMBO) continue
        val mode = instruction.getReference<StringReference>()?.string
        if (mode !in LIVE_TOP_TAB_MODES) continue
        val constant = (instruction as OneRegisterInstruction).registerA
        val check = instructions.getOrNull(index + 1) as? FiveRegisterInstruction ?: return null
        val callee = instructions[index + 1].getReference<MethodReference>() ?: return null
        if (check.opcode != Opcode.INVOKE_STATIC || check.registerCount != 2 || callee.returnType != "Z" ||
            callee.parameterTypes.size != 2
        ) {
            return null
        }
        val other = when (constant) {
            check.registerD -> check.registerC
            check.registerC -> check.registerD
            else -> return null
        }
        compared += other
        modes += mode!!
        if (first < 0) first = index
        last = index + 1
    }
    if (modes != LIVE_TOP_TAB_MODES || compared.size != 1) return null
    val register = compared.single()
    val read = (first - 1 downTo 0).firstOrNull { instructions[it].writes(register) } ?: return null
    if (read < 1 || instructions[read].opcode != Opcode.MOVE_RESULT_OBJECT ||
        instructions[read - 1].getReference<MethodReference>()?.returnType != "Ljava/lang/String;"
    ) {
        return null
    }
    if ((read + 1..last).any { instructions[it].writes(register) }) return null
    return LiveTopTabModeRead(read, register)
}

/** Whether the instruction writes [register], as itself or as the high half of a wide pair. */
internal fun com.android.tools.smali.dexlib2.iface.instruction.Instruction.writes(register: Int): Boolean {
    val target = (this as? OneRegisterInstruction)?.registerA ?: return false
    return (opcode.setsRegister() && target == register) || (opcode.setsWideRegister() && target + 1 == register)
}

/**
 * Every value the typed getter returns passes the extension with its key, which hands back the
 * bottom bar layout with Discover in it when the switch is on and anything else untouched. The
 * key (p1) and the value are only read, right before the return.
 */
internal fun MutableMethod.offerDiscoverTab() {
    val implementation = implementation
        ?: throw PatchException("Feed tab navigation: the typed App AB object getter has no implementation.")
    implementation.instructions.withIndex()
        .filter { (_, instruction) -> instruction.opcode == Opcode.RETURN_OBJECT }
        .map { (index, instruction) -> index to (instruction as OneRegisterInstruction).registerA }
        .asReversed()
        .forEach { (index, register) ->
            val call = callThroughLocals(
                "Feed tab navigation",
                "invoke-static",
                "$DISCOVER_TAB_CLASS_DESCRIPTOR->apply(Ljava/lang/String;Ljava/lang/Object;)Ljava/lang/Object;",
                objectIn("p1"),
                objectIn("v$register"),
            )
            addInstructionsAtControlFlowLabel(index, "$call\nmove-result-object v$register")
        }
}

/** Every bar TikTok fills passes the extension, which adds the tabs that lost the second spot. */
internal fun MutableMethod.offerMoreBottomTabs() {
    val implementation = implementation
        ?: throw PatchException("Feed tab navigation: the bottom bar's list has no implementation.")
    implementation.instructions.withIndex()
        .filter { (_, instruction) -> instruction.opcode == Opcode.RETURN_OBJECT }
        .map { (index, instruction) -> index to (instruction as OneRegisterInstruction).registerA }
        .asReversed()
        .forEach { (index, register) ->
            val call = callThroughLocals(
                "Feed tab navigation",
                "invoke-static",
                "$DISCOVER_TAB_CLASS_DESCRIPTOR->addTabs(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",
                objectIn("p0"),
                objectIn("p1"),
                objectIn("v$register"),
            )
            addInstructionsAtControlFlowLabel(
                index,
                "$call\nmove-result-object v$register\ncheck-cast v$register, Lkotlin/Pair;",
            )
        }
}

/** The list TikTok makes the row above the feed from passes the extension, which adds the tabs asked for. */
internal fun MutableMethod.offerMoreTopTabs() {
    val list = topTabListAt()
        ?: throw PatchException("Feed tab navigation: the row above the feed no longer copies its list once.")
    val maker = implementation!!.registerCount - numberOfParameterRegisters
    if (maxOf(maker, list.register) > 15) {
        throw PatchException("Feed tab navigation: the top tabs' registers are past v15.")
    }
    addInstruction(
        list.filledAt,
        "invoke-static { p0, v${list.register} }, $ADDED_TOP_TABS_CLASS_DESCRIPTOR->addTo(Ljava/lang/Object;Ljava/util/List;)V",
    )
}

/** Every `return` of a boolean or int method passes through [target], which hands back the answer. */
internal fun MutableMethod.answerThrough(target: String) {
    val implementation = implementation
        ?: throw PatchException("Feed tab navigation: $name has no implementation.")
    implementation.instructions.withIndex()
        .filter { (_, instruction) -> instruction.opcode == Opcode.RETURN }
        .map { (index, instruction) -> index to (instruction as OneRegisterInstruction).registerA }
        .asReversed()
        .forEach { (index, register) ->
            val call = callThroughLocals(
                "Feed tab navigation",
                "invoke-static",
                target,
                valueIn("v$register"),
            )
            addInstructionsAtControlFlowLabel(index, "$call\nmove-result v$register")
        }
}

/** A picked icon set answers before TikTok reads its experiment; no pick leaves the read alone. */
internal fun MutableMethod.offerBottomTabIcons() {
    requireLocals("Feed tab navigation", 1)
    addInstructionsWithLabels(
        0,
        """
            invoke-static {}, $BOTTOM_TAB_ICONS_CLASS_DESCRIPTOR->version()I
            move-result v0
            if-ltz v0, :tiktok
            invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
            move-result-object v0
            return-object v0
        """,
        ExternalLabel("tiktok", getInstruction(0)),
    )
}

@Suppress("unused")
val feedTabNavigationPatch = bytecodePatch(
    name = "Feed tab navigation",
    description = "Lets you hide feed and bottom tabs you don't use, put Discover, Community or Shop in the " +
        "bottom bar and Friends, Community, Shop, STEM or Nearby in the top tabs, rename the bottom tabs, " +
        "pick the bottom bar's icons and height, " +
        "choose the tab TikTok opens on, stop For You reloading when you tap Home and hold " +
        "Profile to open your Watch history. In TikTok Lite, it can hide feed and bottom tabs and put " +
        "Search in place of Explore. Starts off, " +
        "except holding Home to open Hushfeed settings. Find it in Hushfeed settings > Feed tabs.",
    default = true,
) {
    category("Settings")
    dependsOn(settingsPatch, sharedExtensionPatch)

    compatibleWith(*AppCompatibilities.tiktokAndLite())

    execute {
        // TikTok Lite (#629) has its own two tab lists and none of the hooks below: both lists go
        // through the same filter and switches as TikTok's, with For You, Home and Me kept.
        // Its Explore tab can open search instead (#860).
        if (isTikTokLite(packageMetadata.packageName)) {
            LiteTopTabsFingerprint.method.filterLiteTopTabs()
            LiteBottomTabsFingerprint.method.filterLiteBottomTabs()
            hookLiteSearchTab()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableLiteFeedTabs()V",
            )
            return@execute
        }
        // The bottom tab names are found before anything is written, since a patch that fails
        // part way keeps what it wrote. On a declared build BottomTabLabelsAnchorsTest holds
        // them, so a miss there fails the patch; on any other build it leaves just the names out.
        val labelSites = try {
            bottomTabLabelSites(classDefBy(TabCountDotVisibilityFingerprint.method.definingClass)) {
                classDefByOrNull(it)
            }
        } catch (problem: PatchException) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[Feed tab navigation] Left out the bottom tab names on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The bottom bar's layout is a gate TikTok parses into a class (`tab_fcp_config_v2`, #98),
        // so the Discover tab rides on the App AB class's typed object getter. Same rule as above.
        val typedAbGetters = try {
            appAbClass().methodsOfShape(APP_AB_TYPED_OBJECT, "Feed tab navigation typed App AB object getter")
        } catch (problem: PatchException) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[Feed tab navigation] Left out the Discover tab on ${packageMetadata.versionName}: ${problem.message}")
            emptyList()
        }
        // The bottom bar's size, read in several places that all have to agree. Same rule as above.
        val barHeightSites = try {
            val sites = bottomBarHeightSites({ classDefByOrNull(it) }) { targets ->
                val types = if (targets.all { "->" in it }) classesCallingMethods(targets) else classesCalling(targets)
                types.mapNotNull { classDefByOrNull(it) }
            }
            sites to barCellConstructor(classDefBy(TabCountDotVisibilityFingerprint.method.definingClass))
        } catch (problem: PatchException) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[Feed tab navigation] Left out the bottom bar height on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The settings' pictures of the original icons. BottomTabPicturesAnchorTest holds them.
        val tabPictures = tabPictures({ classDefByOrNull(it) }) { target ->
            classesCallingMethods(listOf(target)).mapNotNull { classDefByOrNull(it) }
        }
        if (tabPictures.isEmpty() && packageMetadata.versionName in declaredVersions()) {
            throw PatchException("Feed tab navigation: the bottom tabs no longer load their icons the same way.")
        }
        // Exit with one Back (#489) answers TikTok's press-twice-to-quit check. Same rule as
        // above: BackAgainAnchorsTest holds it on a declared build.
        val backAgain = try {
            BackAgainFingerprint.method
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[Feed tab navigation] Left out Exit with one Back on ${packageMetadata.versionName}: ${problem.message}")
            null
        }

        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableFeedNavigation()V",
        )

        // One method answering to both scenes would take both hooks and leave the other list
        // unfiltered, with nothing failing.
        if (TopTabModelListFingerprint.method.name == BottomTabModelListFingerprint.method.name) {
            throw PatchException(
                "Feed tab navigation: both tab lists resolved to " +
                    "${TopTabModelListFingerprint.method.name}.",
            )
        }

        // The feed's LIVE button hides itself while LIVE has a bottom tab, reading TikTok's own
        // list, so a LIVE tab taken off the bar here took the button with it (issue #28).
        LiveBottomTabCheckFingerprint.method.answerLiveBottomTab()
        LiveTopTabModeFingerprint.method.answerLiveTopTabMode()

        TopTabModelListFingerprint.method.let { method ->
            val returnIndices = method.implementation!!.instructions.withIndex()
                .filter { it.value.opcode == Opcode.RETURN_OBJECT }
                .map { it.index }

            returnIndices.asReversed().forEach { returnIndex ->
                val register = (method.implementation!!.instructions[returnIndex] as OneRegisterInstruction).registerA
                method.addInstructionsAtControlFlowLabel(
                    returnIndex,
                    """
                        invoke-static/range {v$register .. v$register}, $EXTENSION_CLASS_DESCRIPTOR->filterTopTabs(Ljava/util/List;)Ljava/util/List;
                        move-result-object v$register
                    """,
                )
            }
        }

        BottomTabModelListFingerprint.method.let { method ->
            val returnIndices = method.implementation!!.instructions.withIndex()
                .filter { it.value.opcode == Opcode.RETURN_OBJECT }
                .map { it.index }

            returnIndices.asReversed().forEach { returnIndex ->
                val register = (method.implementation!!.instructions[returnIndex] as OneRegisterInstruction).registerA
                method.addInstructionsAtControlFlowLabel(
                    returnIndex,
                    """
                        invoke-static/range {v$register .. v$register}, $EXTENSION_CLASS_DESCRIPTOR->filterBottomTabs(Ljava/util/List;)Ljava/util/List;
                        move-result-object v$register
                    """,
                )
            }
        }

        TopTabLayoutConstructorFingerprint.method.let { method ->
            val returns = method.implementation!!.instructions.withIndex()
                .filter { it.value.opcode == Opcode.RETURN_VOID }
                .map { it.index }
            val returnIndex = returns.singleOrNull()
                ?: throw PatchException(
                    "Feed tab navigation: expected one TopTabLayoutAbility constructor return, " +
                        "found ${returns.size}.",
                )
            method.addInstruction(
                returnIndex,
                "invoke-static {p1}, $EXTENSION_CLASS_DESCRIPTOR->" +
                    "installLoneForYouHeaderHider(Landroid/view/View;)V",
            )
        }

        // The unread badges on the bottom tabs (the red count on Inbox, the dot on Profile):
        // every show of either passes through the tab icon's own setter, so the visibility is
        // answered there, and a repeated native update cannot bring a hidden badge back.
        val countSetter = TabCountDotVisibilityFingerprint.method
        val dotSetter = TabDotVisibilityFingerprint.match(classDefBy(countSetter.definingClass)).method
        val icon = mutableClassDefBy(countSetter.definingClass)
        check(icon.methods.any { it.name == "getCountDotView" } && icon.methods.any { it.name == "getRedDotVIew" }) {
            "Feed tab navigation: ${icon.type} has no badge views, so it is not the tab icon."
        }
        listOf(countSetter to "countDotVisibility", dotSetter to "tabDotVisibility").forEach { (setter, hook) ->
            setter.addInstructions(
                0,
                """
                    invoke-static/range {p1 .. p1}, $TAB_BADGES_CLASS_DESCRIPTOR->$hook(I)I
                    move-result p1
                """,
            )
        }
        // #558: the kinds of notification picked under Inbox leave the red count, the dot and the
        // bubble. The tab badge show hands its three numbers through the extension with TikTok's
        // own counts by notice group, and each of the bubble's slots its count where its four
        // paths meet. Both sites are found before the bubble's early return moves its indexes;
        // on a build where either is missing, neither is hooked and the row stays hidden.
        val badgeShow = InboxTabBadgeShowFingerprint.methodOrNull
        val badgeSite = badgeShow?.tabBadgeSite()
        val countMaps = badgeSite?.let { classDefByOrNull(it.manager) }?.let(::noticeCountMaps)
        val slotSite = InboxNoticeBubbleFingerprint.method.bubbleSlotSite()
        if (badgeShow != null && badgeSite != null && countMaps != null && slotSite != null) {
            badgeShow.addInstructions(badgeSite.insertAt, badgeSite.smali(countMaps))
            InboxNoticeBubbleFingerprint.method.addInstructionsAtControlFlowLabel(slotSite.index, slotSite.smali())
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableBadgeKinds()V",
            )
        }

        // The bubble over Inbox counting new likes, followers and who's LIVE, which TikTok floats
        // up when it opens (#170). It goes with the badges: its show returns before it starts, but
        // after the manager's lazy setup, which the Inbox tab's own count needs (#717).
        InboxNoticeBubbleFingerprint.method.apply {
            requireLocals("Feed tab navigation", 1)
            val start = bubbleGuardIndex()
            addInstructionsWithLabels(
                start,
                """
                    invoke-static {}, $TAB_BADGES_CLASS_DESCRIPTOR->hideInboxBubble()Z
                    move-result v0
                    if-eqz v0, :bubble
                    return-void
                """,
                ExternalLabel("bubble", getInstruction(start)),
            )
        }

        // The names under the bottom tab icons: the icon reports its tab's tag when it is built,
        // and its name view once the tab logic has made it. The extension holds that view to the
        // switches from then on, however each kind of tab writes its name.
        labelSites?.let { sites ->
            icon.methods.mutableCopyOf(sites.constructor).reportBottomTab(sites.tag)
            mutableClassDefBy(sites.labelSetter.definingClass).methods.mutableCopyOf(sites.labelSetter)
                .reportBottomTabLabel(sites)
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableBottomTabLabels()V",
            )
        }

        val iconVersion = if (packageMetadata.versionName in declaredVersions()) {
            BottomTabIconVersionFingerprint.method
        } else {
            BottomTabIconVersionFingerprint.methodOrNull
        }
        iconVersion?.let { getter ->
            getter.offerBottomTabIcons()
            mutableClassDefBy(BOTTOM_TAB_PICTURES_EXTENSION).methods.single { it.name == "loadedByTikTok" }
                .returnEarly(tabPictures.joinToString(";"))
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableBottomTabIcons()V",
            )
        }

        barHeightSites?.let { (sites, cellConstructor) ->
            sites.hooksByMethod().forEach { (site, hooks) ->
                mutableClassDefBy(site.first).findMutableMethodOf(site.second).addBottomBarHooks(hooks)
            }
            mutableClassDefBy(sites.navHeight.owner).findMutableMethodOf(sites.navHeight.method)
                .adjustNavHeight(sites.navHeight)
            // TikTok pins each tab's icon to its top and name to its bottom, which meet on a
            // shorter bar unless both shrink with it, and drift apart on a taller one.
            icon.methods.mutableCopyOf(cellConstructor).holdBarCellContent()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableBottomBarHeight()V",
            )
        }

        if (typedAbGetters.isNotEmpty()) {
            typedAbGetters.forEach { it.offerDiscoverTab() }
            // The layout only offers the tabs. Each Friends tab also asks a check of its own (#98).
            val declared = packageMetadata.versionName in declaredVersions()
            listOf(
                FriendsOnTopFingerprint to "friendsOnTop(Z)Z",
                FriendsTopIndexFingerprint to "friendsTopIndex(I)I",
                FriendsBottomTabEnableFingerprint to "friendsInBottomBar(Z)Z",
                SavedTabsFingerprint to "useSavedTabs(Z)Z",
            ).forEach { (fingerprint, answer) ->
                val method = if (declared) fingerprint.method else fingerprint.methodOrNull
                method?.answerThrough("$DISCOVER_TAB_CLASS_DESCRIPTOR->$answer")
            }
            // So do both Shop tabs, along with the two dozen places that ask where Shop is (#772).
            val shop = ShopInBottomBarFingerprint.methodOrNull?.let { bottom ->
                ShopOnTopFingerprint.methodOrNull?.let { top -> shopChecks(bottom, top) { classDefByOrNull(it) } }
            }
            if (declared && shop == null) {
                throw PatchException("Feed tab navigation: the Shop tabs no longer share one account check.")
            }
            shop?.answers()?.forEach { (check, answer) ->
                mutableClassDefBy(check.definingClass).methods.single {
                    it.name == check.name && it.returnType == "Z" && it.parameterTypes.isEmpty()
                }.answerThrough("$DISCOVER_TAB_CLASS_DESCRIPTOR->$answer")
            }
            // Community's two tabs ask the same way, each through one check a dozen other places ask too.
            listOf(
                CommunityBottomTabEnableFingerprint to "communityInBottomBar(Z)Z",
                CommunityTopTabEnableFingerprint to "communityOnTop(Z)Z",
            ).forEach { (fingerprint, answer) ->
                val check = fingerprint.methodOrNull?.onlyCheck()
                if (declared && check == null) {
                    throw PatchException("Feed tab navigation: a Community tab no longer asks one check.")
                }
                check?.let {
                    mutableClassDefBy(it.definingClass).methods.single { method ->
                        method.name == it.name && method.returnType == "Z" && method.parameterTypes.isEmpty()
                    }.answerThrough("$DISCOVER_TAB_CLASS_DESCRIPTOR->$answer")
                }
            }
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableDiscoverTab()V",
            )
            // The bar shows one tab of a spot, so the others asked for go on it once it's filled.
            val bottomTabs = if (declared) BottomTabsFingerprint.method else BottomTabsFingerprint.methodOrNull
            bottomTabs?.let { method ->
                // On a build nobody declared, a bar filled some other way leaves the extra tabs off.
                val calls = method.bottomTabCalls()
                if (calls == null && declared) {
                    throw PatchException("Feed tab navigation: the bottom bar no longer fills itself the same way.")
                }
                calls?.let { found ->
                    val extension = mutableClassDefBy(DISCOVER_TAB_CLASS_DESCRIPTOR)
                    val bodies = found.bodies()
                    extension.methods.single { it.name == "bottomTab" }.addInstructions(0, bodies.getValue("bottomTab"))
                    extension.methods.single { it.name == "bottomTabButton" }
                        .addInstructions(0, bodies.getValue("bottomTabButton"))
                    method.offerMoreBottomTabs()
                    SettingsStatusLoadFingerprint.method.addInstruction(
                        0,
                        "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableSeveralBottomTabs()V",
                    )
                }
            }
        }

        // Tabs TikTok left out of the row above the feed (#867). The Community and Shop checks above
        // give each a place in one of the two rows, so this needs them.
        val topTabs = if (packageMetadata.versionName in declaredVersions()) TopTabsFingerprint.method else TopTabsFingerprint.methodOrNull
        if (typedAbGetters.isNotEmpty() && topTabs != null) {
            val calls = classDefBy(topTabs.definingClass).topTabCalls()
            if (calls == null && packageMetadata.versionName in declaredVersions()) {
                throw PatchException("Feed tab navigation: the row above the feed no longer looks its tabs up the same way.")
            }
            calls?.let {
                mutableClassDefBy(ADDED_TOP_TABS_CLASS_DESCRIPTOR).methods.single { stub -> stub.name == "topTab" }
                    .addInstructions(0, it.body())
                topTabs.offerMoreTopTabs()
                SettingsStatusLoadFingerprint.method.addInstruction(
                    0,
                    "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableAddedTopTabs()V",
                )
            }
        }

        // A Home tap or a For You tab tap asks the For You fragment's refresh with its trigger. A
        // kept tap ends the way TikTok ends a refresh that arrives mid-load: the spinner stops,
        // the refresh-end event goes out (it turns the Home icon back from its refresh arrow),
        // and the answer is TikTok's own "handled".
        val ending = ForYouRefreshFingerprint.method.refreshEnding()
            ?: throw PatchException("Feed tab navigation: the For You refresh no longer ends a refresh it skips.")
        ForYouRefreshFingerprint.method.apply {
            requireLocals("Feed tab navigation", 2)
            addInstructionsWithLabels(
                0,
                """
                    invoke-static/range {p1 .. p1}, $FEED_REFRESH_CLASS_DESCRIPTOR->allowRefresh(Ljava/lang/Object;)Z
                    move-result v0
                    if-nez v0, :refresh
                    invoke-virtual {p0}, ${ending.panelGetter.smali()}
                    move-result-object v0
                    if-eqz v0, :panel_done
                    const/4 v1, 0x0
                    invoke-interface {v0, v1}, $REFRESH_ABILITY->setRefreshing(Z)V
                    :panel_done
                    new-instance v0, ${ending.eventInit.definingClass}
                    invoke-direct {v0}, ${ending.eventInit.smali()}
                    invoke-static {v0}, ${ending.post.smali()}
                    const/4 v0, 0x1
                    return v0
                """,
                ExternalLabel("refresh", getInstruction(0)),
            )
        }

        // TikTok's own reloads come to the same refresh through the fragment's wrapper with the
        // Home-tap trigger. The wrapper says so right before each call, so the tap switch lets them
        // through. A branch can land on the call itself, hence the label move.
        ForYouRefreshWrapperFingerprint.method.apply {
            val refresh = ForYouRefreshFingerprint.method
            val calls = implementation!!.instructions.withIndex().filter { (_, instruction) ->
                instruction.opcode == Opcode.INVOKE_VIRTUAL &&
                    instruction.getReference<MethodReference>()?.let {
                        it.definingClass == refresh.definingClass && it.name == refresh.name &&
                            it.parameterTypes.map(CharSequence::toString) == refresh.parameterTypes.map(CharSequence::toString)
                    } == true
            }.map { it.index }
            if (calls.isEmpty()) throw PatchException("Feed tab navigation: the refresh wrapper no longer calls the refresh.")
            calls.asReversed().forEach { index ->
                addInstructionsAtControlFlowLabel(index, "invoke-static {}, $FEED_REFRESH_CLASS_DESCRIPTOR->refreshFromWrapper()V")
            }
        }

        // Refresh For You in a held Home tab's menu (#790) goes through that wrapper too, on the
        // page TikTok put up last. p1 is the stub's spare argument, so the body needs no register
        // the compiled stub may lack.
        mutableClassDefBy(FOR_YOU_FRAGMENT).methods.single { it.name == "onViewCreated" }.addInstruction(
            0,
            "invoke-static/range {p0 .. p0}, $FEED_REFRESH_CLASS_DESCRIPTOR->forYouIs(Ljava/lang/Object;)V",
        )
        mutableClassDefBy(FEED_REFRESH_CLASS_DESCRIPTOR).methods.single { it.name == "startRefresh" }.addInstructions(
            0,
            """
                check-cast p0, $FOR_YOU_FRAGMENT
                const/4 p1, 0x1
                invoke-virtual { p0, p1 }, $FOR_YOU_FRAGMENT->${ForYouRefreshWrapperFingerprint.method.name}(Z)Z
                move-result p1
                return p1
            """,
        )

        // A pull down is kept at the refresh panel's pull listener, before it asks the fragment
        // to refresh and before it tells the feed and the fragment's other refresh listeners, any
        // of which loads the feed. The listener reads its fragment the same way to begin with.
        PullRefreshListenerFingerprint.method.apply {
            requireLocals("Feed tab navigation", 2)
            val reads = pullPanelReads()
                ?: throw PatchException("Feed tab navigation: the pull listener no longer reads its fragment.")
            addInstructionsWithLabels(
                0,
                """
                    iget-object v0, p0, ${reads.panel.smali()}
                    invoke-virtual {v0}, ${reads.context.smali()}
                    move-result-object v1
                    iget-object v1, v1, ${reads.fragment.smali()}
                    invoke-static {v1}, $FEED_REFRESH_CLASS_DESCRIPTOR->keepPull(Ljava/lang/Object;)Z
                    move-result v1
                    if-eqz v1, :pull
                    const/4 v1, 0x0
                    invoke-virtual {v0, v1}, $REFRESH_PANEL->setRefreshing(Z)V
                    new-instance v0, ${ending.eventInit.definingClass}
                    invoke-direct {v0}, ${ending.eventInit.smali()}
                    invoke-static {v0}, ${ending.post.smali()}
                    return-void
                """,
                ExternalLabel("pull", getInstruction(0)),
            )
        }

        // Ahead of that the pull layout asks whether a pull may start at all. Answered no on For You,
        // the spinner never comes down and Home never turns to its refresh arrow (#761).
        FeedPullStartFingerprint.method.apply {
            val returns = implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN }.map { it.index }
            if (returns.isEmpty()) throw PatchException("Feed tab navigation: the pull layout no longer answers whether a pull may start.")
            returns.asReversed().forEach { index ->
                val answer = getInstruction<OneRegisterInstruction>(index).registerA
                addInstructionsAtControlFlowLabel(
                    index,
                    """
                        invoke-static {v$answer, p0}, $FEED_REFRESH_CLASS_DESCRIPTOR->pullMayStart(ZLandroid/view/View;)Z
                        move-result v$answer
                    """,
                )
            }
        }

        // The tab a cold start opens on. TikTok's main activity works it out as it is created and
        // every path meets at one comparison with "HOME"; the start page answers there, so the
        // steps TikTok takes for a start on that tab (the splash theme put back, the handlers it
        // uses when a notification opens Friends, Inbox or Profile) run on the answer.
        ColdStartTabFingerprint.method.apply {
            val start = coldStartTab()
                ?: throw PatchException("Feed tab navigation: the main activity no longer works out its first tab where it did.")
            val savedState = implementation!!.registerCount - 1
            if (maxOf(start.activity, start.tag, savedState) > 15) {
                throw PatchException("Feed tab navigation: the first tab's registers are past v15.")
            }
            addInstructions(
                start.insertAt,
                """
                    invoke-static {v${start.activity}, v${start.tag}, p1}, $START_PAGE_CLASS_DESCRIPTOR->coldStartTag(Landroid/app/Activity;Ljava/lang/String;Landroid/os/Bundle;)Ljava/lang/String;
                    move-result-object v${start.tag}
                """,
            )
        }

        // A link that reaches the running app. The feed lock lets the one video it opens through,
        // so it reads the intent first thing: p1 is the Intent and nothing has touched it yet.
        MainNewIntentFingerprint.method.addInstruction(
            0,
            "invoke-static/range { p1 .. p1 }, $FEED_LOCK_CLASS_DESCRIPTOR->onNewIntent(Landroid/content/Intent;)V",
        )

        // The feed tab across the top a start opens on. The home pager picks it as its view is
        // built, from TikTok's home page service or else "For You", and switches to it by its tag;
        // a jump lands on that switch when the service has no answer, so the ask goes on its label.
        FirstTopTabFingerprint.method.apply {
            val first = firstTopTab()
                ?: throw PatchException("Feed tab navigation: the home pager no longer picks its first tab where it did.")
            addInstructionsAtControlFlowLabel(
                first.switchAt,
                """
                    invoke-static/range {v${first.tag} .. v${first.tag}}, $START_PAGE_CLASS_DESCRIPTOR->firstTopTab(Ljava/lang/String;)Ljava/lang/String;
                    move-result-object v${first.tag}
                """,
            )
        }

        // Home's default page, where the pager moves once the first frame is up. TikTok takes
        // Following there when its own "change follow tab" preference is on for a signed-in
        // account; the start page answers that preference right after a start from the icon.
        DefaultPageFingerprint.method.apply {
            val choice = followTabChoice()
                ?: throw PatchException("Feed tab navigation: the home pager no longer reads its Following default where it did.")
            addInstructions(
                choice.insertAt,
                """
                    invoke-static/range {v${choice.register} .. v${choice.register}}, $START_PAGE_CLASS_DESCRIPTOR->followingFirst(Z)Z
                    move-result v${choice.register}
                """,
            )
        }

        // Back from a bottom tab: TikTok sends it to For You, which a start page away from the
        // feed is there to keep out of sight. It goes to the start tab instead, and leaves the app
        // from there.
        BackPressFingerprint.method.answerBackWithStartPage()
        // TikTok asks its press-twice-to-quit check before that handler, so with Exit with one
        // Back on, the first Back on Home reaches the start page instead of a toast.
        if (backAgain != null) {
            backAgain.leaveOnFirstBack()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableExitWithOneBack()V",
            )
        }

        // TikTok's feed button row (play and pause, previous, next) shows only while a screen reader
        // with touch exploration runs. Its check answers yes first when the switch is on.
        FeedButtonsGateFingerprint.method.apply {
            requireLocals("Feed tab navigation", 1)
            addInstructionsWithLabels(
                0,
                """
                    invoke-static {}, $FEED_BUTTONS_CLASS_DESCRIPTOR->showWithoutScreenReader()Z
                    move-result v0
                    if-eqz v0, :gate
                    const/4 v0, 0x1
                    return v0
                """,
                ExternalLabel("gate", getInstruction(0)),
            )
        }

        // Each button of that row takes focus on a first tap when no screen reader runs, and only a
        // second tap presses it. The row's own update hands each button over first, while it shows.
        FeedButtonStateFingerprint.method.addInstruction(
            0,
            "invoke-static {p1}, $FEED_BUTTONS_CLASS_DESCRIPTOR->buttonShown(Landroid/view/View;)V",
        )

        // Where holding Profile is TikTok's account switcher, its listener stays on the tab and its
        // handler asks first, so Long-press Profile for Watch history never has to take that
        // listener and give it back (#341). On a build where the handler moved, holding Profile
        // stays the switcher there; a declared build fails instead (ProfileTabSwitcherAnchorsTest).
        val switcher = if (packageMetadata.versionName in declaredVersions()) {
            ProfileTabSwitcherFingerprint.method
        } else {
            ProfileTabSwitcherFingerprint.methodOrNull
        }
        switcher?.apply {
            requireLocals("Feed tab navigation", 1)
            addInstructionsWithLabels(
                0,
                """
                    invoke-static/range {p1 .. p1}, $PROFILE_TAB_WATCH_HISTORY_CLASS_DESCRIPTOR->takesSwitcherPress(Ljava/lang/Object;)Z
                    move-result v0
                    if-eqz v0, :switcher
                    return-void
                """,
                ExternalLabel("switcher", getInstruction(0)),
            )
        } ?: println("[Feed tab navigation] Left holding Profile to TikTok's account switcher on ${packageMetadata.versionName}")

        // Long-press Profile to switch accounts: TikTok's own switcher hold, wherever its
        // experiment left the hold off (#388). The read answers yes, so the tab gets TikTok's
        // listener and the handler above shows the sheet.
        val gesture = if (packageMetadata.versionName in declaredVersions()) {
            SwitchAccountGestureFingerprint.method
        } else {
            SwitchAccountGestureFingerprint.methodOrNull
        }
        gesture?.answerThrough("$PROFILE_TAB_WATCH_HISTORY_CLASS_DESCRIPTOR->switcherGesture(Z)Z")
            ?: println("[Feed tab navigation] Left TikTok's Profile switcher hold to its experiment on ${packageMetadata.versionName}")
    }
}
