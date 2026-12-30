![Hushfeed. Take back your feed with focused controls for filtering, gestures, playback, downloads and privacy.](assets/readme-hero.png)

<p align="center">
  <a href="CHANGELOG.md"><img alt="version" src="https://img.shields.io/badge/version-0.91.0-6f42c1.svg" /></a>
  <a href="LICENSE"><img alt="license" src="https://img.shields.io/badge/license-GPLv3-blue.svg" /></a>
  <a href="https://www.android.com/"><img alt="platform" src="https://img.shields.io/badge/platform-Android-3ddc84.svg" /></a>
  <a href="https://github.com/MorpheApp/morphe-manager"><img alt="Morphe" src="https://img.shields.io/badge/works%20with-Morphe-00b894.svg" /></a>
  <a href="https://github.com/SysAdminDoc/hushfeed/discussions"><img alt="Discussions" src="https://img.shields.io/github/discussions/SysAdminDoc/hushfeed?color=0969da" /></a>
  <a href="https://www.apkmirror.com/apk/tiktok-pte-ltd/tik-tok-including-musical-ly/"><img alt="TikTok 48.4.2" src="https://img.shields.io/badge/TikTok-48.4.2-ff0050.svg" /></a>
</p>

<p align="center">
  <a href="https://ko-fi.com/X8K126YVER">
    <img height="42" src="https://storage.ko-fi.com/cdn/kofi2.png?v=3" alt="Buy me a coffee on Ko-fi" />
  </a>
</p>

<p align="center">
  <sub><em>If Hushfeed makes TikTok better for you, a coffee helps me keep testing patches and maintaining them as TikTok changes.</em></sub>
</p>

# Hushfeed

Hushfeed is a set of [Morphe](https://github.com/MorpheApp/morphe-manager) patches for TikTok. You bring the TikTok APK, Morphe Manager patches it on your phone, and the patched app gets a Hushfeed page in its settings with a switch for each patch you picked. Hide the ads and the clutter over videos. Make Follow and Like ask for a second tap. Save videos without the watermark, and stop the usage statistics and crash reports TikTok sends home.

Most switches start off, so a freshly patched TikTok looks and works the way it ships until you turn something on. What changed in each version is in the [changelog](CHANGELOG.md).

**[Add Hushfeed to Morphe](https://morphe.software/add-source?github=SysAdminDoc%2Fhushfeed)** | [Download the latest bundle](https://github.com/SysAdminDoc/hushfeed/releases/latest) | [Browse all 171 patches](#patches)

> [!IMPORTANT]
> Hushfeed targets the global TikTok package, `com.zhiliaoapp.musically`, version [48.4.2](https://www.apkmirror.com/apk/tiktok-pte-ltd/tik-tok-including-musical-ly/tik-tok-including-musical-ly-48-4-2-release/). Patch that exact build, as the bundle or the APK ([step 1](#install) says which). See [Supported target](#supported-target) for the build details.

Hushfeed v0.91.0 contains 171 patches for TikTok 48.4.2. New in this one: TikTok 48.4.2, a bottom bar you build by dragging buttons onto it, your own translation service for comments, calmer settings with two panes on wide screens, and a lot of fixes for reports about 0.90.0. It needs Morphe Manager 2.13.0 or newer.

The main branch contains 171 patches, the same set as v0.91.0.

## What it changes

- **Feed:** Hide ads, Shop, LIVEs, stories, photo posts and any creator or video that matches your own rules. Your own posts stay unless you turn on `Hide your own videos in For You`, which takes them out of For You only. TikTok can open on Following, Friends, Inbox or Profile instead of For You.
- **Touch controls:** Ask for a second tap before Follow, Like or a quick repost goes through. Remap or turn off long press and double tap, and keep For You where it is when you tap Home.
- **Playback:** Choose the speed and quality, stop loops, pick up where you left off or move on by itself. A video can keep playing after you leave the app.
- **Downloads:** Save videos without the watermark, full-size photos, the sound on its own and SRT subtitles, into folders and file names you choose. Saving works even when the creator turned downloads off.
- **Comments and inbox:** Filter comments by words or accounts and translate them into your language. Choose which Inbox rows show up.
- **Privacy:** Turn off supported telemetry, hide that you viewed a story or that you're typing, keep videos out of Watch history and put TikTok behind your fingerprint or PIN.
- **Screen time:** Set a daily budget in videos or minutes with a hold when it runs out, or lock the feed and keep TikTok for messages.

The settings screen comes in English, German, Spanish, Italian, Indonesian, Brazilian Portuguese, Russian, Turkish, Azerbaijani, Vietnamese, Thai, Simplified Chinese, Arabic, Bulgarian and Polish. It follows the language TikTok runs in. Simplified Chinese, Arabic, Bulgarian and Polish are first passes, so corrections are welcome.

The block, hide, sound and Not interested buttons Hushfeed can put on a video:

![Overlay controls](assets/overlay-controls.png)

## Install

1. Get the TikTok 48.4.2 bundle or APK from APKMirror, since Google Play only offers the newest build. For Morphe Manager on a phone, take the file marked **BUNDLE** (an `.apkm`) from the [48.4.2 release page](https://www.apkmirror.com/apk/tiktok-pte-ltd/tik-tok-including-musical-ly/tik-tok-including-musical-ly-48-4-2-release/). Manager needs less memory for it, and on a device with 3 GB it ran out of memory on the APK but patched the bundle in about a minute. On a computer, take the [48.4.2 APK](https://www.apkmirror.com/apk/tiktok-pte-ltd/tik-tok-including-musical-ly/tik-tok-including-musical-ly-48-4-2-release/) (arm64-v8a + armeabi-v7a, nodpi) instead, since the desktop tool's merge of a bundle breaks three patches ([why](#why-you-have-to-fetch-that-apk-yourself)). If you already have the APK, Manager can still try it. Get the bundle if it runs out of memory. Skip the APK marked arm64-v8a alone. It's a separate build of 48.4.2 ([why](#why-you-have-to-fetch-that-apk-yourself)), and Hushfeed stops on it with a message naming the file to get.

   On Android 11 and newer, Morphe Manager checks that TikTok's own key signed the file and warns you if it didn't. That warning means the file was changed after TikTok published it, so download it again.
2. Use Morphe Manager 2.13.0 or newer. The next Hushfeed release is built against patcher 2.9.2, which Manager 2.13.0 was the first to ship, and older Managers won't load it. v0.89.0 and v0.90.0 need Manager 2.12.0 or newer. v0.88.0 needs Manager 2.11.0 or newer. v0.86.0 and v0.87.0 need Manager 2.10.2 or newer. v0.86.0 itself stops at `Show the progress bar` in Manager 2.10.0 and morphe-desktop 2.6.0, so untick that patch there. morphe-desktop 2.9.0 or newer works from a computer. Give it 2 GB of memory (`java -Xmx2g -jar morphe-desktop-2.9.0-all.jar patch ...`), because with every patch picked it runs out at 1 GB, which is Java's default on a computer with 4 GB of RAM. Universal ReVanced Manager can't import a Morphe bundle at all ([its issue #733](https://github.com/Jman-Github/Universal-ReVanced-Manager/issues/733)).
3. Add Hushfeed as a source. On the phone, open [Add Hushfeed to Morphe](https://morphe.software/add-source?github=SysAdminDoc%2Fhushfeed). If **Open in Morphe** leaves you in the browser, open Morphe Manager, tap **Sources**, tap **+**, and paste `https://github.com/SysAdminDoc/hushfeed`. You can also download the `.mpp` file from the [latest release](https://github.com/SysAdminDoc/hushfeed/releases/latest) and load it as a local bundle. It's a patch bundle, not a TikTok APK.
4. Pick the patches. Simple mode in Morphe Manager selects 151 of the 170 Hushfeed patches for TikTok. The other 19 need Expert mode in Manager settings, and [Patches](#patches) says why each one stays out. Manager shows all 171 Hushfeed patches in eleven categories you can expand or collapse. Leave **Use embedded VM** on under **Settings > Patcher**, since it lets the patcher use whatever memory the phone can spare. Patch TikTok with Hushfeed's patches alone. Another source picked beside it can add to the memory patching needs, and its patches can change the same TikTok code Hushfeed does. Where Manager runs as a 32-bit app, Manager 2.7.0 gives the patcher 1.5 GB at most. On a phone with that limit, every Hushfeed patch went through on TikTok 47.9.3's bundle in about two and a half minutes, and on the APK in about three. The APK comes close to the limit, so the bundle is the safer pick there.
5. Patch the original file from step 1. Hushfeed stops with an error on an APK it has already patched. Keep the manager's existing signing key, because an update only installs over your copy, with your login intact, when it's signed with the same key.
6. Install the patched APK. If TikTok from Google Play is still on the phone, uninstall it first. Android won't put the patched app over it because they're signed with different keys. Uninstalling erases TikTok's data on the phone, so you'll log in again, and drafts you haven't posted go with it. Then open TikTok and go to **Settings and privacy**. Hushfeed is the first row, and [Settings](#settings) has two quicker ways in.

The patches that take files out of TikTok do it while patching, so Pause and a settings import can't put those files back. Read the [native-language recovery steps](#tiktok-stays-in-english-after-removing-language-packs) before you remove languages.

There are Hush patch sources for other apps too: [Hushfacebook](https://github.com/SysAdminDoc/HushFacebook) for Facebook, [HushGram](https://github.com/SysAdminDoc/HushGram) for Instagram, [HushMessenger](https://github.com/SysAdminDoc/HushMessenger) for Messenger, [HushPine](https://github.com/SysAdminDoc/HushPine) for PineDrama, [HushPinterest](https://github.com/SysAdminDoc/HushPinterest) for Pinterest, [HushTelegram](https://github.com/SysAdminDoc/HushTelegram) for Telegram, [HushThreads](https://github.com/SysAdminDoc/HushThreads) for Threads and [HushTumblr](https://github.com/SysAdminDoc/HushTumblr) for Tumblr. Each one is a separate source in Manager, so add only the ones for apps you patch.

## Choose defaults while patching

Each patch with settings has Morphe options that set the patched app's starting values. They apply until you change a setting, and Reset goes back to them. An update keeps whatever you already saved. For example, to show an author's country as a flag:

```powershell
java -jar morphe-desktop-all.jar patch -p patches.mpp -e "Show author region" -Oshow_author_region=true -Oregion_as_flag=true tiktok.apk
```

For repeat builds, `options-create -p patches.mpp -o options.json` writes every option to a file you can edit and pass back with `--options-file`. A setting shared by two patches needs the same value in both, or patching stops and says which one conflicts. The keys are in [the patch catalog](patches-list.json).

## Settings

Besides the row at the top of TikTok's **Settings and privacy**, two shortcuts skip Profile and work while you're signed out: press and hold **For You** at the top of the feed, or long-press **Home** on the bottom bar. A quick tap on either still does what it always did. The Home shortcut needs **Feed tab navigation** selected along with **Settings** when you patch, and it's the one to use if you've hidden the tab names at the top of the feed.

The main page puts the categories on cards in five groups (Privacy, Content, Media and storage, Look and App), and each category opens as a page of its own. A page starts with search, and the chips under it hop to the next page and stay pinned once you scroll past them. **Reset to defaults** at the end puts that page back, with Undo. **Show all settings as a list** gives you one long list instead, and **Show categories as a grid** lays the categories out as tiles. On a screen at least 600 dp wide, like an unfolded Fold or a tablet, the categories stay on the left and the open page shows beside them without the chips. On a page, a row's description waits behind its **?**, and some of those sheets show a picture of the setting off and on. **Show descriptions under each setting** in Colors and language prints them under each row's name instead. The search box finds controls by title or description and flips a plain switch right in the results. Hold a result switch to see it in place, and screen readers offer **Open setting location**. Back closes search first.

Switches TikTok can see carry a red ! and a line saying so, and the card at the top says what that means for your account until you tap **Got it**. The status card under the categories says whether Hushfeed is on. About Hushfeed has the build details, the license notices and the risk card again, for after you've tapped **Got it**. **Report a problem** opens a GitHub bug report with your versions and the switches you have on filled in. **Export settings** and **Import settings** save and load a settings file, **If your account gets suspended** says how to appeal, and **Support** opens Ko-fi. A few controls you'll want to know about:

- **Pause Hushfeed**, at the top of Pause and diagnostics, turns the runtime features off from the next start and keeps every choice you made. [Is it Hushfeed?](#is-it-hushfeed-pause-it-and-see) lists what it can't reach.
- **Backup and restore** saves your settings and Feature Gate Lab rules to a JSON file. A backup from an older Hushfeed restores what it has and leaves the rest as you set it. Restore and reset keep one undo copy inside TikTok, but clearing TikTok's data takes that copy too, so back up to a file first.
- **Presets**, on the same page, set a handful of switches at once: Viewer, Privacy, Creator and Research come built in, and **Save current settings as a preset** keeps your own. Only the preset's settings change, and you see every one before you tap Apply. Undo in the banner puts them back. A preset moves to another phone as a small file, and it never carries the SIM or region spoof, the network proxy, scheduled posts, LIVE auto tap or the comment translation service.
- **Import watch history**, under Feed filter > Seen videos, reads the JSON file from [your TikTok data download](https://support.tiktok.com/en/account-and-privacy/personalized-ads-and-data/requesting-your-data) so Hide already seen videos knows what you've watched. The file's dates don't name a time zone, so they're read in your phone's zone when you pick the file. It takes up to 2 MB and 10,000 entries. Under **Seen history limit (experimental)**, you can keep 50,000 or 100,000 videos per account if TikTok has enough memory. The default is 10,000. All accounts share a 200,000 limit. Lowering a limit removes older videos from that account, with an option to undo it. The file size and entry limits for imports stay the same.
- **Diagnostics**, on the same page, exports a report you can attach to a bug, and the report stays on your phone until you share it. Its **Hook status** row says whether the hooks found what they need in your TikTok build. It hears from comments, comment translation, the inbox, the share sheet, the feed overlay, the bottom navigation and the story viewer, feed models, playback quality, sensitive warnings, CAPTCHA account state, the external browser, sticker saves and story saves. A switch can read on while its hook found nothing, and this row is how you'd know.

Exported diagnostics have a PUSH DELIVERY section. Its counters cover stages observed in the current process. Two lines survive a restart, one for suggested video notifications and one for LIVE alerts. Zero means unobserved. During timed capture, actual notification attempts also record Android permission and channel state. Native registration tracing covers the global TikTok build Hushfeed declares, and any other build marks it unsupported. Shared upload counters cover all transports, and cache hits aren't fresh server acknowledgments. Tokens and message contents stay out of the report.
- **Feature Gate Lab** changes values TikTok reads for its own features. Its reviewed presets show each value before you apply it, and Undo last Lab change puts the old ones back. A gate outside those presets can break sign-in or the feed, so leave it alone unless you know what it does. Gates tied to what TikTok sells (subscriptions, LIVE gifts, coins, paid series) aren't in the Lab at all.

Since v0.87.0 the settings use the look every Hush package shares, in dark and light mode: colored tiles on rounded cards, pill switches and a green **Tap to apply changes** button pinned at the bottom while a change waits for a restart.

<img src="assets/settings/settings.png" alt="Hushfeed settings home" width="260" /> <img src="assets/settings/playback-sound.png" alt="Player controls in the expanded Playback section" width="260" /> <img src="assets/settings/playback-sound-light.png" alt="Expanded Playback controls in light mode" width="260" />

<details>
<summary>Settings sections and tools</summary>

| Section | Screenshot |
|---|---|
| Feed filter | [View](assets/settings/feed_filter.png) |
| Local creator list | [View](assets/settings/creator-list.png) |
| Feed tabs | [View](assets/settings/feed_navigation.png) |
| Feed screen | [View](assets/settings/interface.png) |
| Playback | [View](assets/settings/playback.png) |
| Playback sound | [Dark](assets/settings/playback-sound.png), [light](assets/settings/playback-sound-light.png) |
| Screen time | [View](assets/settings/screen_time.png) |
| Comments | [View](assets/settings/comments.png) |
| Downloads | [View](assets/settings/downloads.png) |
| Share sheet | [View](assets/settings/share.png) |
| Inbox | [View](assets/settings/inbox.png) |
| Privacy | [View](assets/settings/privacy.png) |
| Region | [View](assets/settings/region.png) |
| App | [View](assets/settings/behavior.png) |
| Diagnostics | [View](assets/settings/diagnostics.png) |
| Backup and restore | [View](assets/settings/backup.png) |
| Settings search | [View](assets/settings/search.png) |
| Settings recovery | [View](assets/settings/settings-error.png) |
| What's new | [Dark](assets/settings/whats-new.png), [light](assets/settings/whats-new-light.png) |
| Feature Gate Lab | [View](assets/settings/lab.png) |
| Twice the text size | [View](assets/settings/two-times-text.png) |
| Mirrored layout at twice the text size | [View](assets/settings/rtl-large.png) |

</details>

## Patches

Simple mode in Morphe Manager selects 152 of the 171 patches for TikTok. Each row says what the patch does, whether its switch starts on or off, and where to find it. Morphe Manager shows the full description of each one. The other 19 stay out of the default selection, and you pick them in Expert mode:

- Change app name, Custom launcher icon, Hide Play Store update offer and Look like the store app change the app's name, icon, signature or version code.
- Accent color, Block P2P video relay, Remove content credential and card scanner assets, Remove creation tools, Remove LIVE extras, Remove unused language packs and Remove voice tools change TikTok's files while patching. Only a fresh patch takes that back.
- Trust user certificates changes TikTok with no switch in front of it.
- Feature Gate Recorder and Network request report only record what TikTok does, for research. Hide the risk control CAPTCHA sits on TikTok's account checks.
- Region spoof changes the region TikTok sees on every read, sign-in included. Skip first-launch setup only helps when it's picked before TikTok's first start, so its switch starts on.

| Patch | Description |
|---|---|
| `Accent color` | Swaps the red of TikTok's main buttons and red text for blue, green, purple, orange, teal or a color code you type in this patch's options, or for the color of the phone's wallpaper theme on Android 12 and up. The buttons and red text can switch between TikTok's red, the five colors and a color of your own later in Hushfeed settings > App, without patching again, and so can the follow plus, the unread dots, the like heart, the save bookmark and the text on Lynx pages. |
| `Account cleanup` | Adds Remove all reposts, Remove all likes, Clear Favorites, Remove all comments, Remove selected comments, Remove all notifications, Unfollow accounts that don't follow you back and Unfollow everyone except the ones you keep to Hushfeed settings > Privacy. |
| `Activity status log` | Keeps a log of when TikTok showed people in your inbox as active, on this phone only, so you can look back at it. Starts off. Turn it on in Hushfeed settings > Inbox. |
| `Advanced downloads` | Adds more ways to save: pick the video quality, save full-size photos, the sound on its own or a photo post as one video, hold a profile picture or story to save it, save a story, a video's cover or a mini drama's episodes from the share sheet, put a save button on the video, and pick videos on a profile grid to save in one run (or delete your own picked posts). Starts off. Turn it on in Hushfeed settings > Downloads. |
| `Allow Duet and Stitch` | Shows the Duet and Stitch buttons on videos whose creator turned them off, so you can still make one, and Add to Story in the share sheet and on stories when the creator turned off content reuse. Starts off. Turn it on in Hushfeed settings > Share sheet. |
| `Allow screenshots and Circle to Search` | Lets screenshots, screen recordings and Circle to Search work on TikTok screens that would otherwise come out black. Starts off. Turn it on in Hushfeed settings > App, then restart TikTok. |
| `Always show publish date` | Shows the date a video was posted next to the creator's name, so you can tell how old it is. On by default. Turn it off in Hushfeed settings > Feed screen. |
| `Always upload in HD` | Posts every video you upload in HD, as if you'd turned on TikTok's own HD upload setting each time. Starts off. Turn it on in Hushfeed settings > App. |
| `AMOLED dark theme` | Makes TikTok's dark mode backgrounds pure black, or a dark color you pick in this patch's options. Starts off. Turn it on in Hushfeed settings > App, then restart TikTok. |
| `App lock` | Asks for your fingerprint, face or PIN before TikTok opens, and again when you come back after a time you pick, so nobody else can open it on your phone. Starts off. Turn it on in Hushfeed settings > Privacy. |
| `Automatic video advance` | Moves on to the next video by itself when one ends, so you can watch hands-free. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Block author button` | Adds buttons on videos to block the creator, hide them only on your phone, or block the sound, so you can get rid of what you don't want in one tap. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Block sound on sound pages` | Adds a Block sound button under Save on a sound's page, the one the spinning record on a video opens, so you can skip every video using that sound from the sound itself. On by default. Turn it off in Hushfeed settings > Feed screen. |
| `Block contact list access` | Gives TikTok an empty contact list when it tries to read your phone's contacts, so it can't use them to suggest friends. Starts off. Turn it on in Hushfeed settings > Privacy. |
| `Block installed app scanning` | Gives TikTok an empty list when it asks which apps are on your phone, so it learns less about you. Starts off. Turn it on in Hushfeed settings > Privacy. |
| `Block P2P video relay` | Removes the files TikTok uses to pass videos on to other viewers through your phone's internet connection. |
| `Block popups` | Lets you stop TikTok's popups, like friend suggestions and offers. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Block suggested video notifications` | Stops TikTok's "Videos you might like" notifications about popular videos it picked for you. On by default. Turn it off in Hushfeed settings > Inbox. |
| `Camera and microphone indicator` | Shows a small mark in the top corner while TikTok is using the camera or microphone, so you always know when it is. Starts off. Turn it on in Hushfeed settings > Privacy. |
| `Change app name` | Shows a name you choose under the app icon, so the patched TikTok is easy to tell apart from another copy. |
| `Comment publish diagnostics` | Adds a note to Hushfeed's diagnostic report about how far a comment got when it fails to post, which helps track down comments that vanish without an error. Works as soon as you patch it in, with no switch. |
| `Comment send fix` | Fixes comments that TikTok sometimes drops without any message, so the comment you send actually posts. Works as soon as you patch it in, with no switch. |
| `Comment sort controls` | Shows TikTok's full comment sort menu on every video, with hot, newest, media and creator options, even when your account only got a cut-down version. Starts off. Turn it on in Hushfeed settings > Comments. |
| `Comment tools` | Hides comments with words you pick or from accounts you pick, and adds a search box for a video's comments. Starts off. Turn it on in Hushfeed settings > Comments. |
| `Confirm feed interactions` | Asks for a second tap before Follow, a like, or a quick repost goes through, so a stray tap doesn't count, and can ask if you're sure before Not interested, an unfollow or a block. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Copy bio and IDs` | Lets you long-press a bio to copy it, makes the @names in a bio open those profiles on a tap, and adds share sheet buttons that copy a display name, username, user ID or video ID. On by default. Turn it off in Hushfeed settings > App. |
| `Copy comments without username` | When you copy a comment, you get just its text, without the username in front. On by default. Turn it off in Hushfeed settings > Comments. |
| `Create stickers` | Adds a Create button to the Saved page of the comment sticker panel. Works as soon as you patch it in, with no switch. |
| `Custom launcher icon` | Gives TikTok's home screen icon a themed version that takes your wallpaper's color on Android 13 and up. |
| `Custom offline videos limit` | Lets you pick how many videos TikTok saves for watching offline, from 1 to 10,000, and keep them until you delete them. Starts off. Turn it on in Hushfeed settings > Downloads. **Feed videos to preload** asks TikTok to load 1 to 20 upcoming videos as you watch. |
| `Dark mode` | Turns on the dark theme Lite carries but never lets you pick. Starts off. Turn it on in Hushfeed settings > App, then restart TikTok Lite. |
| `Decode videos at low priority` | Opens your phone's video decoder without real-time priority. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Device privacy guard` | Stops TikTok reading what you copied and gives it a blank advertising ID. Each switch starts off in Hushfeed settings > Privacy. |
| `Diagnostic tools` | Adds logs and reports you can save or share when something goes wrong, so a problem is easier to report and fix. Starts off. Turn it on in Hushfeed settings > Diagnostics. |
| `Disable login requirement` | Stops TikTok from forcing you to sign in before you can keep browsing. Works as soon as you patch it in, with no switch. |
| `Disable screen capture detection` | Stops TikTok from noticing and reacting when you take a screenshot or record the screen. Works as soon as you patch it in, with no switch. |
| `Disable telemetry` | Stops TikTok sending usage statistics and crash reports to TikTok and the tracking services it uses, so less of what you do in the app leaves your phone. Starts off. Turn it on in Hushfeed settings > Privacy. |
| `Disable the long press quick share` | Stops a long press on Share from opening TikTok's quick share, so you don't send a video by accident. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Disable the long press repost` | Stops a long press on Like from opening TikTok's repost option, so you don't repost by accident. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Double-tap controls` | Lets a double tap on a video do nothing, open its comments, copy the link, save the video, its sound or the frame on screen, name the song with Shazam, speed the video up, jump back or forward, or set a sleep timer instead of liking it, so you don't like videos by accident. Starts off. Pick an action in Hushfeed settings > Feed screen. |
| `Downloads` | Saves videos and photos without TikTok's watermark, even when the creator turned downloads off. On by default. Turn it off in Hushfeed settings > Downloads. |
| `Drop the animated image cache` | Lets you make TikTok decode animated stickers and GIFs one frame at a time as they play, instead of a few frames ahead, so they use a little less memory. Starts off. Turn it on in Hushfeed settings > App. |
| `Enable creator playlists` | Lets you turn on TikTok's own playlists, so you can group your videos into playlists on your profile, for accounts TikTok hasn't offered them to yet. Starts off. Turn it on in Hushfeed settings > App. |
| `Enable voice comments` | Lets you turn on TikTok's voice comments, so you can record and post a spoken comment, for accounts that don't have them yet. Starts off. Turn it on in Hushfeed settings > Comments. |
| `Expand activity list` | Shows the whole Activity and New followers lists in the Inbox, so you don't have to tap View all. Starts off. Turn it on in Hushfeed settings > Inbox. |
| `Feature Gate Lab` | Adds an advanced page that lists the hidden settings TikTok uses to test features and lets you change them. Starts off. Turn it on in Hushfeed settings > Diagnostics. |
| `Feature Gate Recorder` | Records which hidden TikTok settings the app reads while you use it, and which ones changed. Start a recording in Hushfeed settings > Diagnostics. |
| `Feed filter` | Hides ads in the feed, and lets you hide other things you don't want to see, like LIVEs, Shop posts, AI videos or videos with words, creators or sounds you pick. Hiding ads and creator commission posts is on by default. Everything else starts off in Hushfeed settings > Feed filter. |
| `Feed tab navigation` | Lets you hide feed tabs you don't use and build your own bottom bar. Starts off, except holding Home to open Hushfeed settings. Find it in Hushfeed settings > Feed tabs. |
| `Feed text sizes` | Lets you make video descriptions, creator names and post dates bigger or smaller, or give them a color and a backdrop, so they're easier to read. Starts off. Pick them in Hushfeed settings > Feed screen. |
| `Fit the video to the screen` | Turn this on if text near the edges gets cut off, even on a tall phone. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Fix Google login` | Makes Sign in with Google work in the patched app, where it would otherwise fail. Works as soon as you patch it in, with no switch. |
| `Fix notifications on OPPO, OnePlus and realme` | On OPPO, OnePlus and realme phones TikTok can send its notifications through OPPO's push service, which only delivers to TikTok as TikTok signed it, not to a patched copy. This has TikTok use Google's push service on those phones, like it does on other phones. Works as soon as you patch it in, with no switch. |
| `Fix Spotify login` | Makes Add to Spotify work in the patched app. Works as soon as you patch it in, with no switch. |
| `Foldable split comment view` | On a folding phone or tablet, shows comments beside the video instead of over it when the screen is wide enough. Starts off. Turn it on in Hushfeed settings > App. |
| `Follow diagnostics` | Tells you when TikTok quietly turned down a follow, and why, since the app shows it as if it worked. Works as soon as you patch it in, with no switch. |
| `Freeze TikTok's experiments` | Lets you keep the settings TikTok's servers sent it so far. Starts off. Turn it on in Hushfeed settings > App. |
| `Gallery video preview` | Preview a gallery video on your screen in the camera or before going LIVE. Starts off. Turn it on in Hushfeed settings > App. |
| `Ghost mode` | Stops TikTok telling people you viewed their story or profile, or that you're typing. Starts off. Turn it on in Hushfeed settings > Privacy. |
| `Group likes per comment` | Shows one row in the Inbox's Likes list for each comment or video people liked, with everyone counted, instead of a new row every few likes. Starts off. Turn it on in Hushfeed settings > Inbox. |
| `Hide already seen videos` | Remembers the videos you've watched and hides them when the feed sends them again, so you only see new ones. Starts off. Turn them on in Hushfeed settings > Feed filter. |
| `Hide CAPTCHA popups` | Skips the puzzle TikTok shows while you're just browsing. Starts off. Turn it on in Hushfeed settings > Feed screen, then restart TikTok. |
| `Hide caption extras` | Turns the words TikTok marks for a search in a caption back into plain text, and can leave out the hashtags and the See translation link, on videos and photo posts. All three switches start off in Hushfeed settings > Feed screen. |
| `Hide comment popup ads` | Stops the brand animation that pops up over the comments when someone types a word or emoji an advertiser paid for. Starts off. Turn it on in Hushfeed settings > Comments. |
| `Hide feed follow button` | Removes the + follow button under creators' pictures on the feed, so you don't follow someone by accident. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Hide feed LIVE button` | Removes the LIVE button and the side menu button from the top left of the feed, for a cleaner screen, and can stop a right swipe on For You from opening the side menu. Each has its own switch, and all start off. Turn them on in Hushfeed settings > Feed screen. |
| `Hide feed save button` | Removes the Favorites button from the right side of the feed, for a cleaner screen. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Hide feed search button` | Removes the search button from the top right of the feed and the one over the video while comments are open. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Hide floating promotions` | Hides the floating promotion badges, coins and timers on the feed, and can hide the rewards button on your profile. Starts off. Turn it on in Hushfeed settings > Feed screen, and App for the rewards button. |
| `Hide inbox items` | Lets you hide Inbox rows you don't use, like message requests, TikTok Shop, Find your contacts, the stories row and the On this day memory and Thoughts in it, call buttons, sticker suggestions, TikTok's tips and the shortcuts above the message box in chats. Starts off. Turn it on in Hushfeed settings > Inbox. |
| `Hide inbox stories` | Hides the row of stories at the top of the Inbox. Starts off. Turn it on in Hushfeed settings > Inbox. |
| `Hide comment typing suggestions` | Hides the emoji and sticker suggestions that pop up above the comment box while you type. Starts off. Turn it on in Hushfeed settings > Comments. |
| `Hide profile shortcuts` | Hides the shortcuts you pick from the row under a profile's bio, like TikTok Studio or Your orders, and the profile tabs you pick, like Reposts, Liked videos or a creator's Shop, with the tabs that stay in your order. Starts off. Turn it on in Hushfeed settings > App, then restart TikTok. |
| `Hide read receipts` | Stops TikTok telling people you've read their messages, or tells them only once you reply in that chat. Starts off. Turn it on in Hushfeed settings > Inbox. |
| `Hide search suggestions` | Hides the searches TikTok suggests before you type, and can hide the Popular LIVE list and the search rewards banner. Starts off. Turn it on in Hushfeed settings > App. |
| `Hide sound page buttons` | Hide Jam Sound and Use sound on sound pages or Join this hashtag on hashtag pages. Both switches start off in Hushfeed settings > Feed screen. |
| `Hide suggested accounts` | Hides TikTok's People you may like suggestions in the Inbox, on profiles, on the Friends tab and in the feed, and the Trending creators grid on an empty Following tab. Starts off. Turn it on in Hushfeed settings > Inbox. |
| `Hide the launcher shortcuts` | Empties the menu that pops up when you press and hold TikTok's icon on your home screen, or swaps its Start recording for Saved collections. Starts off. Turn it on in Hushfeed settings > App. |
| `Hide Play Store update offer` | Stops the Play Store offering to swap the patched TikTok for the store version. |
| `Hide the risk control CAPTCHA` | Lets Hide CAPTCHA popups also skip the puzzle TikTok's account safety check raises while you're just browsing. |
| `Hide TikTok's sticker sets` | Hides TikTok's own sticker sets in the sticker panel in comments and chats, the ones it adds for you and any from its sticker store. Starts off. Turn it on in Hushfeed settings > Comments. |
| `Hide video overlays` | Lets you hide clutter over videos, like the caption, the music line, buttons on the right, surveys, the quick comment bar and location labels, so you see more of the video. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Hold-and-slide 2x lock` | Turns on TikTok's own gesture where you hold a video, slide down and let go to keep it playing fast without holding. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `In-app browser privacy guard` | Stops websites you open in TikTok's built-in browser from reaching into the TikTok app. Starts off. Turn it on in Hushfeed settings > Privacy. |
| `Keep a streak going` | Sends a daily message you choose, or TikTok's own spark, to people you pick, at a time you set, so your message streaks keep going on days you don't open TikTok. Starts off. Turn it on in Hushfeed settings > Inbox. |
| `Keep playing in the background` | Keeps the video playing when you leave TikTok or turn the screen off, with a notification to pause it. Starts off. Turn it on in Hushfeed settings > Playback, then restart TikTok. |
| `Keep pulled sounds` | Plays the sound on videos TikTok muted for copyright or because of where you live. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Keep recent stickers` | Adds Recently used above Saved in the comment sticker panel, with the last stickers you sent, and keeps it when you close and reopen the app. Works as soon as you patch it in, with no switch. |
| `Keep the app language` | Lets you keep the language you picked in TikTok's own settings. Starts off. Turn it on in Hushfeed settings > App. |
| `Keep the Favorites tab` | Keeps the Favorites tab and your saved videos on your profile when TikTok tries out a version of the app that hides them, and makes the collections popup you get by holding the Favorites button dark when TikTok is. Both are on by default. Turn them off in Hushfeed settings > App, where you can also add a search field to the Add to collection sheet. |
| `Keep the next videos in full screen` | From most pages, TikTok's full screen view opens with only the video you were on, so there's nothing to swipe to and it can't move on by itself. This brings the videos after it along. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Keep the screen's brightness in the camera` | Stops TikTok from turning your screen brighter while you film, edit or post a video. Starts off. Turn it on in Hushfeed settings > App. |
| `Keep unsent messages` | Keeps a message in your chat when the other person unsends it, instead of removing it, and can mark it as unsent with the word or a small bin. Starts off. Turn it on in Hushfeed settings > Inbox. |
| `Keep your LIVE's quality up` | Holds a LIVE you broadcast at the picture size, frame rate and bitrate it started with, where TikTok would lower them on a slow upload or a busy phone. Starts off. Turn it on in Hushfeed settings > App. |
| `Report a newer phone to effects` | Tells TikTok's effects server you have a newer phone, so effects it turns down on older phones get another chance. Starts off. Turn it on in Hushfeed settings > App. |
| `Report a newer phone to game LIVE` | Tells TikTok's LIVE server you have a Galaxy S25 Ultra while you set up a LIVE, so a game LIVE can offer qualities it holds back from some phones. Starts off. Turn it on in Hushfeed settings > App. |
| `Keep the screen's refresh rate` | Stops TikTok slowing your screen down to the video's frame rate, so scrolling stays smooth on 90 or 120 Hz phones. Starts off. Turn it on in Hushfeed settings > App. |
| `Lift text length limits` | Lets you write longer comments, repost notes and bios than the app normally allows, and put more hashtags in a post's caption than its cap. Starts off. Turn it on in Hushfeed settings > Comments. |
| `Limit background traffic` | Lets you stop TikTok loading upcoming videos ahead of time, which uses less data in the background, but videos may take a moment longer to start. Starts off. Turn it on in Hushfeed settings > App. |
| `LIVE controls` | Stops a LIVE in the feed from opening by itself after a countdown. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Load all saved stickers` | Loads every sticker you saved in one go when you open the sticker panel, instead of the first 100. Works as soon as you patch it in, with no switch. |
| `Location access governor` | Gives TikTok no location when it asks, so it can't see where you are from your phone's location services. Starts off. Turn it on in Hushfeed settings > Privacy. |
| `Long-press controls` | Lets a long press on a video like it, open the comments, copy the link, save the video, its sound or the frame on screen, name the song with Shazam, or set a sleep timer, and can give a creator's videos For You's full long-press menu. Starts off. Pick an action in Hushfeed settings > Feed screen. |
| `Look like the store app` | Makes the patched app answer TikTok's checks as if it came from the Play Store, which can help when follows or likes undo themselves. Turn it off in Hushfeed settings > App. |
| `Mute feed videos` | Mutes feed videos without changing your phone's volume, so music from another app keeps playing. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Network proxy` | Sends TikTok's feed, search and comments through a proxy server you set up. Starts off. Turn it on in Hushfeed settings > Region, then restart TikTok. **Disable QUIC** asks TikTok to use TCP even when you aren't using a proxy. |
| `Network request report` | Counts the requests TikTok sends to its servers and adds the totals to the diagnostic report. |
| `Not interested button` | Adds a button on videos that tells TikTok you're not interested in one tap, so it can show you fewer like it. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Notification controls` | Lets you turn off new follower notifications and streak reminders, which TikTok has no switch for, or turn off TikTok's notifications altogether. Starts off. Turn it on in Hushfeed settings > Inbox. |
| `Open external links directly` | Opens website links from profiles, stories, chats and videos in your phone's own browser instead of TikTok's built-in one. On by default. Turn it off in Hushfeed settings > Privacy. |
| `Open the comments at full height` | Opens the comment sheet at the full height of the screen instead of part way up, or at a height you pick from 40 to 90 percent of it. Starts off. Turn it on in Hushfeed settings > Comments. |
| `Paused video buttons` | Adds Find song and Translate buttons on either side of the play icon while a video is paused. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Picture-in-picture` | Keeps the video playing in a small window when you leave TikTok, so you can keep watching while you use other apps. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Play original audio` | Plays videos and mini dramas with their original audio instead of TikTok's AI dub in your app language. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Play SDR instead of HDR` | Plays the normal version of HDR videos, so your screen doesn't suddenly jump to full brightness. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Playback quality` | Lets you choose the video quality, like highest, lowest or 720p, and set a lower quality for mobile data to use less data. Pick a quality in Hushfeed settings > Playback. Both options start off. |
| `Playback speed` | Remembers the speed you picked for the next video, and lets you set a default speed, add speeds up to 3x to the menu and choose the speed for press and hold. On by default. Turn it off in Hushfeed settings > Playback. |
| `Prefer H.264 playback` | Plays videos in an older format your phone decodes more easily, which can help older phones play smoothly and run cooler. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Profile background` | Opens TikTok's own profile background editor in Edit profile on accounts TikTok hasn't offered it to yet, and shows the backgrounds other profiles have set. Starts off. Turn it on in Hushfeed settings > App. |
| `Region spoof` | Makes TikTok's region and time zone match the country you set for SIM spoof. Starts off. Turn it on in Hushfeed settings > Region. |
| `Remember clear display` | Keeps clear display, TikTok's mode that hides the buttons over a video, on as you swipe to the next video (`Keep Clear display across videos` turns that part off). It can also turn on by itself after a delay you pick, which starts off in Hushfeed settings > Feed screen. |
| `Remove avatar rings` | Takes the story and LIVE rings off profile pictures, so tapping a picture opens the profile instead of a story or LIVE. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Remove chosen permissions` | Takes the permissions you list, like READ_CONTACTS or ACCESS_FINE_LOCATION, out of TikTok, so Android never asks you for them or grants them. |
| `Remove content credential and card scanner assets` | Removes TikTok's payment card scanner and content credential files, saving about 11 MB of storage. |
| `Remove creation tools` | Removes two effects engine libraries TikTok doesn't load for the camera, effects, Retouch or the video editor, saving about 45 MB. |
| `Remove LIVE extras` | Removes the script for games inside LIVEs and turns off animated gift effects. |
| `Remove unused language packs` | Removes the app languages you don't list in this patch's options, saving up to about 26 MB of storage. |
| `Remove voice tools` | Removes TikTok's speech recognition files, saving about 16 MB of storage. |
| `Repost diagnostics` | With diagnostic logging on, notes when you repost a video and what TikTok answered, to help track down reposts that don't stick. Works as soon as you patch it in, with no switch. |
| `Resource and battery governor` | Stops TikTok reading your phone's motion sensors, which it can use to identify your phone, and stops a background speed test that can use a lot of memory. Starts off. Turn it on in Hushfeed settings > Privacy. |
| `Resume videos after scrolling` | When you scroll back to a video, it picks up where you left off instead of starting over. On by default. Turn it off in Hushfeed settings > Playback. |
| `Run beside the store app` | Lets a renamed copy of TikTok, made with Morphe's Clone app patch, sign in while the regular TikTok stays installed. |
| `Sanitize sharing links` | Removes the tracking codes from TikTok links you share, so the link carries less about you. On by default. Turn it off in Hushfeed settings > Privacy. |
| `Schedule posts` | Shows TikTok's own Schedule option on the post page for accounts TikTok hasn't offered it to, so you can pick a date and time for a post. Starts off. Turn it on in Hushfeed settings > App. |
| `Settings` | Adds the Hushfeed settings page to TikTok, at the top of Settings and privacy. Works as soon as you patch it in, with no switch. |
| `Share sheet tools` | Lets you hide people, apps and buttons you don't use from the share sheet, like Not interested, add apps you do use, and copy a video's link with one press on Share. Starts off. Turn it on in Hushfeed settings > Share sheet. |
| `Show author region` | Shows the country a video was posted from next to the creator's name. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Show commenter handle and region` | Shows a commenter's @username in place of their display name and the country their account is set to after the comment's time. Each starts off. Turn them on in Hushfeed settings > Comments. |
| `Show engagement rate` | Shows how many people liked, commented on, shared or saved a video compared with how many watched it, next to the creator's name. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Show exact counts` | Shows likes, comments and other counts as full numbers, like 1,234,567 instead of 1.2M, or the ones under 10,000 short, like 4.3K. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Show follow status` | Shows on a profile whether that person follows you back, and marks accounts in your follow lists that don't. On by default. Turn it off in Hushfeed settings > App. |
| `Show LIVE search` | Adds TikTok's search button inside the LIVE section where TikTok supports it, so you can look for LIVEs. Starts off. Turn it on in Hushfeed settings > App. |
| `Show the progress bar` | Shows the progress bar on videos where TikTok hides it, so you can see how long a video is and skip around. On by default. Turn it off in Hushfeed settings > Playback, where you can also show the time beside the bar or give it a bigger handle. |
| `Show the progress bar thumbnail` | Shows a small preview picture while you drag the progress bar, so you can find the part you want. On by default. Turn it off in Hushfeed settings > Playback. |
| `SIM spoof` | Makes TikTok see the SIM country and carrier you choose. Starts off. Turn it on in Hushfeed settings > Region. |
| `Skip content warnings` | Plays videos without the warning screen you'd have to tap through first, and can hide the Check sources and Check your sources banners. Starts off. Turn it on in Hushfeed settings > Feed screen. |
| `Skip first-launch setup` | Skips TikTok's setup screens on a fresh install, like the interest picker and the swipe tutorial. Turn it off in Hushfeed settings > App. |
| `Skip passkey sign-in` | Lets you sign in another way, like your password or a code by email or text, when TikTok wants a passkey. Starts on. Turn it off in Hushfeed settings > App. |
| `Skip sponsor reads` | Skips the part of a video where its English or Russian captions read out a sponsor message or ask you to use a promo code or link, and shows Undo. Starts off. Turn it on in Hushfeed settings > Feed filter. |
| `Skip the splash ad` | Lets you stop the full-screen ad TikTok can show while it starts up. Starts off. Turn it on in Hushfeed settings > App. |
| `Skip update checks` | Lets you stop two background tasks TikTok uses to check for updates, one of them when your phone starts. Starts off. Turn it on in Hushfeed settings > App. |
| `Smaller text sizes` | Adds three stops below the smallest size on TikTok's own Text size slider, so text and everything around it can be smaller than TikTok allows. Starts off. Turn it on in Hushfeed settings > App, then pick a stop in Settings and privacy > Accessibility > Text size and restart TikTok. |
| `Split activity list` | Shows the Inbox's Activity page as two lists, your newest comments on top and likes below, each scrolling on its own, with a bar between them that swaps them or hides the lower one. Starts off. Turn it on in Hushfeed settings > Inbox. |
| `Stay on the video in full screen` | When a video ends in TikTok's full screen view, it stays on that video instead of moving to the next one. Swiping still moves on. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Stop on-device AI profiling` | Lets you stop TikTok's built-in AI engine from starting, so it doesn't get a copy of everything TikTok logs about your use. Starts off. Turn it on in Hushfeed settings > Privacy. |
| `Stop recording watch history` | Stops TikTok adding the videos you watch to your Watch history. Starts off. Turn it on in Hushfeed settings > Privacy. |
| `Stop saving search history` | Stops TikTok saving your new searches on your phone. Starts off. Turn it on in Hushfeed settings > Privacy. |
| `Stop search autoplay` | Stops videos in search results from playing by themselves. Starts off. Turn it on in Hushfeed settings > App. |
| `Stop video looping` | Stops a video at its end instead of playing it again. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Story controls` | Lets a story replay when it ends instead of moving on and keeps a photo story on screen until you tap or swipe. Starts off. Turn it on in Hushfeed settings > Playback. |
| `Subtitle tools` | Lets you make captions bigger, change their background and keep them in clear display, bring back TikTok's captions switch where it's missing, skip the part of a video whose caption has a promo word you list, and save subtitle files with downloaded videos. Starts off. Turn it on in Hushfeed settings > Feed screen, Feed filter for promo words, and Downloads for subtitle files. |
| `Swipe-left controls` | Lets a left swipe on a video open its comments, open the popup that saves it to one of your collections, or do nothing, instead of opening the creator's profile. Starts off. Pick an action in Hushfeed settings > Feed screen. |
| `Translate comments` | Translates comments as they load, using TikTok's own translator, so you don't have to tap Translate on each one. Starts off. Turn it on in Hushfeed settings > Comments, where more rows list languages TikTok's automatic translation should leave alone, keep videos in the language they were made in, pick the language translations come out in, send them to DeepL, Google Cloud Translation or an OpenAI-compatible server with your own key instead of TikTok's translator, and add TikTok's translate button beside the comment count. |
| `Translate one comment` | In Comments, set `Comment translation languages` to codes such as `es, en` for Spanish and English. |
| `Trust user certificates` | Lets TikTok trust security certificates you install yourself, so a tool like mitmproxy can show what the app sends. |
| `Turn off haptics` | Stops the little vibrations TikTok makes when you tap or hold things. Starts off. Turn it on in Hushfeed settings > App. |
| `Turn off screen transitions` | Opens and closes TikTok's screens without the sliding animation, so moving around feels quicker. Starts off. Turn it on in Hushfeed settings > App. |
| `Turn profiles and comment pictures on tablets` | On a tablet where TikTok lets its main screen turn, a profile opened from search and a comment's picture turn with it instead of flipping the screen to portrait. Works as soon as you patch it in, with no switch. |
| `UI scale` | Makes TikTok's whole interface smaller, text and buttons alike, so more fits on screen. Pick a size in Hushfeed settings > App, then restart TikTok. |
| `Use non-personalized search` | Shows search results that aren't tailored to your account. Starts off. Turn it on in Hushfeed settings > App. |
| `Use system font` | Shows TikTok's text in your phone's own font, in one of 26 fonts that come with Hushfeed or in a .ttf or .otf font file you import, instead of TikTok's, and can use your phone's emoji too. Starts off. Turn it on in Hushfeed settings > App, then restart TikTok. |

## Help

### Logging in fails

- Turn off Private DNS, AdGuard or any other ad blocker while you log in. They can block the addresses TikTok checks a login against.
- After several failed tries TikTok stops taking new ones for a while. Wait an hour, then try again.
- Facebook login can't work on a patched build, because Facebook checks the app's signing key and yours isn't TikTok's. Log in with your email or phone number and a code, or with Google.
- If a login stalls with Hide CAPTCHA popups on, turn it off and restart TikTok. None of the Feature Gate Lab presets touch a CAPTCHA.

### Patching stalls partway

The manager has probably run short of memory. If it says the patcher ran out of memory with a 1024 MB or 1536 MB heap, patch the bundle (`.apkm`) from [step 1](#install) instead of the APK. It needs less memory, and on a 3 GB device it finished where the APK failed. In Manager 2.0, also check that **Use embedded VM** is on under **Settings > Patcher**, close other apps and start again. If it stops while Manager is in the background, allow it under **Battery optimization** on that same page. On an older Manager, set **Settings > Process runtime** to 1,024 MB instead, or 512 MB if it still stalls. If you picked `AMOLED dark theme`, turn off its `Switch in Hushfeed settings` option and patch again. That switch changes TikTok's code across the whole app. It saves memory. On a 32-bit Manager, every Hushfeed patch fits on the bundle and on the APK, though the APK gets close to the limit. Change app name, Custom launcher icon and Hide Play Store update offer decode resources too. You can leave them out if memory stays tight, except for Hide Play Store update offer when the installed copy already used it.

### Choosing patches

Start with the recommended patches in Simple mode. Optional removal patches come with the feature losses listed in their descriptions. The release checks apply all compatible patches together. They don't cover every sign-in method or runtime combination.

Pause can't put removed files back. To restore them, patch the original file from [step 1](#install) with those removal patches left out. Use the same signing key and the same package name as the installed copy, including the Clone app package name if you used it. Install over your existing copy without uninstalling it. If that copy used Hide Play Store update offer, keep it selected so the version code doesn't drop.

### TikTok stays in English after removing language packs

Remove unused language packs keeps every TikTok language until you list some in its **Languages to keep** option. `all` or a blank option keeps them all, and a list such as `en,tr` keeps just those. English always stays as the fallback. If you first picked this patch with a bundle older than v0.67.0, the option may still say `en`, so check it. Hushfeed's own settings translations are separate from TikTok's language packs.

Pause and a settings import can't bring back a language removed at patch time. Repatch a clean official APK with that language kept, using the same package name (Clone app included) and the same signing key, and install it over the existing app so your account stays. If you used Hide Play Store update offer, keep it selected so the version code doesn't drop.

### A second TikTok beside the store app

Select Morphe's Clone app patch, with its Update permissions and Update providers options left on, and keep Hushfeed's Run beside the store app selected (Simple mode includes it). Clone app alone gives the copy a new package name that TikTok's servers won't issue a device ID to, so logging in fails. Change app name helps tell the two icons apart. Keep Fix Google login selected too. If Google sign-in still fails in the copy, log in with your email or phone number and a code.

### Is it Hushfeed? Pause it and see

**Hushfeed settings > Pause and diagnostics > Pause Hushfeed** turns off the runtime features from the next start. Your settings stay as they were, and turning Pause off brings them back after a restart. A diagnostic export made while paused says so at the top. If a problem stays while paused, compare with an official TikTok build before you blame any patch.

Pausing turns off the screen-time budget as well, so with Wait a day to loosen the budget on, Pause is refused until the day starts over. App lock stays on, so pausing can't be used to get past it.

A few patches change TikTok with no switch in front of them, and Pause can't reach those:

- Settings itself, which is how you get back to the switch.
- Accent color, Hide Play Store update offer, Change app name and Custom launcher icon.
- Disable screen capture detection, Disable login requirement, Fix Google login and Fix Spotify login.
- Block P2P video relay and the five patches that take files out of the app: Remove content credential and card scanner assets, Remove unused language packs, Remove creation tools, Remove LIVE extras and Remove voice tools.
- In Downloads, the folder and file name you picked still apply, as do the fallback to a clean video address and the save button on stickers.

### TikTok closes right after it opens

If TikTok crashes within a minute of starting three times in a row, Hushfeed pauses itself on the next start, says so in a toast on TikTok's first screen, and the top of Hushfeed settings offers **Turn Hushfeed back on**. TikTok may clear most of what it has saved after those crashes, so you might see its interest picker again, but your Hushfeed settings survive.

If you can't reach the settings at all, create an empty file named `hushfeed-safe-mode` in `Android/data/com.zhiliaoapp.musically/files/`. From a computer with adb that's `adb shell touch /sdcard/Android/data/com.zhiliaoapp.musically/files/hushfeed-safe-mode`. Hushfeed stays paused while the file is there, a toast says so each time TikTok starts, and Turn Hushfeed back on deletes it.

### A save didn't finish

If TikTok closes while saves are still going, the next time you open it the download recovery banner names the ones that didn't finish, or that Hushfeed can't confirm, and how many of their files are missing. Files that already reached your gallery count as saved and are left alone. Nothing picks a save up again by itself, so save it again if you still want it. The note Hushfeed keeps for this stays inside TikTok's own storage and holds no links or tokens. On Android 9 and older, a file that's still being written is noted by its own path, which is the name it's saved under and can include the creator and the video ID, until it's confirmed. Each save's entry goes when the save ends or once the banner has named it.

LIVE recordings keep recovery files inside the app until Hushfeed verifies the saved copy. After an interruption, Hushfeed tries to save the complete part. If it can't, Retry opens the retained recording's actions. You can retry saving it, export its files or delete them. Older files with an unknown save history and damaged recovery records offer export or deletion. Finish that recovery before starting another recording. Clearing the app's data or uninstalling it removes these files.

On Android 14 and newer, a LIVE recording with the `Screen` source asks Android for the entire screen, so the choice between one app and the whole screen doesn't come up. Android still asks you to allow each new recording.

### A photo post saved as a video still has TikTok's watermark

**Download as video** can make a clean MP4 from a photo post and its soundtrack. Turn on **Remove watermark** or **Save photo posts as a video** in **Hushfeed settings > Downloads**. TikTok handles posts with live photos and tracks it doesn't make available to Hushfeed.

For a post with no soundtrack, **Download original photos** saves the photos separately unless **Save photo posts as a video** is on. Choose **Download image** to save a single photo.

### A LIVE bid or a payment fails

A bid from a patched TikTok can fail with "Bidding is temporarily unavailable", and other payments may be refused the same way. TikTok's security library reads the app's signing certificate while it signs those requests, and a patched TikTok carries your manager's. Bid and buy from the official app.

### Profile and Inbox are pure black, but I didn't pick AMOLED dark theme

That's TikTok's own dark mode. It paints Profile and Inbox black and leaves the comment, share and search sheets dark gray. AMOLED dark theme is what turns those sheets black as well, and with a color picked in its options, Profile and Inbox take that color too. If you patched it in and want the grays back, turn off AMOLED dark mode in Hushfeed settings > App and restart TikTok. That switch is only there when the patch's `Switch in Hushfeed settings` option was left on.

### Coming from Kveld

Kveld's patches now live on Codeberg. Its latest stable release (v2.14.1, checked December 28, 2026) targets TikTok 48.3.3. When that isn't the version Hushfeed supports, patch Hushfeed's version and leave Kveld's TikTok patches off. If you pick both bundles in Manager anyway, turn off these ten Kveld patches, because each does the same job as the Hushfeed patch of the same name: Always Show Publish Date, Block P2P Video Relay, Ghost Mode, In-App Browser Privacy Guard, Remember Clear Display, Remove Voice Tools, Show Author Region, Show Exact Counts, Stop Video Looping and Use System Font. Also leave off Allow Screenshots, Camera & Microphone Indicator, Login Compatibility Fix, Remember Playback Speed, Resume Video After Scroll and SIM Region Selector. They have other names but change the same spots in TikTok as Hushfeed patches do. Kveld's Watch LIVEs Unseen is a switch inside Hushfeed's Ghost Mode, and Hushfeed's `Feed filter` covers what Kveld's Feed Ad Blocker does. The optimizer patches Hushfeed adapted from Kveld are under [Credits](#credits).

## Going back

- **To plain TikTok.** Save your settings first if you might come back (**Backup and restore > Back up settings**). Then uninstall the patched TikTok and install TikTok from Google Play. Android won't put one over the other because they're signed with different keys, and uninstalling clears the app's data, so you'll log in again.
- **To an older Hushfeed.** Download that release's `.mpp` from the [releases page](https://github.com/SysAdminDoc/hushfeed/releases), load it in Morphe Manager as a local bundle, then patch and install as usual. With the same signing key it installs over the current build and keeps your login and settings.
- **Keep the signing key.** Android only installs an update over the old app when both carry the same key. Don't reset the manager's key, and take it with you when you move to a new phone or reinstall the manager. A build signed with a new key means uninstalling first.

## Supported target

- App: TikTok, the global package `com.zhiliaoapp.musically`
- Version: [48.4.2](https://www.apkmirror.com/apk/tiktok-pte-ltd/tik-tok-including-musical-ly/tik-tok-including-musical-ly-48-4-2-release/), on APKMirror since 2026-12-25.
- Build: version code 2024804020, arm64-v8a and armeabi-v7a, nodpi, minSdk 23
- SHA-256 of the APK every patch was verified against: `18eaa8e778651cf22175d6856762ec4fbf901cdd8fdf728368824a8b891e6c83` (48.4.2)
- TikTok Lite, since v0.84.0: [47.8.2](https://www.apkmirror.com/apk/tiktok-pte-ltd/tiktok-lite-save-data/tiktok-lite-save-data-fast-47-8-2-release/), the package `com.zhiliaoapp.musically.go` (version code 470802), SHA-256 `2de4c027f0b9ff6ee9c9712d2987cd2c078a6bc30cb953cadf247bce88b8c2a3`. Lite is built from its own code, so its patches come one at a time. The first ones are Settings, Diagnostic tools, Feed filter, Change app name, Trust user certificates, Disable screen capture detection, Network request report, Block contact list access, Block installed app scanning, In-app browser privacy guard and Camera and microphone indicator. SIM spoof, Ghost mode, Always show publish date, Show author region, Sanitize sharing links and Downloads work there too. Lite's Ghost mode hides story views, profile visits, typing and online status. Its publish date shows next to the creator's name, and the country a video was posted from comes right after it. Profile grids there get dates, video lengths and the switch that hides view counts, but not the corner, gap or sort options. A link Lite shares comes out in full without its tracking, since the short link Lite would make carries the tracking with it. Lite's own save shows up on videos whose creator turned downloads off, and with Remove watermark on its copies come without the watermark. The folder and file name options stay TikTok only. Dark mode is Lite's alone, since TikTok has its own dark mode switch. Keep playing in the background works in Lite too, with Hushfeed's own notification to pause the video, play it again or close it. Lite's long-press menu has no background play row, so that second switch is TikTok only. In Lite, Double tap can be set to do nothing so a stray double tap doesn't like the video, and Clear display stays on as you swipe (the other double tap actions and automatic clear display are TikTok only). Feed tab navigation hides the Lite feed and bottom tabs you pick. For You, Home and Me always stay, and Me is your way into Hushfeed settings there. Hide video overlays takes the buttons on the right, their counts, the caption and the search suggestion off Lite's videos, each with its own switch. In Lite, tap the menu button at the top of your profile and pick Hushfeed, or press and hold the app's icon and pick Open Hushfeed settings.
- PineDrama, TikTok's drama app, has its own patches in [HushPine](https://github.com/SysAdminDoc/HushPine).

On Windows, check your download with `Get-FileHash -Algorithm SHA256 .\tiktok.apk`. On Linux or macOS it's `sha256sum tiktok.apk`.

Hushfeed declares one TikTok build at a time, the newest stable one it's been checked against. When a newer build is supported, the old one is dropped in the same release. On any other build a patch can fail loudly when its anchor moves, or worse, land in the wrong place.

### Why you have to fetch that APK yourself

Google Play only ever serves the newest build it thinks your device can run, so the copy on your phone may not be 48.4.2, and Play can't be asked for an older one. Take the file from APKMirror (step 1 of [Install](#install) says which one) and patch that, not the installed app.

Morphe Manager 2.6.0 and newer can also get the file from a download helper app you've trusted in Settings > APK download helper, and it checks that file like one you picked yourself. The package and version have to match, and on Android 11 or newer so does TikTok's signature, which Hushfeed declares. When Manager can't check the signature, it says so before you continue.

APKMirror sometimes lists more than one file for a TikTok version. The bundle and the arm64-v8a + armeabi-v7a APK carry the same build, but an APK marked for one architecture alone can be a separate compile with the same version code, where nearly every obfuscated class and method name Hushfeed's patches look for is different (47.7.3's arm64-v8a file was one). Hushfeed checks for that before it patches anything and stops with a message naming the file to use, since patching it would fail some patches and hook others into the wrong code.

APKMirror also offers some TikTok releases as bundles, using an `.apkm` file, and 48.4.2 has one beside the APK. Morphe Manager merges a bundle into a single APK and keeps TikTok's file paths, so everything works on it, and it needs less memory for the bundle than for the APK. The desktop CLI's merge moves the resource files around, and Accent color, AMOLED dark theme and Custom launcher icon refuse that result, so on a computer patch the plain 48.4.2 APK instead.

## Verify a download

The [latest release](https://github.com/SysAdminDoc/hushfeed/releases/latest) ships `SHA256SUMS.txt` beside the `.mpp`. Hash your download with `Get-FileHash -Algorithm SHA256 .\patches-<version>.mpp` (or `sha256sum` elsewhere) and compare it with the line for that file.

The bundle is byte reproducible, so you can also build the release's tag yourself and compare the checksum.

## Building from source

You need JDK 21 or newer and an Android SDK set in `local.properties`. No GitHub token is needed: the Morphe patcher comes from Maven Central and the Gradle plugin from the Plugin Portal. On Windows, run the runtime tests on JDK 25, since JDK 21 there couldn't replace a file through `File.renameTo`.

```bash
pwsh -File scripts/gen-patch-defaults.ps1
./gradlew :patches:generatePatchesList
./gradlew :extensions:tiktok:test
./gradlew :patches:test
./gradlew :patches:buildAndroid
```

The patch tests read the stock TikTok APKs from the folder `HUSHFEED_FIXTURE_DIR` names, which [CONTRIBUTING.md](CONTRIBUTING.md) covers along with the release steps. The finished bundle is `patches/build/release/patches-<version>.mpp`, with `bundle.sha256` beside it. Publish that one. The copy in `patches/build/libs` gets turned back into a plain jar by later Gradle tasks, and Morphe Manager then shows zero patches. Two clean builds of the same commit give the same file and checksum.

For Android 17 emulator checks, use Android SDK Command-line Tools 23 and inspect the new AVD's `.ini` target before launching it. Tools 12 can misread `android-37.1` as `android-0` even when creation succeeds. Run `python scripts/verify-native-alignment.py <apk>` to check native LOAD alignment, stored ZIP offsets and RELRO ranges that overlap writable data on 16 KB pages. Safely isolated RELRO LOAD segments are accepted. A 16 KB image still needs actual TikTok launch and playback checks. A static pass doesn't prove it runs.

To add a language to the settings screen, copy one of the tables under `extensions/tiktok/src/main/l10n/` (the tab separated `de.tsv` or the Weblate style `in.csv`) to your language code, translate the right column, then run `python scripts/gen-l10n.py` and `./gradlew :extensions:tiktok:test`. Use the code Android reports, so `in` rather than `id`. The tests fail on any settings text that's missing from a table.

The patch audit's catalog check is `pwsh -File audit/run-audit.ps1 -Validate`. To check a saved report without changing it, use `-ValidateResults -Results <report> -OutDir <evidence folder>`. A current result needs its exact definition, build receipt and APK identity, unchanged evidence files, and the same executable inputs as the build being qualified. Each check keeps its own input digest, so a partial rerun cannot qualify older checks. Documentation or release-script changes alone leave the digest unchanged. Old or mixed-build records stay historical. The [audit routine](concepts/patch-development.md#patch-audit) covers the device builder's `.audit-build.json`, shared device leases and receipt-bound screenshot verdicts.

On Windows, device builds, probe installation, the probe tools, the injected-register check and audit runs need `-LeaseDir <shared lease folder>` and `-ChatIdentity <task identifier>`, or `HUSHFEED_DEVICE_LEASE_DIR` and `HUSHFEED_CHAT_IDENTITY`. Every device command checks the exact serial and current ownership. Existing leases are never reclaimed automatically, including expired ones. Local builds and offline audit checks don't acquire a device lease.

Where things live:

- `patches/`: the Kotlin patches and their fingerprints.
- `extensions/tiktok/`: the Java code that runs inside TikTok, with its Robolectric tests. The settings translations are in `src/main/l10n/`.
- `scripts/`: patching and checking scripts, including the apply check and the whole-app walk every release runs.
- `tools/`: release text and What's new generation, plus the test-only verification probe a device check drives.
- `audit/`: the patch audit. `catalog.json` says how to prove each patch works on a phone, `run-audit.ps1` runs those checks, and `results/` keeps what each TikTok version showed. The steps for a new version are in the [development map](concepts/patch-development.md#patch-audit).
- `patches-list.json` is the generated patch catalog. `patches-bundle.json` is the Morphe source index for the published bundle and only changes at release time. Its description includes that release's grouped change list so Morphe Manager can show it right away.
- [App and patch development map](concepts/patch-development.md): the target boundary, the source modules and how to add a patch. The research lives beside it in the [TikTok app audit](concepts/tiktok-app-audit.md), the [network and power measurements](concepts/runtime-observation.md) and the [measured TikTok runtime](concepts/runtime-results-2026-10-09.md).

### Add-on bundles

A bundle patched in beside Hushfeed can hang its own settings off Hushfeed's. These stay put, and `AddonContractTest` fails if one changes: `TikTokPreferenceFragment`'s `createMasterMenu(Context, PreferenceScreen)` and `onResume()`, the home page rows keyed `section_interface`, `section_feed_filter`, `section_feed_navigation`, `section_playback` and `section_screen_time` on the main page (an add-on's row goes in after the first of them it finds), and the public `SettingsMenuPreference`, `SectionHeadingPreference`, `SettingsHeaderPreference`, `SettingsUi`, `L10n` and `HushfeedPause` members that test lists. Anything else in the settings code can move between releases.

## Privacy

Hushfeed has no server of its own and collects nothing. Everything it adds runs inside TikTok on your phone.

With Archive new posts on, choose Watch creator in a profile's share sheet to put them on a list that stays on this phone. TikTok is asked for their posts only when you tap Save new posts in that sheet, never on its own. Watching someone here doesn't follow them on TikTok.

Under Downloads, Upload to WebDAV can send a copy of a new gallery video to an HTTPS folder you choose. It uses the username and password you enter for that folder. It retries temporary failures twice. The folder belongs to the TikTok account that set it up.

Locked vault keeps new MP4 saves encrypted on this phone. They skip the gallery and WebDAV. Use your screen lock to export a copy before clearing app data or uninstalling. LIVE recordings still go to the gallery. Both options start off.

When you save a video, a photo, a sound, subtitles, a sticker or a profile picture, it downloads that file over HTTPS from the address TikTok's own data holds for it. When that address is on TikTok's own servers (tiktokv.com), the download carries TikTok's sign-in cookie for that address, as TikTok's app does there. No other site gets a cookie. It won't fetch from an address on your own network, and those downloads connect directly even when Network proxy is on. Copy the full link for short links, which is off unless you turn it on, uses the same path to see where a vt.tiktok.com, vm.tiktok.com or tiktok.com/t/ link leads. Open shared links privately, a Ghost mode switch that's also off until you turn it on, opens a short link you tap in another app the same way, once, with no cookie, TikTok header or device ID, and reads only where it points before TikTok gets the full link without who shared it. Network proxy, once you turn it on, also checks that your proxy answers when TikTok starts and when it comes back to the screen. If your proxy has a password, TikTok signs in through a small relay on the phone's own loopback address. Another app on the phone could reach that relay while TikTok is open, but it never sees the password, and the relay only connects to the domains TikTok itself uses, so nothing else can ride your proxy through it. Check for Hushfeed updates (Hushfeed settings > App) is off too until you turn it on. Then, at most once a day when TikTok opens, it asks api.github.com for this project's latest release and shows a card if there's a newer one. GitHub sees that request like any other visit, with your Hushfeed version in it and nothing else about you. Identify the song with Shazam, a choice for long press or double tap, sends Shazam a fingerprint of 12 seconds of the video's sound when you use the gesture, and only then. The audio itself stays on your phone, and the request carries no account and the same fixed place and time zone for everyone. The Find song button on paused videos does the same when you tap it. Translate on paused videos, off until you turn it on, hands the picture you tapped it on to the Google Translate app or the Google app on your phone, and that app sends it to Google to read. Translation service, under Comments, is TikTok until you pick DeepL, Google Cloud Translation or an OpenAI-compatible server. Then the text of each comment you translate goes to that service with your API key, and nothing else does. Hushfeed sends it straight to api-free.deepl.com or api.deepl.com, translation.googleapis.com, or the base URL you typed, which has to be https unless it's this phone or your home network. The key is saved encrypted on this phone and never goes into a backup, a preset or the diagnostic report. If the service doesn't answer, TikTok's own translation shows instead. Anything else, like translating a comment with TikTok picked or blocking a creator, goes through TikTok's own code to TikTok's servers.

The only web addresses written into Hushfeed's code are github.com and api.github.com for this project, ko-fi.com for the Support Hushfeed row, which opens in your browser only when you tap it, gitlab.com, gnu.org, apache.org and openfontlicense.org for licence texts, git.iem.at and central.sonatype.com for the source links in the MP3 encoder's notice, codeberg.org for the source link of the patches Hushfeed adapted from Kveld, tiktok.com for the share links TikTok itself uses and for the LIVE page `Watch LIVEs signed out` opens while you're signed out, support.tiktok.com for TikTok's help page on banned accounts, which opens in your browser only when you tap it, music.youtube.com for the Find the sound on YouTube Music gesture, amp.shazam.com for Identify the song with Shazam, api-free.deepl.com, api.deepl.com and translation.googleapis.com for a comment translation service you pick, and accounts.spotify.com, Spotify's sign-in page, which Fix Spotify login opens inside TikTok only when you tap Add to Spotify. Links to other apps in bios (off until you turn it on) adds www.instagram.com, www.snapchat.com, www.youtube.com, x.com, www.twitch.tv, www.threads.com and www.facebook.com. Each one goes in front of a username the bio already shows, and only a tap on that name hands the page to that app or your browser. There's also localhost, the phone itself. Disable telemetry points TikTok's telemetry uploads there, so they never leave the phone. A Live Photo saved as a Motion Photo carries ns.adobe.com, ns.google.com and www.w3.org in its metadata, because that's how the format names its fields. Nothing ever connects to them. A test fails the build if another one turns up.

The diagnostic report and a feed capture stay on your phone until you copy or save them. They leave out web addresses, login tokens and cookies, device ids, the ids of videos, comments and messages, and creator names and handles. The report does name the Hushfeed settings you've changed, so a bug report shows which switches are on, but never the words, names or addresses you typed into one. If you patched TikTok with another bundle as well, the report names that bundle's code by its package name, which helps tell whose code a crash came from. Read one through before you share it anyway.

## Credits

Hushfeed stands on a lot of other people's work, and the licence asks that this stays visible.

- [icysymmetra/tiktok-patches-for-morphe](https://github.com/icysymmetra/tiktok-patches-for-morphe), the Metra patches this project was forked from. Most of the original patch set, the settings framework and the Feature Gate Lab come from there, as does the release history below 0.8.0 in the changelog.
- [kveld9/kveld-morphe-patches](https://codeberg.org/kveld9/kveld-morphe-patches) for the eight optional TikTok optimizer patches and the extra Npth telemetry coverage, adapted from v1.23.1 at commit `fcb1768620b8f98a6dd31e801074589ce9a63356`. That commit was on GitHub. The project has since moved to Codeberg, so the link goes to its home there.
- [ReVanced](https://gitlab.com/revanced/revanced-patches), whose TikTok patches the whole lineage continues, and [RookieEnough/De-Vanced](https://github.com/RookieEnough/De-Vanced), which upstream was built from.
- [hxreborn/hxreborn-tiktok-patches](https://github.com/hxreborn/hxreborn-tiktok-patches) for the inbox injectors, the telemetry patch, the risk control CAPTCHA hook and several feed card filters.
- [BlueDragon4251/tiktok-patches-for-morphe](https://github.com/BlueDragon4251/tiktok-patches-for-morphe) for the seen video filter, the gate recorder and the download quality ideas.
- [eduardo3677-ai/tiktok-patches-for-morphe](https://github.com/eduardo3677-ai/tiktok-patches-for-morphe) for Ghost mode.
- [na-x-ril/onlynazril-patches](https://github.com/na-x-ril/onlynazril-patches) for the rule Hide CAPTCHA popups uses to tell a browsing puzzle from a sign-in one, Show commenter handle and region, the imported font in Use system font, and Profile background.
- [@lyyako](https://github.com/lyyako) for the sanitize sharing links hook, the seekbar patch, the anti-recording patch, `Open external links directly` and `Always show publish date`.
- [@oscski](https://github.com/oscski) for `Disable the long press repost`.
- [@inxomnyaa](https://github.com/inxomnyaa) for `Smaller text sizes`, `UI scale` and the home top bar hook in `Hide the Tako bubble`.
- [@Anto426](https://github.com/Anto426) for Ghost mode's `Excluded accounts` and its friends picker.
- [@CxdeBits](https://github.com/CxdeBits) for splitting `Remove feed ads` into separate switches.
- [marin-m/SongRec](https://github.com/marin-m/SongRec) for the Shazam fingerprint behind `Identify the song with Shazam`, ported to Java from its Rust code.
- [Google Fonts](https://github.com/google/fonts) for the 26 fonts behind `Pick a built-in font`. They're under the SIL Open Font License 1.1, apart from Permanent Marker and Special Elite (Apache License 2.0).
- The [Morphe](https://github.com/MorpheApp) team for the patcher, the manager and the patches template.

Files that came from another project keep their original notices, and files written here say so in their header. A test holds every source file the bundle ships to having one, so a file cannot arrive without saying where it came from.

The notices are also in the app, under Hushfeed settings > About Hushfeed > Licenses, because Morphe asks that they reach the person using the software and not just the person reading the source.

## Notes

- Hushfeed is not affiliated with TikTok, ByteDance or Morphe. "For Morphe" describes compatibility, nothing more.
- Patching a client TikTok didn't ship is your call. Some accounts see CAPTCHA checks or find that follows don't land on patched builds. Follow diagnostics says so when it happens.
- Everything Hushfeed adds runs inside TikTok, as TikTok, with TikTok's permissions. Installing a patched build is the same trust decision as installing any app, and the source is here so you can read it first.
- This repository and its [GitHub releases](https://github.com/SysAdminDoc/hushfeed/releases) are the only official source. Anything else offering a Hushfeed build wasn't made here.
- Bugs and concrete feature requests go in the [issue tracker](https://github.com/SysAdminDoc/hushfeed/issues), with the TikTok version and the patch involved. Questions and general chat go in [Discussions](https://github.com/SysAdminDoc/hushfeed/discussions), where release news is posted too.

## License

GPLv3, inherited from the projects Hushfeed was built on. See [LICENSE](LICENSE) and [NOTICE](NOTICE). The same notices are reachable on a patched phone under Hushfeed settings > About Hushfeed > Licenses.
