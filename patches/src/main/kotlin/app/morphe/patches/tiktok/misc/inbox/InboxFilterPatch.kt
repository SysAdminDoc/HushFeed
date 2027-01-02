/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 *
 * Built on icysymmetra/tiktok-patches-for-morphe (GPL-3.0).
 */
package app.morphe.patches.tiktok.misc.inbox

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.Fingerprint
import app.morphe.patches.tiktok.misc.follow.followDiagnosticsPatch
import app.morphe.util.addInstruction
import app.morphe.patches.tiktok.misc.settings.configurableBytecodePatch as bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.shared.compat.AppCompatibilities
import app.morphe.patches.tiktok.misc.extension.sharedExtensionPatch
import app.morphe.patches.tiktok.misc.settings.SettingsStatusLoadFingerprint
import app.morphe.patches.tiktok.misc.settings.settingsPatch
import app.morphe.patches.tiktok.misc.theme.declaredVersions
import app.morphe.patches.tiktok.shared.requireLocals
import app.morphe.util.getReference
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val INBOX_NOTICES_FRAGMENT = "Lcom/ss/android/ugc/aweme/inbox/v2/InboxFragmentV2;"

internal object InboxNodeShown : Fingerprint(
    definingClass = INBOX_NOTICES_FRAGMENT,
    name = "onNodeShow",
    parameters = listOf("Landroid/os/Bundle;"),
    returnType = "V",
)

internal object InboxResumed : Fingerprint(
    definingClass = INBOX_NOTICES_FRAGMENT,
    name = "onResume",
    parameters = emptyList(),
    returnType = "V",
)

private object InboxRowBindingFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("I", "Ljava/lang/Object;"),
    strings = listOf("MultiBaseVH innerOnBind data type is not match!"),
)

private const val EXTENSION_CLASS_DESCRIPTOR =
    "Lapp/morphe/extension/tiktok/inbox/InboxFilter;"

private const val PATCH_NAME = "Hide inbox items"

internal object MainActivityOnCreateFingerprint : Fingerprint(
    definingClass = "Lcom/ss/android/ugc/aweme/main/MainActivity;",
    name = "onCreate",
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;"),
)

/** Both Inbox patches need the live layout observer, but a combined selection injects it once. */
internal fun MutableMethod.installInboxLayoutFilter() {
    val alreadyInstalled = implementation!!.instructions.any { instruction ->
        instruction.getReference<MethodReference>()?.let { reference ->
            reference.definingClass == EXTENSION_CLASS_DESCRIPTOR &&
                reference.name == "install" &&
                reference.parameterTypes.map(CharSequence::toString) ==
                listOf("Landroid/app/Activity;") &&
                reference.returnType == "V"
        } == true
    }
    if (alreadyInstalled) return

    // p0 is the activity. Uses invoke-static/range because a parameter register is
    // usually above v15, which the plain invoke-static cannot encode.
    addInstruction(
        0,
        "invoke-static/range { p0 .. p0 }, " +
            "$EXTENSION_CLASS_DESCRIPTOR->install(Landroid/app/Activity;)V",
    )
}

@Suppress("unused")
val inboxFilterPatch = bytecodePatch(
    name = "Hide inbox items",
    description = "Lets you hide Inbox rows you don't use, like message requests, TikTok Shop, " +
        "the stories row and the On this day memory and Thoughts in it, call buttons, sticker suggestions, TikTok's tips and the shortcuts above the message box in chats. One switch hides both Create a story and Add close friends " +
        "after the last story. Notifications you pick, like LIVE or system notices, can stay out of the Inbox. The stories trays at the top of the Inbox and the Following feed can show only stories or only LIVEs, with smaller or larger circles, and the ring around an unseen story can take another color. Also offers search in loaded Activity notifications and TikTok's Main, Requests, " +
        "Unread and Starred tabs on any account, a way to rebuild message search, room to pin " +
        "more than 5 chats, local unread counts, separate cards for shared posts, the time under each chat message and a way to keep your place in a " +
        "chat you scrolled up in. Starts off. " +
        "Turn it on in Hushfeed settings > Inbox.",
) {
    category("Inbox")
    // Say when someone blocks you reads the answers that patch hands over.
    dependsOn(settingsPatch, sharedExtensionPatch, followDiagnosticsPatch)

    compatibleWith(*AppCompatibilities.tiktok())

    execute {
        // Found and checked before anything is written: a patch that fails part way keeps
        // what it already wrote.
        val inboxOpens = listOf(InboxNodeShown.method, InboxResumed.method)
        val stackedPosts = ChatPostStackFingerprint.method
        val gestures = ChatMessageGestureFingerprint.method
        val gestureRegister = chatGestureRegister(gestures)
        val composer = try {
            TryEffectButtonFingerprint.method
            ComposerRoleFingerprint.method
            composerControls.map { it to it.method }
        } catch (problem: PatchException) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the chat input switches on ${packageMetadata.versionName}: ${problem.message}")
            emptyList()
        }
        val notificationBinds = listOf(InboxNotificationNormalBind.method, InboxNotificationPayloadBind.method)
        val notificationVm = InboxNotificationVmGetter.method
        val activityPage = NotificationPageHandlerFingerprint.method
        val loadedPublication = loadedInboxPublicationSeams()
        val loadedRequests = loadedInboxRequestSeams()
        // The group chat banner's update is required on a declared build, where
        // InboxGroupBannerAnchorsTest holds it, and left out with a note on any other.
        val groupBanner = try {
            InboxGroupBannerUpdateFingerprint.method.also { it.requireLocals(PATCH_NAME, 1) }
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the group chat prompt switch on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The email sign-up banner's resume (#641), held the same way by InboxEmailBannerAnchorsTest.
        val emailBanner = try {
            InboxEmailBannerResumeFingerprint.method.also { it.requireLocals(PATCH_NAME, 1) }
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the email prompt switch on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The header's icons under its back arrow (#758), held the same way by InboxHeaderArrowAnchorsTest.
        val headerIcons = try {
            InboxHeaderIconsFingerprint.method.also {
                inboxHeaderIds(it) ?: throw PatchException("$PATCH_NAME: the Inbox header's back arrow lookup changed.")
            }
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the Inbox header fix on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The On this day cell in the stories tray, held the same way by InboxOnThisDayAnchorsTest.
        val onThisDay = try {
            StoryOnThisDayBindFingerprint.method
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the On this day switch on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The tray's LIVE circles, its Widget circle and its Thoughts (#449), held the same way by InboxTrayCellsAnchorsTest.
        val liveBinds = try {
            listOf(InboxLiveBindFingerprint.method, InboxLiveDoubleBindFingerprint.method)
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the suggested LIVEs switch on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        val storyBind = try {
            StoryInboxBindFingerprint.method
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the suggested stories switch on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The same stories in the full-screen viewer either tray opens and in the Following feed's
        // tray (#449), held the same way by InboxTrayCellsAnchorsTest.
        val storyViewer = try {
            Triple(
                listOf(InboxStoryPageFingerprint.method, FeedStoryPageFingerprint.method),
                InboxStoryListFingerprint.method,
                StorySkylightBindFingerprint.method,
            )
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out suggested stories in the story viewer on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        val storyOrder = try {
            FollowingStoryOrder(FollowingStoryState.method, FollowingStoryPreview.method) { classDefBy(it) }
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Following story order on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        val inboxStoryOrder = try {
            InboxStoryOrder(InboxStoryState.method, InboxSharedStories.method) { classDefBy(it) }
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Inbox story order on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The viewer's own page list, which builds its pages past both of those on 48.4.2 (#449),
        // held by InboxTrayCellsAnchorsTest as well.
        val storyViewerPages = try {
            StoryViewerPagesFingerprint.method.let { it to it.storyViewerModelGetter(PATCH_NAME) }
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out suggested stories in the story viewer's own list on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        val widgetGuide = try {
            StoryWidgetGuideBindFingerprint.method
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the Widget circle switch on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        val thoughts = try {
            ThoughtInboxBindFingerprint.method
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the Thoughts switch on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The same switch over the chat list, where Thoughts are note bubbles on people's pictures
        // (#758). Held by SwitchedReturnFixturesTest.
        val chatThoughts = try {
            resolveChatListThoughtsGate()
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Thoughts in the chat list on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        val storyCards = try {
            listOf(StoryUploadCardFingerprint.method, StoryCloseFriendsCardFingerprint.method)
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the story end card switch on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The LIVE circles in the Following feed's tray, for Stories tray shows and Story circle
        // size (#449), held the same way by InboxTrayCellsAnchorsTest.
        val followingLives = try {
            FollowingLiveBindFingerprints.map { it.method }
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the Following tray's LIVEs on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The color of the ring around an unseen story (#449), held the same way by
        // StoryRingColorAnchorsTest. The ring and the resolver that reads its colors go in
        // together or not at all: a picked ring holds colors only the hooked resolver can read.
        val storyRing = try {
            StoryRingColorsFingerprint.method to StoryColorResolveFingerprint.method
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Story ring color on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // Show inbox filters, held the same way by InboxFilterTabsAnchorsTest.
        val filterTabs = try {
            inboxFilterTabHooks()
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the inbox filters switch on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // Rebuild message search, held the same way by MessageSearchRebuildAnchorsTest.
        val searchRebuild = try {
            messageSearchBridges()
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Rebuild message search on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        val unread = try {
            val info = UnreadInfoFingerprint.method.definingClass
            prepareUnreadCounts(UnreadRowFingerprint(info).method, UnreadMenuFingerprint.method)
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Edit unread count on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // Pin more chats, held the same way by PinMoreChatsAnchorsTest.
        val pinLimit = try {
            PinChatLimitFingerprint.method
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Pin more chats on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // Show message times, held the same way by MessageTimesAnchorsTest.
        val messageTimes = try {
            messageTimeHooks(PATCH_NAME)
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Show message times on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The time lines and the forward button in a chat (#758), held by ChatRowDeclutterTest.
        val chatRows = try {
            ChatTimeLineBindFingerprint.method to ChatSideActionBindFingerprint.method
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the time line and forward button switches on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // Glass behind a chat's title bar and message box (#866), held by ChatGlassBarsTest.
        val chatGlass = try {
            chatGlassHooks()
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the glass title bar and message box on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // Visit profile in a held story ring's menu (#866), held by StoryRingMenuTest.
        val ringMenu = try {
            val popup = StoryRingPopupFingerprint.method
            val row = ringPopupRowType(popup)
            if (row == null || !isRingPopupRow(classDefBy(row))) throw PatchException("the popup of a held story ring is no longer built from its own rows")
            StoryRingMenuHooks(StoryRingMenuFingerprint.method, StoryRingMenuFingerprint.classDef, StoryRingHoldFingerprint.method, popup)
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Visit profile in the story ring menu on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // Show when messages were seen (#754), held the same way by SeenTimesAnchorsTest.
        val seenTimes = try {
            seenTimeHooks(PATCH_NAME)
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Show when messages were seen on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // The same time inside an open chat, which draws its Seen on its own. Held the same way.
        val seenInChat = try {
            seenInChatHooks()
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out the time a message was seen inside a chat on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // Say when someone blocks you (#550), held the same way by BlockNoticesAnchorsTest.
        val blockNotices = try {
            blockNoticeHooks(PATCH_NAME)
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Say when someone blocks you on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        // Keep your place in chats, held the same way by KeepChatPlaceAnchorsTest.
        val chatPlace = try {
            val hook = chatScrollHook(
                PATCH_NAME,
                ChatScrollDecisionFingerprint.method,
                ChatScrollDecisionFingerprint.classDef,
            )
            hook to chatEventNames(PATCH_NAME, hook.eventType, ChatEventFingerprints.mapValues { it.value.classDef })
        } catch (problem: Exception) {
            if (packageMetadata.versionName in declaredVersions()) throw problem
            println("[$PATCH_NAME] Left out Keep your place in chats on ${packageMetadata.versionName}: ${problem.message}")
            null
        }
        val binding = InboxRowBindingFingerprint.method
        check(binding.implementation!!.instructions.any { instruction ->
            instruction.getReference<FieldReference>()?.let {
                it.name == "itemView" && it.type == "Landroid/view/View;" &&
                    it.definingClass == "Landroidx/recyclerview/widget/RecyclerView\$ViewHolder;"
            } == true
        }) {
            "Inbox filter: ${binding.name} does not read the ViewHolder's itemView, so it is not " +
                "the row bind this hooks."
        }
        notificationBinds.forEach { it.captureLoadedInboxOwner() }
        notificationVm.captureLoadedInboxVm()
        loadedPublication.install()
        loadedRequests.install()
        binding.addInstruction(0,
            "invoke-static/range {p0 .. p2}, $EXTENSION_CLASS_DESCRIPTOR->onRowBound(Ljava/lang/Object;ILjava/lang/Object;)V")
        // Keep out of the Inbox (#558): rows go through onRowBound, the Activity page's notices here.
        activityPage.keepKindsOutBeforePage()
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, " +
                "Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableInboxFilter()V",
        )

        inboxOpens.forEach { method ->
            method.addInstruction(
                0,
                "invoke-static/range {p0 .. p0}, Lapp/morphe/extension/tiktok/inbox/AutoReadNotices;->opened(Ljava/lang/Object;)V",
            )
        }
        MainActivityOnCreateFingerprint.method.installInboxLayoutFilter()

        // The chat screen's switches. Each hook passes TikTok's own answer through while its
        // switch is off, and a build missing an anchor stops the patch here.
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, " +
                "Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableChatDeclutter()V",
        )
        val titleBar = ChatTitleBarRightBindFingerprint.method
        val constructor = titleBar.callButtonConstructor()
        val holder = mutableClassDefBy(constructor.definingClass)
        val callButtons = holder.methods.singleOrNull {
            it.name == constructor.name && it.parameterTypes.map(CharSequence::toString) ==
                constructor.parameterTypes.map(CharSequence::toString)
        } ?: throw PatchException("Hide inbox items: the chat call button constructor moved.")
        callButtons.hideCallButtonsAtBind()
        titleBar.bindStreakCard()
        // The stickers TikTok suggests: the banner, while typing and when answering a sticker (#886).
        ChatStickerBannerSkipFingerprint.method.hideChatStickerBanner()
        ChatTypingStickersFingerprint.method.hideChatTypingStickers()
        ChatReplyStickersFingerprint.method.hideChatReplyStickers()
        stackedPosts.hideInboxWidget("shouldStackChatPosts")
        gestures.skipChatGestures(gestureRegister)
        // TikTok's own notes among a chat's messages, and the shortcuts above its message box (#681).
        ChatTipInsertFingerprint.method.hideChatTips()
        ChatStickerHintFingerprint.method.hideStickerHints()
        ChatActionBarViewCreatedFingerprint.method.hideChatActionBar()
        if (composer.isNotEmpty()) {
            composer.forEach { (control, method) -> method.bindComposerControl(control) }
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableChatComposer()V",
            )
        }

        // The group chat prompt at the top of the Inbox. Returning before the update leaves the
        // banner at the INIT state it is built with, which shows nothing.
        if (groupBanner != null) {
            groupBanner.hideGroupChatBanner(PATCH_NAME)
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableGroupChatBanner()V",
            )
        }

        // The "Subscribe to get emails" banner at the top of the Inbox (#641). Its onCreate
        // clears the banner slot, and with the switch on its resume never refills it.
        if (emailBanner != null) {
            emailBanner.hideEmailBanner(PATCH_NAME)
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableInboxEmailBanner()V",
            )
        }

        // The On this day cell at the front of the stories tray (#358).
        if (onThisDay != null) {
            onThisDay.reportOnThisDayBind(PATCH_NAME)
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableInboxOnThisDay()V",
            )
        }

        // LIVEs from accounts the viewer doesn't follow, and the Widget circle, in the same tray (#449).
        if (liveBinds != null) {
            liveBinds.forEach { it.reportInboxLiveBind(PATCH_NAME) }
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableInboxSuggestedLives()V",
            )
        }
        // Stories from accounts the viewer doesn't follow, in the same tray (#462), in the
        // Following feed's tray and in the full-screen viewer either tray opens (#449).
        if (storyBind != null || storyViewer != null || storyViewerPages != null) {
            storyBind?.reportInboxStoryBind(PATCH_NAME)
            storyViewer?.let { (pages, list, followingBind) ->
                pages.forEach { it.dropSuggestedStoryPages(PATCH_NAME) }
                list.filterStoryViewerList(PATCH_NAME)
                followingBind.reportInboxStoryBind(PATCH_NAME)
            }
            // The extension filters only a viewer whose model holds a tray's items.
            storyViewerPages?.let { (pages, getter) ->
                pages.filterStoryViewerList(PATCH_NAME, "onStoryViewerRead", "storyViewerPages", getter)
            }
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableInboxSuggestedStories()V",
            )
        }
        if (widgetGuide != null) {
            widgetGuide.reportWidgetGuideBind(PATCH_NAME)
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableInboxWidgetGuide()V",
            )
        }
        if (thoughts != null) {
            thoughts.reportThoughtBind(PATCH_NAME)
            chatThoughts?.hideChatListThoughts()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableInboxThoughts()V",
            )
        }
        if (storyCards != null) {
            storyCards.forEach { it.dropStoryUploadCard(PATCH_NAME) }
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableStoryUploadCard()V",
            )
        }

        // What the trays show and how big their circles are (#449). The story and LIVE cells hooked
        // above carry it, and the Following tray's LIVE circles are handed over here.
        if (liveBinds != null || storyBind != null || storyViewer != null) {
            followingLives?.forEach { it.reportTrayLiveBind(PATCH_NAME) }
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableStoryTrayLayout()V",
            )
        }

        if (storyOrder != null) {
            mutableClassDefBy(FEED_STORY_LIST_MODEL).methods.add(storyOrder.bridge)
            storyOrder.install()
        }
        if (inboxStoryOrder != null) {
            mutableClassDefBy(INBOX_STORY_LIST_MODEL).methods.add(inboxStoryOrder.bridge)
            inboxStoryOrder.install()
        }
        if (storyOrder != null || inboxStoryOrder != null) {
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableFollowingStoryOrder()V",
            )
        }
        if (storyRing != null) {
            storyRing.first.recolorStoryRing(PATCH_NAME)
            storyRing.second.passOwnRingColors(PATCH_NAME)
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableStoryRingColor()V",
            )
        }

        if (ringMenu != null) {
            ringMenu.install()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableStoryRingMenu()V",
            )
        }
        if (chatGlass != null) {
            chatGlass.install()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableChatGlass()V",
            )
        }

        // Not a switch: the header's icons only move when TikTok's back arrow is drawn over them.
        headerIcons?.clearInboxHeaderArrow(PATCH_NAME)

        // TikTok's own filter tabs above the chat list, which it gives creator and business
        // accounts. The Inbox is told the creator mode while the stored mode stays personal.
        if (filterTabs != null) {
            filterTabs.install(PATCH_NAME)
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableInboxFilterTabs()V",
            )
        }

        // The settings action that clears TikTok's message search and has its own catch-up
        // index every saved message again with no search page open.
        if (searchRebuild != null) {
            installMessageSearchRebuild(searchRebuild)
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableMessageSearchRebuild()V",
            )
        }

        // The cap on pinned chats (#385). TikTok checks it on the phone before any pin reaches
        // its server, and the server setting it reads defaults to 5.
        if (pinLimit != null) {
            pinLimit.liftPinChatLimit(PATCH_NAME)
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enablePinMoreChats()V",
            )
        }

        if (unread != null) {
            unread()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableUnreadCounts()V",
            )
        }

        // The time under each chat message, from the message each row bind just padded.
        if (messageTimes != null) {
            messageTimes.install(PATCH_NAME)
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableMessageTimes()V",
            )
        }

        if (chatRows != null) {
            val (timeLine, sideAction) = chatRows
            timeLine.hideChatTimeLines()
            sideAction.hideChatForwardButton()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableChatRows()V",
            )
        }

        // The time a message was read, in the Seen line under its chat (#754).
        if (seenTimes != null) {
            seenTimes.install(PATCH_NAME)
            seenInChat?.install(PATCH_NAME)
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableSeenTimes()V",
            )
        }

        // Who blocked you, from the contacts and profiles TikTok loads anyway (#550).
        if (blockNotices != null) {
            blockNotices.install()
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableBlockNotices()V",
            )
        }

        // TikTok's move to the newest message, which a chat scrolled up in can keep from (#503).
        if (chatPlace != null) {
            val (hook, events) = chatPlace
            ChatScrollDecisionFingerprint.method.keepChatPlace(hook)
            // The extension tells the events apart by getName(), which 48.0.2 no longer has.
            events.filter { it.add }.forEach { mutableClassDefBy(it.type).methods.add(chatEventNameMethod(it)) }
            SettingsStatusLoadFingerprint.method.addInstruction(
                0,
                "invoke-static {}, Lapp/morphe/extension/tiktok/settings/SettingsStatus;->enableKeepChatPlace()V",
            )
        }
    }
}
