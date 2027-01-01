/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.patches.tiktok.promobanners

import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.Fingerprint
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.misc.theme.declaredVersions
import app.morphe.patches.tiktok.profile.PROFILE_BACKGROUND_COMPONENT
import app.morphe.patches.tiktok.profile.backgroundJsonReader
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.patches.tiktok.shared.returnVoidWhenOn
import app.morphe.util.addInstruction
import app.morphe.util.addInstructions
import app.morphe.util.findMutableMethodOf
import com.android.tools.smali.dexlib2.AccessFlags

private const val PROFILE_SHORTCUTS_CLASS_DESCRIPTOR =
    "Lapp/morphe/extension/tiktok/profile/ProfileShortcuts;"
private const val PROFILE_USER_DESCRIPTOR = "Lcom/ss/android/ugc/profile/platform/base/data/ProfileUser;"
private const val USER_DESCRIPTOR = "Lcom/ss/android/ugc/aweme/profile/model/User;"
private const val CONVERSION_TAG = "convert_data_new_2_old"

/**
 * The conversion of your own profile from TikTok's server-driven profile response into the older
 * User model. It runs before the header is built from the same response.
 */
internal object OwnProfileConversionFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(PROFILE_USER_DESCRIPTOR),
    strings = listOf(CONVERSION_TAG),
)

/** The same conversion for any profile, yours or someone else's. */
internal object ProfileConversionFingerprint : Fingerprint(
    returnType = USER_DESCRIPTOR,
    parameters = listOf(USER_DESCRIPTOR, PROFILE_USER_DESCRIPTOR),
    strings = listOf(CONVERSION_TAG),
)

/** Hands the method's ProfileUser parameter to the extension before anything reads it. */
internal fun MutableMethod.filterProfileUserParameter(parameterIndex: Int, reader: String?) {
    val register = if (AccessFlags.STATIC.isSet(accessFlags)) "p$parameterIndex" else "p${parameterIndex + 1}"
    if (reader != null) {
        requireLocals(PATCH_NAME, 2)
        addInstructions(
            0,
            """
                move-object/from16 v0, $register
                const-class v1, $reader
                invoke-static { v0, v1 }, $PROFILE_SHORTCUTS_CLASS_DESCRIPTOR->onProfileData(${PROFILE_USER_DESCRIPTOR}Ljava/lang/Class;)V
            """,
        )
        return
    }
    addInstruction(
        0,
        "invoke-static/range { $register .. $register }, " +
            "$PROFILE_SHORTCUTS_CLASS_DESCRIPTOR->onProfileData($PROFILE_USER_DESCRIPTOR)V",
    )
}

private const val PATCH_NAME = "Hide profile shortcuts"

@Suppress("unused")
val hideProfileShortcutsPatch = bytecodePatch(
    name = "Hide profile shortcuts",
    description = "Hides the shortcuts you pick from the row under a profile's bio, like " +
        "TikTok Studio or Your orders, and the profile tabs you pick, like Reposts or Liked " +
        "videos, with the tabs that stay in your order. It can hide the Thoughts bubble, the " +
        "Add bio, Add college and post idea prompts and the tip bubbles on your own profile, plus the rows you pick in " +
        "your profile's menu, like Balance or TikTok Studio, and close the Get Coins page and coin package " +
        "sheets as they open. It can " +
        "also turn Thoughts on for accounts " +
        "TikTok left out. Starts off. Turn it on in Hushfeed settings > App, then restart TikTok.",
    default = true,
) {
    category("Feed")
    dependsOn(settingsPatch, sharedExtensionPatch)
    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableProfileShortcuts()V",
        )
        // The Thoughts bubble (#122) is required on a declared build, where
        // ProfileThoughtsAnchorsTest holds both of its hooks, and left out with a note on any
        // other, so a renamed bubble does not take the shortcut filter down with it. Everything
        // is found before anything is written, so a miss leaves neither half applied.
        val thoughts = try {
            val avatar = ProfileAvatarViewCreatedFingerprint.method
            val store = avatar.thoughtBubbleStore(PATCH_NAME)
            val visibility = ThoughtVisibilityCallbackFingerprint.method.also { it.requireLocals(PATCH_NAME, 1) }
            Triple(avatar, store, visibility)
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Hide thoughts on profiles on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The Add bio prompt on your own profile (#466), held by ProfileAddBioAnchorsTest.
        val addBio = try {
            ProfileAddBioBindFingerprint.method.let { it to it.addBioShow(PATCH_NAME) }
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the Add bio half of Hide tips on your profile on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The "+ Add college" pill under your bio (#647), behind the same switch. Held by
        // ProfileAddBioAnchorsTest.
        val addSchool = try {
            ProfileAddSchoolViewFingerprint.method.let { it to it.addSchoolReturns(PATCH_NAME) }
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the Add college half of Hide tips on your profile on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The post idea over your posts (#767), behind the same switch. Held by
        // ProfileAddBioAnchorsTest.
        val postIdea = try {
            ProfilePostIdeaFingerprint.method.let { it to it.postIdea(PATCH_NAME) }
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the post idea half of Hide tips on your profile on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The pop-up by the bottom bar for a missing photo, name or bio (#783), behind the same
        // switch. Held by SwitchedReturnFixturesTest.
        val editBanner = try {
            ProfileEditBannerFingerprint.method
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the edit pop-up half of Hide tips on your profile on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // TikTok's message tips on your own profile (#546), behind the same switch. Held by
        // ProfileAddBioAnchorsTest too.
        val tips = try {
            TooltipMessageBuilderFingerprint.classDef.messageTips(PATCH_NAME) { classDefByOrNull(it) }
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the tip half of Hide tips on your profile on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // Balance in your profile's menu (#194), held the same way by ProfileMenuCellsAnchorsTest.
        val menuCells = try {
            val cells = ProfileMenuCellFingerprint.method.also { it.requireLocals(PATCH_NAME, 1) }
            // The menu's sections and the lists that fill them, so a section whose list a hidden
            // cell left empty collapses too.
            Triple(cells, ProfileMenuSectionViewFingerprint.method, ProfileMenuListFillFingerprint.method)
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Hide Balance in the profile menu on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The same cells in TikTok's newer, server-built profile menu (#194), which some accounts
        // get instead. Held by ProfileMenuCellsAnchorsTest.
        val platformLists = try {
            ProfilePlatformAssembleFingerprint.method
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Hide Balance in the newer profile menu on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The Minis icon card's own view (#697), wherever the menu places it. Held by
        // ProfileMenuCellsAnchorsTest.
        val minisCard = try {
            ProfileMinisCardViewFingerprint.method.also { it.requireLocals(PATCH_NAME, 1) }
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the Minis icon card's view on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The Minis section some accounts get instead of the card cell (#775), its icon row drawn
        // from the section's own data. Held by ProfileMenuCellsAnchorsTest.
        val minisSection = try {
            ProfileMinisSectionBindFingerprint.method
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the Minis section's icons on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // Hide coin purchases (#565): the Get Coins web page Balance links to and the pay SDK's
        // recharge page or sheet close as they open. Held by CoinPurchasePagesAnchorsTest.
        val coinPages = try {
            resolveCoinPurchaseHooks()
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Hide coin purchases on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // Turn on Thoughts (#186), the other way round from hiding them: TikTok's two Thoughts
        // gates answer yes behind a switch that starts off. Held by SwitchedReturnFixturesTest.
        val thoughtsGates = try {
            resolveThoughtsGates()
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Turn on Thoughts on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // Hide profile tabs, held by ProfileTabsAnchorsTest: the pager's reads of its tab lists
        // and the pager's number for each tab name.
        val profileTabs = try {
            resolveProfileTabHooks(PATCH_NAME)
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Hide profile tabs on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        val reader = classDefByOrNull(PROFILE_BACKGROUND_COMPONENT)?.backgroundJsonReader()
        OwnProfileConversionFingerprint.method.filterProfileUserParameter(0, reader)
        ProfileConversionFingerprint.method.filterProfileUserParameter(1, reader)

        if (thoughts != null) {
            val (avatar, store, visibility) = thoughts
            avatar.hideThoughtBubble(store)
            visibility.keepThoughtSpaceClosed(PATCH_NAME)
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableProfileThoughts()V",
            )
        }
        if (addBio != null) {
            val (bind, show) = addBio
            bind.hideAddBio(show)
        }
        if (addSchool != null) {
            val (builder, returns) = addSchool
            builder.hideAddSchool(returns)
        }
        if (postIdea != null) {
            val (grid, idea) = postIdea
            grid.leaveOutPostIdea(idea)
        }
        editBanner?.returnVoidWhenOn(PATCH_NAME, PROFILE_EDIT_BANNER_SWITCH)
        if (addBio != null || addSchool != null || postIdea != null || editBanner != null) {
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableAddBio()V",
            )
        }
        if (tips != null) {
            for (window in tips.windows) {
                mutableClassDefBy(window.type).findMutableMethodOf(window.show).keepProfileTipsClosed(tips, window.anchor)
            }
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableProfileTips()V",
            )
        }
        if (menuCells != null) {
            val (cells, sections, lists) = menuCells
            lists.reportProfileMenuListFill(PATCH_NAME, cells)
            cells.hideProfileMenuCells(PATCH_NAME)
            sections.watchProfileMenuSections()
        }
        platformLists?.filterProfilePlatformComponents()
        minisCard?.leaveOutMinisCard(PATCH_NAME)
        minisSection?.leaveOutMinisSectionIcons(PATCH_NAME)
        minisSection?.watchMinisSection()
        if (menuCells != null || platformLists != null || minisCard != null || minisSection != null) {
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableProfileMenuCells()V",
            )
        }
        if (coinPages != null) {
            coinPages.install()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableCoinPurchasePages()V",
            )
        }
        if (thoughtsGates != null) {
            thoughtsGates.installThoughtsSwitch()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableThoughtsSwitch()V",
            )
        }
        if (platformLists != null) {
            platformLists.offerHighlights()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableStoryHighlights()V",
            )
        }
        if (profileTabs != null) {
            profileTabs.install()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableProfileTabs()V",
            )
        }
    }
}
