# Changelog

Every Hushfeed release, newest first.

## Unreleased

### Features

* `Export your account lists` in Hushfeed settings > Privacy saves a copy of your reposts, likes, Favorites, comments, following and blocked accounts before you clear anything. Pick the lists you want and each one lands in Download/Hushfeed as its own CSV file, with links, usernames, dates and captions where TikTok gives them. It reads at a person's pace, shows a running count with Stop, and never removes a thing (#863).
* `Import creators to hide` in Hushfeed settings > Feed filter fills `Creators hidden on this phone` from a file. Pick a following or blocked list Hushfeed saved, a text file with one @username or profile link per line, or the JSON file from TikTok's Download your data, whose block list is read. Names already hidden are skipped, the notice says how many were added, and Undo puts the list back. It all stays on your phone, so nobody is blocked or followed on TikTok (#863).
* `Separate settings for @name` gives a TikTok account its own Hushfeed settings. Turn it on in Hushfeed settings > Backup and restore and the account starts from what's set now, while your other accounts keep the shared settings. After you switch accounts in TikTok, the green restart button says whose settings the restart loads. Safe mode and Pause stay the same for every account (#864).
* `Description text size` and `Author text size` work in TikTok Lite now. Set them in Hushfeed settings > Feed screen and the caption under a video, its hashtags and mentions with it, and the creator's name and post date take the size you picked. Set one back to 0 and Lite's own size comes back from the next video (#860).
* `Show the progress bar` works in TikTok Lite now. Lite's thin bar along the bottom of a video shows on every video while it plays, not just the few Lite picks. It's on by default, and the switch is in Hushfeed settings > Playback (#860).
* `Show the time beside the progress bar` works in TikTok Lite now. Turn it on in Hushfeed settings > Playback and the time played and the video's length show just above the right end of Lite's thin bar, and go away with the bar (#860).
* TikTok Lite can block a sound now. Long press the spinning music disc beside a video and Hushfeed skips every video with that sound, the same list `Hide videos with blocked sounds` uses in Hushfeed settings > Feed filter. Undo on the banner puts it back. A plain tap on the disc does what it always did (#860).
* `Hide the LIVE button` works in TikTok Lite now. Turn it on in Hushfeed settings > Feed screen, restart TikTok Lite, and the LIVE icon at the top of the feed is gone (#860).
* `Favorites in place of Save` in Hushfeed settings > Feed screen is new for TikTok Lite. Some accounts get a Save button in the right column where others have Favorites. This gives you Favorites there and moves Save to the share menu, and hiding Favorites in the right column now takes Save too (#860).
* `Search in place of Explore` in Hushfeed settings > Feed tabs is new for TikTok Lite. The Explore tab in the bottom bar turns into Search and opens the same page as the magnifier at the top (#860).
* `Hide the comment bar on opened videos` works in TikTok Lite now. It hides the Add comment bar under videos you open from a profile, its reposts or a chat (#860).
* `Description text size` sizes the captions of photo posts in TikTok Lite too (#860).
* `Hide stories tray` works in TikTok Lite's Inbox now. Turn it on in Hushfeed settings > Inbox and the row of story circles folds away (#860).
* `Playback quality` works in TikTok Lite now. Pick Highest, a size like 720p or a lighter one for mobile data, set a bitrate limit, or let the phone's video decoder run from the first video, all in Hushfeed settings > Playback (#860).
* `Sort loaded videos on profile grids` works in TikTok Lite now. Pick Newest first, Most viewed first or another order in Hushfeed settings > Feed screen and the videos a profile has loaded line up that way, more of them as you scroll. Your drafts and story tiles stay where Lite put them (#860).
* `Resume videos after scrolling` works in TikTok Lite now. Scroll back to a video you left halfway and it picks up where you were, in this session. A video you watched to the end starts over. It's on by default, and the switch is in Hushfeed settings > Playback (#860).
* Find song's YouTube Music button opens Morphe's YouTube Music when Google's app isn't installed. With both installed, Google's still opens (#865).
* `My profile photo on this phone` takes an animated GIF or WebP now, and it moves on your phone (Android 9 and up, with animations turned on). Like a still one it's never uploaded, so everyone else still sees your real photo (Discussion #816).
* Searching Hushfeed settings for "audio delay", "out of sync" or "lip sync" now finds `Allow hardware decoding at startup`.
* New `Switch off TikTok's report services` patch, which isn't picked for you. It turns off TikTok's network traffic report service, and in TikTok Lite it adds the six flags that keep Google's Firebase Analytics from collecting, the ones TikTok already ships in its main app. It's set while patching, so Pause can't undo it. Patch again without it to get them back.
* `Allow hardware decoding at startup` covers every video now, on TikTok and TikTok Lite. TikTok's server can tell a phone to decode all its videos in software, which drains the battery and heats the phone, and until now the switch only changed the first videos after a restart. The diagnostic report also says which decoder TikTok's server picks for your phone. Restart TikTok after changing it.
* `Feed tabs to keep` has up and down arrows beside each feed tab now, so you can put Following or Explore ahead of For You along the top of the feed. Save, then restart TikTok when Hushfeed asks (#867).
* `Yellow counts for private lists` works in LIVE now. Tap a name in a LIVE and the card's followers and following line turns yellow if that person keeps those lists private. TikTok leaves that out of LIVE, so Hushfeed asks it for the profile once per person while the switch is on (#549).
* `Start every launch muted` in Hushfeed settings > Playback starts the feed muted each time TikTok opens, even if you turned the sound on last time. Turn the sound on and it stays on until you close TikTok. It's off by default.
* `Keep a video zoomed` in Hushfeed settings > Playback leaves a feed video at the size you pinched it to when you let go. Pinch it back or move to another video to see the usual size again. It's off to start, and TikTok needs a restart to apply it (#732).
* Colors of your own for what's around a video: each button beside it, each count, the LIVE button, the tab names above the feed, the bottom bar and the progress bar. Comment text and commenter names take one too. Each has its own row in Hushfeed settings, on the Feed screen, Feed tabs, Playback and Comments pages, with presets, a hex code and sliders. They all start on TikTok's color (#732).
* `Glass behind the video buttons` in Hushfeed settings > Feed screen puts a strip of glass behind the buttons beside a video, so they stand out on a bright one. It's off to start (#732).
* `Heart for the likes count` puts a heart with the likes count on a profile instead of the word Likes. It's in Hushfeed settings > App and off to start (#732).
* `Hide the publish date` leaves the date out by the creator's name everywhere, also on videos opened from a profile, your favorites or search, where TikTok always adds one. It's in Hushfeed settings > Feed screen and off to start (#784).
* `Show the suggested search on paused videos` in Hushfeed settings > Feed screen puts the words TikTok suggests searching for under the play icon while a video is paused, and a tap searches for them. They show even with the search bar below videos hidden. It's off to start (#784).
* `Compact Share sheet` in Hushfeed settings > Share sheet hides the bar above the rows, with the title, the search and the close button. Use Back or swipe down to close Share. It's off to start (#784).
* `Caption labels above comments` in Hushfeed settings > Comments adds a line under the caption that `Caption above comments` shows: Photo or Live Photo, effects and templates like CapCut, and See translation. They're there even when you hide them on the feed. It's off to start (#784).
* `Move them on opened videos too` under `Move video buttons` puts the buttons in the same place on a video you open from a profile, your favorites or a message. It's off to start (#784).
* `Hide age-restricted LIVEs` in Hushfeed settings > Feed filter skips a LIVE TikTok marks as only for adults. A LIVE TikTok says nothing about stays, and it's off to start (#57).
* `Hide the PineDrama button` in Hushfeed settings > Feed filter puts TikTok's own Add to Favorites back in a mini drama's episode list, where a button that opens the PineDrama app took its place. It's off to start (#463).
* `Hold Like to repost` in Hushfeed settings > Feed screen reposts a video when you press and hold Like, the way TikTok does it on some accounts. It reposts without asking, letting go early stops it, and it's off to start (#675).
* `Clear display for stories` hides the progress bars, the name, the Close button and the bottom row over stories, video and photo ones alike, and stays on from one story to the next. Tapping still moves on and Back leaves. `Hide the reply box on stories` takes away only the message box. Both start off in Hushfeed settings > Playback (#836, #732).
* `Mark with a bin instead` puts a small red bin under an unsent message now, where it used to add a bin emoji to the message's own text. Photos and stickers get one too, and it sits beside the time when `Show message times` is on (#833).
* `Message every chat with a streak` under `Keep a streak going` adds every friend you have a streak with, so you don't have to pick them one by one or fix a name after someone changes their username. It checks who they are once a day, right before the first message, and each chat still gets one message a day. It's off by default in Hushfeed settings > Inbox. A long list also goes out in full now: a run that's still sending when its time is up carries on 15 minutes later, where each stop used to wait longer than the last (#626).
* `Glass title bar and message box` in Hushfeed settings > Inbox lets your messages and the chat's wallpaper show through the bar at the top of a chat and the box you type in, blurred on Android 12 and up. `Glass opacity` sets how much. Off by default (#866).
* `Visit profile in the story ring menu` in Hushfeed settings > Inbox puts a way to the account's profile first in the menu you get when you hold a story circle at the top of the Inbox. Off by default (#866).
* `Show full Activity text` reaches the Inbox list too. The Activity, New followers and System notifications rows get a second line, so "Maria and others liked your comment" isn't cut off (#717).
* Two new switches in Hushfeed settings > Inbox for an open chat. `Hide the time lines between messages` takes out the dates and times TikTok writes in the middle of a chat, and `Hide the forward button beside messages` takes away the small arrow next to photos and videos. You can still forward by holding a message. Both start off (#758).
* `No dimming behind glass` in Hushfeed settings > Feed screen keeps the screen behind a glass sheet, menu or dialog as bright as it was, so only the blur sets it apart. It's off by default (#866).
* `Smoother glass blur` in Hushfeed settings > Feed screen draws the blur in glass bars, buttons and sheets finer, with the colors behind the glass a little stronger. It needs Android 12 or newer and is off by default (#866).
* `Glass feed tabs` gives the tab names, LIVE and Search each their own piece of glass, in place of one long strip across the top (#866).
* `Use this date format everywhere` now covers the list of who reposted a video, your Activity, the Friends feed, reviews and every search page, on top of comments, search cards and chat headers. With `Show the time to the second` on, those places get the time too, in a short form (#866).
* `Glass progress bar` in Hushfeed settings > Playback runs the progress bar through a round strip of glass, with the video blurred behind it on Android 12 and up. It's off by default (#866).
* Hushfeed settings > Feed tabs can add Community, Shop, STEM, Drama and Series, and Nearby to the tabs above the feed when TikTok doesn't give you them. `Feed tabs to keep` moves them left or right like the others. What STEM, dramas and Nearby show depends on your region (#867).
* `Preview gifts` in Hushfeed settings > Playback shows gifts without sending them. A gift you send in a LIVE plays on your phone only, streaks included. Nothing goes to the host, no coins are spent, and a short note says so each time. Turn it off to send gifts for real (#868).
* `Hide your coin balance` in Hushfeed settings > Playback shows dots instead of your coin count in a LIVE's gift panel, for when somebody can see your screen. (#868)
* New `Repeat a section from the hold menu` switch on the Share sheet page. Press and hold a video, tap `Repeat a section` and pick a start and an end with sliders or half-second buttons. The video loops between them until you scroll away, and the picture moves along while you choose. It starts off.
* New `Only lock the Inbox` switch under `Lock TikTok` on the Privacy page. The feed opens without asking, and the Inbox, chats, notification pages and Hushfeed settings ask for the phone's unlock. `Not now` on the lock goes back to the feed, and incoming calls can still be answered.
* New `Open every reply at once` switch on the Comments page. Press and hold a comment with replies and tap `Show all replies`, and the rest of the thread opens page by page without tapping View more each time. It stops at 2,000 loaded comments, when you close the comments, or when TikTok stops sending replies.
* New `Recently hidden posts` row at the top of the Feed filter page. It lists the posts your filters hid since TikTok started, each with the rule that hid it, and a tap opens the post that once without changing the rule. Ads and LIVEs are left out, and nothing is saved. `Blocked caption words` and `Only show videos with these words` also show how many of the loaded posts the words you type would hide or keep.
* `Report a problem` saves the diagnostic report for you now. It lands in Download/Morphe, and the GitHub form that opens names the file so you know which one to attach. If the file can't be saved, the form opens the way it did before.
* `My name on this phone` in Hushfeed settings > App shows another display name or username on your own profile and on your comments. Nothing is sent to TikTok, so everyone else still sees your real ones (#814).
* `Smaller bar while you scroll`, under `Glass bar motion` where you pick the bottom bar's look, shrinks the whole glass bar while you swipe through videos or scroll a profile or the Inbox. It springs back to full size when the page stops. It needs Android 13 or newer and is off by default (#874).
* `Hide profile counts or tabs` in Hushfeed settings > App has `Likes count` in its list now, so you can hide the likes number on any profile. The word Likes, or the heart, stays where it is (#878).
* `Match suggested searches too` in Hushfeed settings > Feed filter checks your `Blocked caption words` against the search TikTok suggests on a video. That search often says "part 2" when the caption doesn't. `Recently hidden posts` shows you which search it was. It's off to start.
* **The diagnostic report says more about heat, lag and slow starts.** It names the switches that are heavy on the phone when they're in effect, even one you never touched. A feed capture also records TikTok's processor time, and the phone's heat level and battery current at its start and end. On Android 15 and up, the report lists how long the last five starts took to draw their first frame. (#859, #869)
* **Choose which rows your profile's menu shows.** `Hide rows in the profile menu`, under Hushfeed settings > App, lists every row behind the top right button, like TikTok Studio, Activity center, Offline videos and Your QR code. Balance and the TikTok Minis icons moved into the same list, and what you'd picked for them stays. Settings and privacy can't be hidden. (#877)
* `Keep the whole picture` in Hushfeed settings > Feed screen shows a tall video at its own size from the top edge of the screen, with the spare strip under it. Without it, `See-through status bar` grows the video until the strip is gone and its sides are cut off. It's off to start. (#876)
* `Find the switch causing this` in Hushfeed settings > Pause and diagnostics finds the one switch behind a problem. TikTok restarts a few times with some of your switches off and asks if the problem is gone, usually six to eight times. Then it names the switch, or the two that do it together, and you can turn it off or report it right there. Your settings stay saved, and stopping puts every switch back.
* `New posts skip the minimums` in Hushfeed settings > Feed filter, under Limits, gives a fresh post time to collect views and likes before your ranges hide it. Set it to 6 hours and a post from the last 6 hours stays even when it's under your minimum. A maximum still applies. It's off until you set it.
* Find song, and `Identify the song with Shazam` on a long press or double tap, try harder before they give up. When Shazam doesn't know the middle of a video's sound, they listen to its start and then its end, which helps when somebody talks over part of the song.
* Pick episodes to save right in TikTok's own episode list. Press and hold an episode's number there, then tap the others you want and hit Save, or use `Pick all`. Episodes TikTok shows a lock on can't be picked. It goes with `Save episodes button in the share sheet` in Hushfeed settings > Downloads, and the checklist in Share is still there (#463).
* `Times in comments jump there` in Hushfeed settings > Comments makes a time in a comment tappable. Tap 0:42 and the video plays on from that moment, with the comments still open. A time past the video's end stays plain text. It's off until you turn it on.
* `Remember a speed for each creator` (Settings > Playback, off by default) brings a speed you picked on someone's video back on their next one. Everyone else's videos start at 1x, or at your default speed. Hushfeed keeps it by account, for the last 500 creators, and `Clear creator speeds` empties the list.
* A blocked word, hashtag, creator or sound can now end on its own after a day, a week or a month. Pick how long under the box when you add one (`New entries stay`), or in the `Also filter it` list. It's `Always` unless you change it. The new `Rules that end` row (Settings > Feed filter) lists them, and one that ended stays there greyed out with `Turn on again`.
* `Mark as seen` tells one person you watched their story while Ghost mode's `Hide story views` keeps the rest quiet. Open the share menu on their story and tap it, next to Download. TikTok sends its own view report for that story alone, and a notice says they can see it now. Nothing goes out for the stories before or after it, and nothing goes out without the tap (#875).
* New `Fading blur at the top and bottom` switch under `Interface`: the video is blurred behind the clock, the top tabs and the bottom bar, and the blur melts into the clear picture instead of stopping at a line. It goes best with `See-through status bar` and a see-through bottom bar. Needs Android 12 or newer (#881).
* New `Show who liked a video` patch. TikTok tells you once, in your notifications, that someone liked a video you posted or reposted. Turn on `Show who liked a video on it` in Hushfeed settings > Inbox and their names stay on that video, in a "Liked by" line above the creator's name. Tap it for the whole list, and tap a name to open that profile. The names are kept on your phone only, and `Clear the kept likes` forgets them (#879).
* New `Last active on profiles` in Hushfeed settings > Inbox. It puts "Last active 3:01 PM" under the @username of people who share their activity status with you. TikTok only loads that for your inbox, so open it once after a restart, or keep an activity log and the last time stays (#885).
* The website for shared links can have a path after its name, like example.com/tiktok.com. The path used to be dropped, so links to a front end that lives under one went to the wrong page (#882).
* `Keep the story row closed on Following` in Hushfeed settings > Feed screen stops the row of LIVE and story circles from opening by itself each time Following loads. The Stories button stays at the top, and a tap opens the row. Off by default (#732).
* `Delay video covers` in Hushfeed settings > Playback works in the landscape player too, so the cover doesn't flash up between two videos when you swipe or `Auto-advance videos` moves on (#732).
* `Ambient light around videos` in Hushfeed settings > Playback lights up the black bars around a video with its own colors, like YouTube does. The light follows the picture and fades out toward the edge of the screen. It goes well with `Fit the video to the screen`, works on tall videos too, and starts off (#883).

### Bug Fixes

* `Hide sticker suggestions` in Hushfeed settings > Inbox works in a chat again. TikTok moved its sticker banner, so the switch had stopped doing anything. It also hides the stickers and emoji TikTok suggests while you type, and the stickers it offers when you answer one. Your own stickers and the sticker picker stay where they are (#886).
* Shop's strip at the bottom ("Your data and info are protected") is readable again with the see-through or floating bar, and with the bar folded away. Half of its text was hidden behind the bar.
* With `Pages under the bar` off, Shop and Community stop at the floating bar. Their last rows showed behind its top half, with a white or black line across them just above it.
* Going back from a page in Hushfeed settings leaves the main page where you had it. It used to scroll until the category you'd opened sat at the very top.
* `Hide share actions` doesn't point to a list above it anymore. Names you type by hand are under `Hide people and options by name`.
* A profile opened from a link while TikTok is still starting no longer cuts off the bottom of the bio when a Hushfeed line (follow status, join month, country) shows under the @username.
* A LIVE's small window no longer opens a bit too wide, with a dark strip beside the picture, on slower phones (#413).
* A LIVE's small window gets the previous, next, Record and Share buttons on phones where TikTok opens it with a speaker button instead of play and pause. Those phones only had TikTok's own button (#413).
* `Skip content warnings` works on current TikTok again. TikTok had renamed most of its warnings inside the app, so the switch missed them and you still had to tap through. The warning about flashing lights now stays on purpose, since it's there for people with photosensitive epilepsy. If you don't need it, turn on `Skip flashing-lights warnings too` right under the switch.
* With `Override SIM details` on and no VPN, avatars, covers and photo posts could still stay gray on some phones. TikTok's server turns on a second way of fetching pictures for them, the video player's own loader, and with the spoof on it timed out on one reporter's network. Pictures go through TikTok's regular network route now while the spoof keeps your real SIM for its servers, the same route other phones already use. With a VPN, or with `Use the preset for TikTok's servers` on, TikTok still picks. The diagnostic report's `IMAGE LOADS` part counts the pictures it moved (#415).
* The diagnostic report can read why TikTok turned down a two-step, passkey or password step now. When an answer still can't be read, it says what came back: the HTTP code, the content type and how long it was, never what it said (#817).
* `Hide tips on your profile` also stops the pop-up by the bottom bar that asks for a new bio after you clear yours, or for a missing photo or name (#783).
* `Glass sheets and menus` reaches TikTok's newer pop-ups. The menu you get when you hold a story circle in the Inbox, and the warning before you block someone, blurred the screen behind them but kept a solid card (#866).
* `Comment sheet blur` fills the whole sheet again on square and landscape videos. The blur used to stop where the picture ended, leaving the sheet's lower part over the black bar plain. Now the picture's edge carries on down to the bottom (#866).
* With Ghost mode's `Hide story views` on, someone's stories open on the next one you haven't watched, like they do without Ghost mode. TikTok never hears about the stories Ghost mode keeps quiet, so it used to start you on the first story every time (#866).
* With `Links in comments open` on, pressing and holding beside a comment that ends in a link opens the comment's menu again. The empty space after the link used to count as the link itself.
* With `Keep the For You list after a restart` on, refreshing For You after a restart no longer brings back videos you'd already seen. TikTok puts the fresh page on top of the list it already holds, and the restored list was still in there whole, so after about ten new videos the ones above where you'd left off came back. Those are taken out now, and the restored videos you hadn't reached yet still follow the new page (#761).
* `Disable telemetry` also stops TikTok's heap dump upload. TikTok's memory monitor can save a heap dump, a copy of what the app holds in memory, and upload it later, and that upload still ran with the switch on.
* `Hide picture comments` reaches the replies that "View replies" opens now. Those came in on their own page that the comment filters never looked at, so picture and sticker replies still showed under a comment. Your own stay. `Filter comments by keyword`, `Hide voice comments` and `Hide spam comments` cover those replies now too (#858).
* `Hide already seen videos` now counts a clip that's exactly one second long. TikTok loops it just before the one-second mark, so it never got marked as seen, and it came back every time. Clips of a second or less now count once half of them has played. The idea comes from icysymmetra's TikTok patches.
* A strong `Share sheet blur` no longer leaves a faint row of blocks under bright text, like the For You header on a dark video. The blur over the screen copy is wider now, so small bright details fade out smoothly (#784).
* A settings page opened from the chips at the top of another page now greys out the rows that wait on a switch, with the "Turn on ... first." line, the same as when it's opened from the settings home.
* Feature Gate Lab follows `Settings theme` now. With Dark picked and TikTok in light mode it drew light, and the settings you went back to stayed light with an unreadable status bar until you reopened them.
* With `Button size` on Normal, the like and save buttons' own bounce plays untouched again. Every layout used to write the normal size and a bottom pivot back onto those icons, which could cut the bounce short and make the right column jump (#784).
* With `Collapse the bottom bar` on, the right column comes down with the bar as it slides away. It used to reach its spot above the arrow in the slide's first few frames and wait there, which looked like the buttons jumping, and on the way back it stayed put until the bar was nearly up (#784).
* `Animated text` on comments and counts, `Promo words`, `Share sheet height` and the two `Visible actions` rows grey out with a "Turn on ... first." or "Turn off ... first." line while the switch they depend on leaves them doing nothing.
* The ads filter's quick "same list again" check now notices when TikTok marks an item it already sent as a pseudo ad, a third-party ad slot or a Lemon8 card, so that item gets removed on the second read instead of slipping through.
* With TikTok's `Always translate posts` on, `Keep captions available` also covers the check TikTok makes to decide whether a video has captions at all. On 0.91.0 that check still treated a video with no translation into your language as captionless, so its own captions could vanish anyway (#786).
* In TikTok Lite the feed filter works again. Since 0.89.0 a check meant only for TikTok's landscape player broke on every Lite feed read, so the view and like ranges, `Remove feed ads`, `Hide LIVE videos` and the rest of the Lite feed rules quietly let everything through (#862).
* In Chinese, `Block location`, `Block motion sensors` and `Block from a comment's menu` now say what they do. They had been machine-translated as a city block, a chunk and blocking the menu itself.
* TikTok's own `Add to music app` finds Morphe's YouTube Music when Google's app isn't installed. TikTok only ever asked for Google's, so YouTube Music stayed off its list. With both installed nothing changes (#865).
* `Keep a notification log` now keeps what TikTok tells you about, where it used to see only the notifications that reached Android's list. The alerts that slide in while TikTok is open, pushes that never show because notifications are off, and the rows of your Activity list are in it too, each once. When TikTok takes a notification back, its entry says when (#814).
* With `Keep For You on a pull down` on, pulling down at the top of For You does nothing at all now. The feed already stayed where it was, but the spinner still came down and Home still turned into its refresh arrow for a moment (#761).
* The dark or colored background behind a landscape video's description ends where the text ends. It used to run on to the edge when the longest line was short (#732).
* The signal icon in the landscape player shows on 5G and with no signal too. TikTok leaves it out on 5G, and at zero bars it was too faint to see (#732).
* A profile name, count or button text set much bigger than normal isn't cut off at the top and bottom anymore, and a long one shrinks a little to fit its space (#732).
* `Dark LIVE panels` also darkens a panel when TikTok has no dark look ready for it. That could leave dark text on a dark LIVE ranking, or a white one. When a panel stays light, the diagnostic report now says why (#159).
* With `See-through status bar` or `See-through bottom bar` on, a tall video shrinks from its full size as you open the comments and comes back to it as you close them. It dropped to a smaller size first and showed two dark bands for a moment after closing (#777).
* A creator's poll in the comments goes see-through with the rest of the comments. Its answers stayed solid black boxes before (#784).
* With your own `Double tap` action picked, a double tap on the black around a photo runs it too, not only one on the picture (#784).
* TikTok Lite no longer shows a "Playing" notification when you leave it with the video paused or from the Inbox or a profile. `Keep playing in the background` checks that something was playing first (#860).
* `Hide Thoughts in the Inbox` takes the note bubbles off the pictures in the chat list too, once TikTok restarts. It only covered the circles in the stories tray. `Hide chat tips` holds back four more of TikTok's own notes: giving someone a nickname, holding the chat background to live react, the posts you both shared and who can message you (#758).
* The count from `Show likes on stories` keeps the size of the counts beside feed videos. It used to shrink to fit the small space under the heart (#732).
* With `Glass sheets and menus` on, holding a message in a chat keeps that message, sticker or photo sharp and blurs only the chat around it. The chat also blurs properly now: TikTok lays an almost solid cover over it while the menu is open, which hid the blur and looked like a plain fade (#866).
* `Comment sheet blur` fills the whole sheet on square and landscape photo posts too, the same as on videos (#866).
* `Keep captions in Clear display` draws its caption on a band with round corners now, like the captions TikTok draws itself. It was a plain square block (#866).
* `Vehicle motion cues` no longer show their dots when you're not in a car. Picking the phone up, turning over in bed or a sensor that rests a little off zero was enough to bring them in for ten seconds at a time, and on phones without a gyroscope they could stay for minutes. Now a push has to last longer than a hand can move a phone, so pulling away, braking and turning still bring them in. The first time they show, a short message says what they are and where to turn them off (#870, #815).
* A video opened from a link stays on its page for as long as the page is open. If a feed filter matched it, TikTok could lose it once a minute had passed.
* `Dark LIVE panels in dark mode` covers the Friends Ranking sheet in a LIVE now. Its names, scores and labels came out white on white (#871).
* `Share any comment` also works on comments TikTok sends without any share details. The switch was on and their Share still stayed away (#872).
* `Repost from a comment's menu` keeps its row when your comments have a share button too. TikTok leaves Repost out of the menu then, and `Share any comment` turns that button on, so using both switches lost the row (#866).
* The `Download with watermark` button puts the watermark on every video now. For many videos TikTok keeps no watermarked copy and draws the mark on your phone while saving, and Hushfeed took the clean file instead. If the mark can't be drawn, a note says so. Photo posts get the two download buttons too (#873).
* Numbers you save in `Own profile counts` show after a restart now. Saving them turns on `Local profile counts` for you. They used to stay hidden until you found that switch yourself (#878).
* A speed picked in the landscape player is kept for the next video, the way one picked in the normal player is, and the speed menu there marks the speed the video is really playing at. It always marked 1x before, so a video that started faster couldn't be put back to normal speed from that menu (#732).
* The speed menu a long press opens ticks the speed the video is playing at. On a video Hushfeed had started faster or slower it ticked `Normal`, and tapping `Normal` there did nothing.
* The two unfollow rows under Privacy > Clean up your account say that nobody is unfollowed until you pick, for as long as they're reading your lists. The count going up beside a Stop button looked like the unfollowing had already begun (#839).
* Hushfeed no longer pauses itself because of starts you never saw. After a phone restarts, Android can open TikTok by itself a few times and stop it each time for being slow, and three of those turned every switch off, Ghost mode included.
* When Hushfeed has paused itself, `Turn Hushfeed back on` is the first thing in Hushfeed settings. It used to sit under the last row of the page.
* `My name on this phone` shows on an account that never set a display name. TikTok put its "+ Add name" button there and drew no name at all, so only the username changed (#814).
* Captions kept in Clear display stay in the lower part of the screen when the phone is sideways. Their spot and `Caption height in Clear display` were measured for an upright screen, so a small lift there put the line in the middle of a sideways one (#732).
* `Delay video covers` starts its wait when the next video comes into view. It used to start while that video was still loading below the screen, so the wait was over before you swiped and the cover slid in anyway (#732).
* With `Clear display` on in the landscape player, the name, caption and buttons stay hidden as you swipe. They used to show for about a second on every new video (#732).
* `Dark LIVE panels` waits longer for a panel that's slow to open, like the first ranking after TikTok starts, so it doesn't stay white. On a tablet it also finds a ranking or guest sheet that's narrower than the screen (#159).
* Guest tiles in a LIVE keep their white names, scores and mute icons with `Dark LIVE panels in dark mode` on. They turned black over the guest's picture, so you could hardly read them (#362).
* `Dark LIVE panels in dark mode` covers the rest of a LIVE's ranking now. The League page and its questions page open dark, the line of popular LIVEs fades into black at both ends instead of white, the chip you picked stays readable, and the pink LIVE badges keep their color (#871).
* With `Glass sheets and menus` on, the menu that slides in on your profile stays solid. TikTok moves the profile aside for it, so there was nothing to see through to and it only came out dark, with a black corner (#809).
* Saving several videos at once brings the same extras a single save does. With `Save details beside the video`, tags, subtitles, a separate sound file or the caption written on the video turned on, every video picked on a profile grid, every story of a run and every video of a whole profile gets them too, and photo posts get their details file. Before, a run saved only the videos. If a few come out without one of those, the notice at the end says so (#27).
* `Pick posts to save from grids and playlists` shows its circles on the Reposts tab, yours and other people's. The tab had none, so reposts could only be saved one by one (#27).
* The circle for picking posts no longer sits on top of the small badge TikTok puts on photo posts in a grid. It starts just below the badge now (#27).
* While you pick posts, episodes or videos to delete, the "Saved" notice and the progress of a running save sit above the bar at the bottom. They used to lie on top of it, so `Save` and `Cancel` couldn't be tapped until they went away (#27).
* A run of saves with photo posts in it says how many posts it saved. It called photos videos before (#27).

### Performance Improvements

* `Draw videos inside TikTok`, under `Play SDR instead of HDR`, starts off on every phone now. It makes each video cost more to draw, which is part of the heat and lag people saw with Play SDR on. If a Dolby Vision or HDR10+ post still lights your screen up, turn it back on and restart TikTok (#859).
* TikTok Lite loads its comment page ahead of time on For You now, so the first tap on the comment button has less to wait for. Lite only did that for videos you opened from a profile or a search (#860).
* The share sheet tools stopped searching every window for a share sheet on each layout of the feed. They now wait for a sheet to say it's opening, which takes a recurring chunk of work off scrolling and playback (#859).
* The LIVE room's eye, info line and block button stop their once-a-second check while TikTok is in the background, and pick it back up when you return. Picture-in-picture keeps it.
* The ads filter builds its list fingerprint only when the list could be a repeat, instead of walking every item's ad evidence on each delivery (#859).
* That fingerprint also skips the commission and paid partnership labels while `Hide creator commission posts` or `Hide paid partnerships` is off. Paid partnerships is off by default, so most feeds stop reading that label on every list.
* The progress bar's `Full width` no longer keeps old video rows in memory after TikTok recycles them.
* Video buttons added to the bottom bar now share one look at the video on screen, where each button used to search the window twice, four times a second (#859).
* A feed capture's frame report now has a 120 Hz line (frames over 8.3 ms), the screen's refresh rate, and how long each Hushfeed feature's layout work took. Layout listeners are named after their feature, where all of them used to show up under one shared name. The work the video overlay settings redo before every frame (button size and colors, fades, lifted captions) gets its own `.preDraw` entry in that list too, and so does the share sheet's, which runs before every frame while the sheet is open. On Android 12 and up the report also counts frames that missed their own deadline, which on a screen that changes its refresh rate says more than a fixed 8.3 ms line, and every phone gets each stage's average time side by side (#859).

### Build

* **Tooling:** The patched-reference check now also reads instanceof, casts, `new` and class literals, and on TikTok Lite one of those needs its presence check in its own method. It used to pass any class that named the missing class somewhere, which let the #862 feed filter break through three releases. Run on a pre-fix Lite build it names `openedAid`; on current builds of both apps it finds nothing. Android's own XML pull parser now counts as part of the system, so reading TikTok's account file no longer trips it.
* The repo's own release script is gone. Releases run from the maintainer's release command, which cut 0.91.0, and the docs that named the old script now describe the steps instead.
* **Docs:** The README's patch table is down to what each patch does, whether it starts on or off, and where its switch is (Morphe Manager still shows the full description). Help is a third shorter, with the same headings and steps.
* **Docs:** The README's settings pictures show the redesigned settings pages, taken again on the S22.
* **Tooling:** The Bouncy Castle note in `settings.gradle.kts` now names CVE-2026-5598 and CVE-2026-12860 too. The 1.87 force already covered both.
* **Tooling:** Building on a computer that has never built Hushfeed before works again. Dependency verification had no checksums for the Bouncy Castle version list that Robolectric's description imports, so a fresh Gradle cache stopped the extension tests.

## 0.91.0 (2026-12-30)

### Features

* `Comment sort controls` can now leave options out of the comment sort menu. Three new switches on the Comments page hide Newest, With media and From creator, so the menu can come down to just Top and Newest. Top always stays, and if the comments were sorted by an option you hid, they go back to Top the next time you open the menu (#858).
* New `Order Top by likes` switch under `Comment sort controls`. While the comments are sorted by Top, each new batch that loads runs from most to fewest likes. Comments already on screen don't move, the pinned comment and TikTok's own inserts keep their spots, replies stay under their comment, and nothing extra gets loaded (#858).
* You can put TikTok's plain gray default picture back as your profile photo. Change photo in Edit profile gets a `Use default photo` row next to Take photo and Upload photo, and TikTok crops and uploads that picture the same way it does one you pick from your gallery. The `Default photo in Change photo` switch under App turns the row off, and `Save the default photo` saves the picture to Pictures/Hushfeed so you can pick it with Upload photo yourself (#815).
* New `Keep Copy link` switch on the Share sheet page, under `Hide sharing apps`. Copy link sits in the Share via row with the apps, so hiding the apps took it too. With this on it stays, by itself or next to Repost if `Keep Repost` is on too (#815).
* New `Translation service` choice on the Comments page, next to the translate rows. Leave it on TikTok, or pick DeepL, Google Cloud Translation or an OpenAI-compatible server and type your own API key (an OpenAI-compatible one also takes a base URL and a model). Comments you translate, or that Translate comments translates as they come into view, are sent to that service a batch at a time and shown where TikTok's translation goes, with the original still one tap away. Only the text of those comments goes there, the key is saved encrypted on your phone and stays out of backups, presets and the diagnostic report, and plain http works only for this phone or your home network. If the service doesn't answer within about 8 seconds, or there's no key, TikTok's own translation shows and a toast says why once (#852).
* New `Watch LIVEs signed out` switch on the Playback page, part of `Disable login requirement`. While you're signed out, a LIVE you tap plays on tiktok.com's page inside TikTok instead of TikTok's sign-in screen, with the chat beside it. That works for a LIVE from search, from a LIVE ring on someone's picture and from a link. Chat, likes and Follow on that page still ask you to sign in, and Back takes you back to TikTok. Signed in, LIVEs open as usual. Starts off (#823).
* New `Play the next video in the background` switch on the Playback page, under `Keep playing in the background`. When a video ends while TikTok plays in the background, the feed moves on to the next one instead of stopping. With `Replay in the background` on too, the last video in the feed starts over. Starts off (#99).
* New `Smooth progress bar` switch on the Playback page. The progress bar glides along as a video plays instead of moving in small jumps. It's TikTok's own glide, which most accounts never get, and it takes a TikTok restart to come on. Starts off (#777).
* New `Plain names in comments` switch under Comment tools. An @name in a comment is drawn in the same color as the rest of the comment instead of TikTok's blue, and a tap on it still opens the profile. Starts off (#777).
* The settings screen now comes in Polish, shown when TikTok runs in Polish or when you pick it under `Hushfeed language`. It's a first pass, so corrections from Polish speakers are welcome (#802).
* New `Hold for the menu in landscape` switch on the Playback page. Holding the middle of a video in landscape opens the same menu a hold opens in portrait on that page, with Save video, `Open profile` when that's on and Not interested wherever portrait has it (TikTok leaves it out in search and on profiles unless the `Full long-press menu` switches are on). Its row of actions shows in full, TikTok's own Clear display included, and holding either side still plays at 2x. Starts off (#732).
* Feature Gate Lab has a `Keep your LIVE going in a small window` preset. It sets the experiments behind TikTok's own small window for a LIVE you host, the one TikTok's LIVE settings let you turn on, and it needs TikTok allowed to show over other apps. LIVEs with guests, a co-host or Shop aren't part of it (#778).
* `Keep unsent messages` can mark a kept message with a small bin instead of the word (unsent), which takes less room in a short message. Turn on `Mark with a bin instead` under it in Hushfeed settings > Inbox (#833).
* New `Change messages on this phone` switch in Hushfeed settings > Inbox. Hold any message in a chat and `Edit on this phone` changes the text only your phone shows, and on one of your own messages `Show as theirs` puts it on the other person's side. Nothing is sent to TikTok, so the other person still sees what was really sent. `Undo message changes` puts every message back. Starts off (#833).
* `Only videos that fill the screen go under the bars` is now `Videos under the bar` on the Feed screen page, and it has a third pick, `None go under`. With `See-through bottom bar` on, that one leaves every video right where a solid bar has it and only the bar turns see-through, so with `Pages under the bar` your Inbox, Shop and Profile still show through it. If you had the old switch on, it's set to `Only ones that fill the screen` (#793).
* A Live Photo in a story you save keeps its motion. It's saved as one Motion Photo that plays in Google Photos and Samsung Gallery, or pick `Still and clip` or `Still only` under `Live Photo stories save as` in Hushfeed settings > Downloads. Before, only the clip was saved (#835).
* `Short counts from 1K` in Hushfeed settings > Feed screen writes likes, comments and other counts from 1,000 to 9,999 short, like 4.3K instead of 4345, the way TikTok already writes bigger ones. It sits under `Show exact counts`, which wins when both are on (#732).
* The long-press menu on a video can start with `Open profile`, and with `Go to Following` on For You or `Go to For You` on Following, so you can get to the creator or the other feed without leaving Clear display. `Open profile` stays out of the menu on a creator's profile and on your own, since you're already there. A hold on Following opens the menu even while the row of stories and LIVE shows at the top, where before TikTok ended the press with nothing. Turn on `Open profile in the hold menu` and `Switch feeds from the hold menu` in Hushfeed settings > Share sheet (#732).
* In `Long-press menu actions` and `Actions on Share`, press and hold an action to drag it to a new place. The list scrolls on its own while you hold near its top or bottom, and the arrows still work (#732).
* You can pick a picture that only your phone shows as your own profile photo. It's kept in TikTok's private files and never uploaded, so everyone else still sees your real one. It shows on your profile, the full-size view and in your chats. Pick it under `My profile photo on this phone` in Hushfeed settings > App, and `Remove my photo on this phone` brings your real one back (#814).
* `Keep a notification log` keeps the time, title and text of every notification TikTok shows, on your phone only. A like or follow request that's taken back stays listed after TikTok removes its notification. Uploads, LIVEs and other ongoing notifications are left out. Turn it on in Hushfeed settings > Inbox, and `Show the notification log` lists them newest first (#814).
* `Comment font` writes the comments you type in a Unicode style that everyone sees, with six to pick from, like bold, italic, typewriter or outlined letters. Letters change as the keyboard finishes each word, and @mentions, #hashtags and links stay as typed. The last word changes when you send, so it goes out styled even with no space typed after it. Pick a style in Hushfeed settings > Comments (#832).
* The Region check card at the top of Hushfeed settings > Region has a `Force this country` button. One tap turns on every region switch for your SIM country and adds that country to `Only from these countries`, so videos from anywhere else are hidden. `Turn overrides off` takes the country back out of that list. Restart TikTok after either one (#807).
* New `Unfollow everyone except the ones you keep` under Privacy > Clean up your account. It lists everyone you follow, you tick the accounts to keep, and `Unfollow the rest` unfollows all the others one at a time with the same pauses as the follow back cleanup. Nothing is unfollowed until you've kept at least one account and tapped it, and the run stops at TikTok's first refusal (#839).
* New `Reply only from the Reply button` switch on the Comments page. A tap on a comment's text, or one that misses the heart, doesn't open the reply box and keyboard anymore. Reply under the comment still does, a held comment still opens its menu, and a video reply still opens its video. Rows work as before while a screen reader is on. Starts off (#827).
* `Auto-advance slide speed` is a new choice on the Playback page. It sets how quickly the next video slides in when Auto-advance or TikTok's Auto scroll moves on by itself, Fast, Normal or Slow. Your own swipes keep their speed. Auto scroll turned on from the hold menu also stays on after TikTok is closed and reopened, because picking it there now turns on `Auto-advance videos`, and turning it off there turns that off too, so it doesn't start again on its own (#732).
* New `Hide your own videos in For You` switch in Hushfeed settings > Feed filter. TikTok sometimes slips your own posts into For You, and this keeps them out. They still show on your profile and in Following, and a post you open from a link or a notification still plays. Starts off (#784).
* `Feed button size` on the Feed screen page goes below normal now, with `Smaller (0.75x)` and `Small (0.85x)` (#818).
* New `Modify bottom bar` in Hushfeed settings > Feed tabs. It shows your bottom bar with every other button above it. Hold a button and drag it onto the bar where you want it, drag the ones on the bar to reorder them, or drag one back up to take it off. Home can go anywhere on the bar but always stays on it. Besides TikTok's tabs there's Search, Like, Comments, Favorites and Share for the video, Watch history, Activity center, your favorites and Settings and privacy, and you can have as many as you like. Friends, Discover, Community and Shop can be on it together. Like, Comments, Favorites and Share show on Home and Friends, and a second tap on Comments closes them. Tap `Rename` and then a button to give it a name of your own. Profile or Settings has to stay on the bar, so there's always a way back. It takes the place of `Filter bottom tabs`, `Discover in the bottom bar`, `Community in the bottom bar`, `Shop in the bottom bar`, `Search instead of Home`, `Search in the bottom bar`, `Extra button in the bottom bar`, `Block new bottom tabs`, the five tab name rows, the long presses on Home, Inbox and Profile and `Menu on a held bottom tab`, and what you had set is already there when you open it. TikTok Lite keeps `Filter bottom tabs` and `Block new bottom tabs`. After you save, tap `Tap to apply changes` to restart TikTok with the new bar. Thanks to @HazyArc14 (#849, #855).
* `Modify bottom bar` has an `Appearance` tab. The bar you're building sits at the top of it and changes as you pick, and the look you pick is on the bar in the first tab too, so you can go back and forth before you save both at once. Choose TikTok's bar, a see-through one, a floating one or glass, and only the choices that do something for that style show under it, so you don't have to turn one switch on before another works. After you save, tap `Tap to apply changes` to restart TikTok with the new look. Tap, hold or slide along the tabs in the picture to see the glass lens move and swell and feel its tick. `Blur the video behind the bar` and its strength are one slider now. It takes the place of the bar's switches on the Feed screen page, and of `Bottom bar icons`, `Bottom bar height`, `Hide the bottom tab names` and `Hide the unread badges on the bottom tabs` on Feed tabs, and what you had set stays set. `Pill corners` and `Glass opacity` are on Feed screen as well, since the glass sheets use them. `Pill height` has two slimmer steps, `Short` and `Shorter`, and `Pill corners` slides freely from standard to fully round. New `Pill width` makes the pill anything from half the feed's width to all of it. Settings search still finds every setting that moved into `Modify bottom bar` by its own name and opens the editor right at it. `Bar style` and the pill's height, width and corners show what they do in a picture under their `?`. Thanks to @HazyArc14 (#849, #855).
* `Feed button size` has a slider now that steps through every size from 0.75x to 1.25x, and the four named sizes are still on it. Next to it, `Right column position` moves the buttons on the right of a video up to 48 dp to the left, or a little to the right, counts and all (#784).
* Share can open part way up the screen. Pick 40% to 90% in `Share sheet height` in Hushfeed settings > Share sheet, the way `Comment sheet height` works for comments. `Open Share at full height` still wins while it's on (#784).
* `Share sheet opacity` and `Share sheet blur` on the Share sheet page let you see the video behind Share and the long-press menu and blur it, like the comment sheet's two sliders. Blur needs Android 12 and up (#784).
* `Move video buttons` takes the place of the `Move video buttons to the bottom` switch and has three spots to pick from. Leave the buttons on the right where TikTok puts them, or move them to the left side or a row below the caption. On the left, TikTok's whole button column moves across and the caption shifts right to make room. A fourth choice, `Hidden`, takes every button off the main feed, the profile picture and the music disc too, while a video you open from a profile or search keeps them. That's how it differs from `Hide the right column`. If you had the old switch on, your buttons stay below the video. Thanks to @HazyArc14 (#845).
* New `Decode videos at low priority` switch on the Playback page. It opens your phone's video decoder without real-time priority. Try it if videos keep freezing for a moment on a phone with a new Snapdragon chip. It starts off and takes a restart of TikTok. Thanks to @ThePhaseless (#843).
* New `Remove chosen permissions` patch. Type the permissions you don't want TikTok to have in its options, like READ_CONTACTS or ACCESS_FINE_LOCATION, and they're taken out of the patched app, so Android never asks you for them. INTERNET and the ones Hushfeed's own patches add, like the streak alarm's, stay. It isn't picked for you, it adds next to nothing to the memory patching needs, and TikTok can close when it reaches for one you took away.
* New `Send them once I reply` switch under `Hide read receipts` on the Inbox page. A chat stays unread for the other person until you send a message in it, and for five minutes after each message you send there they can see you've read it. Starts off.
* New `Skip sponsor reads` patch, with its switch under `Promo words` in Hushfeed settings > Feed filter. When a video's English or Russian captions read out a sponsor message or ask you to use a promo code or link, the video jumps past that part and shows Undo. You don't have to list any words for it, and it works with `Skip promo lines` off. A quoted pitch, a warning about a scam or someone talking about a code they used plays on, and so does a video without captions. It isn't picked for you and starts off. Thanks to @max-chad (#853).
* Hushfeed settings split into two panes on a wide screen, like an unfolded Galaxy Z Fold or a tablet. The categories stay on the left with the one you're on marked, and its page shows on the right without the chips. Each side scrolls by itself, and search results show on the left and open on the right. A link to a setting opens it on the right with its category in sight on the left. Fold the phone and you're back to one column on the page you opened, at the same row. If you never picked one, folding takes you to the main page instead. Phones, cover screens and `Show all settings as a list` look the same as before (#856). Thanks to @HazyArc14 (#857).

### Bug Fixes

* A see-through comment sheet that's wider than the video, like the panel beside it on a tablet or a Chromebook, shows the video only where the video really is. With `Comment sheet blur` or `Glass sheets and menus` on, a stretched copy of the video filled the rest of the panel. Thanks to @andzhang05 (#854).
* Community shows in the bottom bar on accounts where TikTok decides it another way and left it out. When TikTok can't make one of Friends, Discover, Community and Shop, the others still go on the bar, and `Export diagnostic report` says what came of each. Thanks to @HazyArc14 (#855).
* A single tab picked for the spot next to Home, out of Discover, Community and Shop, takes Friends' place on accounts where TikTok kept Friends there anyway. Thanks to @HazyArc14 (#849, #855).
* With `Glass lens on the current tab`, tapping a button Hushfeed adds to the bottom bar (Search, Watch history, Activity center, Settings and privacy and the new video buttons) leaves the lens on the tab you're on. It used to slide to the button and spring back. Sliding across the tabs stops at the last real tab. Thanks to @HazyArc14 (#855).
* The top of the floating and glass bars isn't cut off when TikTok turns a box's clipping back on between layouts, or clips one to its outline. Thanks to @HazyArc14 (#855).
* A look picked for the bottom bar no longer leaves the old one behind. TikTok paints its bar again as you come back to it, and the glass or floating pill from before could put itself back over a bar you had just set to see-through. Thanks to @HazyArc14 (#855).
* The top of the floating and glass bars isn't cut off when the bottom bar is faded. Android draws a faded bar in a layer no taller than the bar, and the pill stands a little above it. Thanks to @HazyArc14 (#855).
* With `Liquid glass when held`, the glass lens keeps its whole shape as it swells. Its top was cut off at the bar's edge, and so was the magnified video in it. Thanks to @HazyArc14 (#855).
* The progress bar moves with `Bottom bar height`. It stayed where TikTok's own bar ends, so on a taller bar it cut across the top of the floating pill, and on a shorter one it hung too far above. Thanks to @HazyArc14 (#855).
* The floating and glass bars show as soon as you pick them and stay on. TikTok 48.4.2 paints its bar again as you come back to the feed, which could take the pill off until you unfolded the phone or the screen changed some other way. The bar is checked before each frame now, and `Export diagnostic report` says what it looked like. Thanks to @HazyArc14 (#855).
* Tapping a row in Hushfeed settings lit up the whole width of the screen around its card, and so did moving to it with a keyboard. The highlight stays inside the card now, and a greyed-out row shows its outline too when a keyboard lands on it (#857).
* `Hide the TikTok Minis icons in the profile menu` also hides the row of game icons on accounts where TikTok builds the Minis part of the menu as its own section. The TikTok Minis entry stays, and the icons under it used to stay too (#775).
* `Play SDR instead of HDR`, `Grayscale videos` and `Keep the middle unstretched` reach a video you open from search results now. When TikTok slid a playing result into the opened page, it carried the video on a layer of its own over the screen, which none of the three could touch, so HDR brightness and color came back. That slide is off while one of them is on, and the video opens the usual way.
* Previewing a video from your gallery works on the camera screen now, as well as on the LIVE setup screen. Hushfeed couldn't tell whether the camera's record controls were showing, so it never started the preview there.
* A sound whose title has `: * ? " < > |` in it saves now. `Original sound` and `Save sound` name the file after the sound, kept those characters, and the save failed with "That file name can't be saved" for a title like "What Was I Made For?". They become `_` in the file name, and the same goes for a creator folder or profile save named after a display name.
* After `Reset to defaults` and then `Undo` on a settings page, the green `Tap to apply changes` button goes away, since there's nothing left to apply. It used to stay up, and flipping a switch afterwards hid it when it should have shown.
* `Original sound` and `Save sound` name the file after the sound's title again. They looked for a title TikTok doesn't keep anymore, so every sound was saved under the post's name instead.
* `Hide Promote offers on your videos` hides the Promote bubble that pops up over a video you posted, too. It kept showing even after the post was up (#695).
* The three-dot menu in landscape keeps its Clear display row after you leave Clear display. It reads `Clear display` then and turns it back on, where before the row went away and only the settings page could bring it back. The row's change now shows at once. Clear display hides the controls, and Exit clear display brings them back and keeps them up until you tap the video, where before TikTok hid them again after three seconds behind the open menu. The row also gets its own line above the action buttons, where it covered Report, Download and Captions, and the menu scrolls far enough to show all of `Copy video ID`. On a wide video opened from For You with the Full screen button, Clear display only changed the row's label and the controls stayed up. It hides them now (#732).
* `Black landscape menu` turns the whole three-dot menu black in landscape. Only the row of action buttons went black, and the rest of the panel kept TikTok's see-through gray with the video showing through it. Its text stays white and the portrait share sheet looks the same as before. The grab handle at the top of the landscape hold menu shows in light gray now, where it disappeared into the black (#732).
* A LIVE you open from search results isn't blank anymore with `Watch LIVEs unseen` on. It had no host and no close button, and often no eye either, so there was no way to join it. It gets all three now, with the host's picture and name and how many are watching at the top left, and the first LIVE you watch unseen after TikTok starts says to tap the eye to join, chat and share (#834).
* Turning `Auto translate comments` off keeps comments the way they were written. TikTok's own translate setting stayed on underneath, so comments kept coming in translated, and after a new login TikTok turned it back on from your account. It now stays off until you tap the translate button in the comments or TikTok's own toggle (#815).
* `Don't auto translate these languages` catches a country code now. "ph" for the Philippines was taken as a language and matched nothing, so Tagalog kept being translated. Type tl or fil for Tagalog, and either covers both spellings TikTok uses. Android 17 had refused tl as not a language code (#815).
* `Translate into` takes tl for Tagalog on Android 17 now. It was refused there as not a language code (#815).
* With `Translate button in comments` on and `Auto translate comments` off, the translate icon at the top of the comments translates them again, the ones that come in as you scroll too. A tap turned translation on, but every comment stayed in its own language, even after you opened the comments again. Turning it off and on again also left a few comments untranslated as you scrolled back to them, and those get translated now too (#815).
* Holding the gesture handle at the bottom of the screen, for Circle to Search, no longer opens the video's menu or plays it at the hold speed first. It happened where the video reaches under the handle, with See-through bottom bar, a hidden bar or Clear display (#819).
* With `Glass sheets and menus` on, a menu, help sheet or dialog over the blurred screen dims it only a little now. The blur plus Android's full dim turned the whole screen dark on some phones (#809).
* With `Floating bottom bar` on, the pill's rounded top isn't cut flat anymore on phones where TikTok nests the bar deeper, like some OnePlus and Xiaomi ones (#826, #646).
* In Clear display, the black band behind a kept caption is only as wide as its words now, on one row or two. It ran the width of the screen (#428).
* `Keep the For You list after a restart` writes your place before it saves the videos around it again. TikTok swiped out of Recents right after a swipe could open a few videos back. When TikTok kept running in the background after that swipe, For You also stopped loading at the last kept video. A restored list also dead-ended after TikTok was force stopped, because TikTok only asks for more once a page came from its server, and the kept list didn't count as one. It counts now until you refresh For You. TikTok's own check for more also goes by a scroll position that a restored list never sets, so it could load one page and then stop. A restored list now asks for the next page whenever you're within three videos of its end, the same point a fresh For You asks at, after a quick return and after a full restart. A LIVE you left on opens at the video after it, since LIVEs aren't kept (#761).
* With `Show the handle instead of the name` on, the next video's creator line shows the handle before it scrolls in. The display name flashed first (#777).
* TikTok Rewards and the LIVE wallet send your real region and SIM now, even with `Override SIM details` and the region switches under it on. A reward withdrawal sent with another country's region got "something went wrong, try again later" (#837).
* On profile grid tiles with the date shown `After the view count`, the play icon sits level with the numbers. It used to sit low next to them. The date keeps a small gap from the tile's edge too, and one that can't fit even at its smallest goes on its own line under the count instead of breaking in the middle (#829).
* With `Hide the creator's name` on, `Show the country and date under the caption` shows its line again, and a tap on the dot of `Fold the country into a dot` opens the country. Hiding the name made Hushfeed lose track of which row was the creator's, so the line never came (#732).
* `Keep a streak going` waits for a working connection now. When the alarm came while the phone was offline, TikTok put the message in the chat and sent it whenever the phone got back online, sometimes hours later. It now waits, sends the moment the phone is back online that day and doesn't use up any of the day's tries. `Send it now` while offline says so and sends once you're back online (#626).
* `Keep a streak going` counts a message as sent when TikTok's older message sender took it. Some accounts still get that sender, and it never says how a send went, so every message read as unconfirmed even though it arrived. Hushfeed didn't try those chats again, and `Send it now` sent nothing to them for the rest of the day (#626).
* With `Comments beside the video` on, a slideshow's photos swipe while its comments are open beside them. The comments panel took the swipe, so it closed the comments or did nothing. Thanks to @HazyArc14 (#842).
* Video buttons in the row below the video go away with Clear display, and `Fade the controls out` fades them with the rest. The counts under them aren't cut off anymore, larger fonts included, and Share's icon sits level with the others. Thanks to @HazyArc14 (#845).
* With `Crop and stretch to fill the screen`, `Stretch the video to the screen` or `Keep the middle unstretched` on under a see-through bar, a nearly square video keeps one size. It's grown only into the space TikTok leaves between its blanks, and Hushfeed took those blanks away and gave them back on every pass, so the video jumped between two sizes and every other video seemed to glitch (#821).
* A count of one reads right now. An export of one comment and one reply says "Exported 1 comment and 1 reply", one streak chat says "Sent to 1/1 chat", and an import of one Feature Gate Lab value says "Imported 1 value". Russian and Arabic take the right word for every count in these messages too, the hourly like, follow and comment warnings included.
* `Open the comments at full height` no longer fails on a strict patch run (morphe-desktop's `--validate`). TikTok's comment panel has more than one method of the shape it looks for, and a strict run refuses to pick one. Thanks to @toidicakhia (#811).
* `Block suggested video notifications` no longer leaves TikTok's push messages unanswered. A dropped suggestion now posts a blank, silent notice that's gone again in a second and a half, with no sound, icon or badge. Android lowers the priority of an app whose urgent pushes never show anything, and that could hold back LIVE alerts while the phone is locked (#699).
* With `Hide the floating Inbox count` on, the count on the Inbox tab shows up again right after TikTok opens. Hiding the bubble also skipped the setup that keeps that count current, so it came late, or only after you opened the Inbox, and could stay missing after Clear display went off (#717).
* With `Keep captions available` on, turning on TikTok's `Always translate posts` no longer makes captions vanish. A video TikTok can't translate read as translated anyway, so TikTok hid its captions as a foreign language, and on an account that gets no translations every caption disappeared. Those videos now keep their own captions. The same went for a video TikTok offers to translate live. It hid the captions while it waited, and with a language like Basa Jawa the translation never came. Now the video's own captions show until a translated line does (#786).
* The password box for `Send TikTok through a proxy` is a real password field now. It shows dots as you type, and TalkBack and other screen readers say it's a password instead of reading out what you typed.
* Saving a video TikTok has already played whole shows one message now, the saved banner. It's copied from the phone at once, and a "Saving video to" message used to pop up right before the banner, so one save showed two. A save that has to download the video still says where it's going first (#732).
* In TikTok Lite, `Keep offline videos out of the feed` stays off even when settings imported from TikTok had it on. Lite has none of the offline markers it reads, and with it on, Lite's Feed filter stopped on the first video it checked.

### Changes

* `Allow hardware decoding at startup` checks that your phone has a hardware HEVC decoder first. On a phone without one, the first videos after TikTok starts keep TikTok's own software decoding.
* Hushfeed now patches TikTok 48.4.2, and only that build. 48.3.3 isn't supported anymore. Get the 48.4.2 bundle or APK from APKMirror and patch it with your usual signing key so your login and settings come along.
* Bundles from here on need Morphe Manager 2.13.0 or newer, or morphe-desktop 2.9.0 on a computer. Hushfeed is now built against Morphe patcher 2.9.2, the one those two ship, and older Managers won't load it.
* `Freeze TikTok's experiments` also holds the combined settings request TikTok sends at start, which carries its general, compliance and LIVE settings. Before, only the experiment settings were kept, so those could still change under the freeze.
* `Freeze TikTok's experiments` holds TikTok's other settings request too, the one it repeats every six hours or so. With the freeze on, TikTok keeps using the copy it saved last time, the same thing it does when that request fails.
* `Archive new posts` doesn't check on its own anymore. It used to ask TikTok for your watched creators' posts every half hour while the app was open. Now a watched creator's share sheet has `Save new posts`, which saves what they've posted since you started watching only when you tap it. The new `Watched creators` row on the Downloads page lists everyone you watch, and a tap opens their profile.
* When Hushfeed pauses itself after TikTok closed three times right after starting, or because the `hushfeed-safe-mode` file is there, a toast on TikTok's first screen says so and that Hushfeed settings turns it back on. Before, only Hushfeed settings and the diagnostic report said it was paused, so Ghost mode, hidden read receipts and the proxy were off with no warning. Pausing it yourself with the Pause switch shows nothing new.
* With `Send TikTok through a proxy` on but no host or port filled in, TikTok connects directly, and now you're told. The switch's row says the proxy isn't in use and which field is the problem, a toast says it once when TikTok opens, and the diagnostic report's proxy line gives the reason. Empty fields still save.
* The diagnostic report has a new `Floating bottom bar` section. It lists the levels the pill rose through and names anything drawn over its rounded top (#826).
* The diagnostic report has a new `Hold menu` section. It lists the last few menus a hold opened and every dialog that was up a moment later, to track down the double menu some phones still get (#782).
* `Hide the Favorites button on the feed`, `Hold TikTok's Favorites button to download` and the Favorites box in `Hide buttons in the right column` call TikTok's bookmark button the Favorites button now, the way TikTok and the rest of Hushfeed do (#812).
* Searching Hushfeed settings for "battery" finds `Block motion sensors` and `Stop TikTok's speed tests`, the two switches the Resource and battery governor patch adds (#828).
* Searching for "launcher" or "home screen shortcut" finds `Saved collections on the app icon`. In Morphe Manager the Hide the launcher shortcuts patch now says it's also the one that swaps Start recording for Saved collections, so it's easy to tell you need it ticked for that (#717).
* A feed capture now counts how long the main screen's frames take while it runs. It notes how many there were and the share that took longer than 16.7, 33 and 100 ms. It also lists which of Hushfeed's layout and pre-draw listeners sit on that screen, so a stutter can be told apart from a slow phone. It's in the capture file and in a new `Frames` section of the diagnostic report. Nothing listens outside a capture, and Android 6 doesn't give the data.
* The password for `Send TikTok through a proxy` is saved locked with your phone's keystore now, like the WebDAV sign-in, so TikTok's settings file never holds it as text. One you saved before gets locked the first time TikTok uses it. After a restore onto another phone it reads as empty, so type it again there.
* `Choose streak friends` marks every chat that has a streak going with 🔥 and its days, and puts those chats first. It reads the streaks TikTok already keeps on your phone, so nothing extra is sent (#804).
* Hushfeed settings has a calmer look. Rows sit on dark grey cards with no outline and a thin line between them, titles and summaries are a size bigger, and each row is a little shorter. The names over each group are plain grey words instead of small capitals. On the main page a row leads with a small grey icon instead of a colored tile, and the grid view keeps its tiles. The status card, the Region check card, the search box and every Hushfeed dialog, the ? help sheet included, lost their outlines too. Diagnostics, Undo and a dialog's other buttons are plain words now instead of outlined boxes. The button that does the thing, like Save or the help sheet's Close, is filled in color with rounded corners.
* The bar at the top of Hushfeed settings shows Hushfeed's logo and name on the main page and the page's name on a category page, with a search button at its end. The search box waits behind that button on every page. Back closes a search first and the page after that. The header under the bar with the version line is gone, and About Hushfeed still has the version.
* A category page's tabs are plain words now, with a short line under the open one, instead of outlined chips with icons. The page's own name and icon under the tabs are gone too, since the bar names the page.
* The account notice at the top of Hushfeed settings is one sentence now, with `Show them` and `Got it`. `Turn them all off` moved into the list `Show them` opens, and `Undo` still puts them back. About Hushfeed still shows the whole notice with both buttons.
* Rows on a category page don't start with an icon anymore. A choice with a short value shows it at the end of its title's line. A switch TikTok can see starts its `TikTok can see this.` line with the red !, and the ? that opens a row's description is a plain grey question mark.
* When several rows in one card wait on the same switch, only the first one says `Turn on Ghost mode first.` (or whichever switch it is), and a greyed-out row dims its words but not its card.

### Build

* The Morphe patcher pin moves to 2.9.2, with its checksums in the dependency verification file. It brings the same smali, ARSCLib and Kotlin as 2.9.1. Every other pin was already the newest stable release.
* Building no longer needs a GitHub token. The patcher comes from Maven Central as `io.github.morpheapp:morphe-patcher` (the same jar GitHub Packages serves under `app.morphe`), the settings plugin was already on the Plugin Portal, and the release command stops setting `GITHUB_TOKEN`.
* `scripts/walk-app.ps1` opens Hushfeed's settings search from the bar's search button and knows a page by its name in the bar.
* `scripts/patch-for-device.ps1` leaves out a patch that needs something typed in (Remove chosen permissions' list) unless `-Option` gives it, instead of failing the whole build, and `scripts/verify-all-patches.ps1` runs such a patch with a sample value so every patch still gets applied.
* `scripts/PatchedReferenceCheck.java` resolves every method and field reference the patched code added against the patched APK's own classes. `scripts/patch-for-device.ps1` stops before signing on a miss and `scripts/verify-all-patches.ps1` fails on one, so a hook left on another build's member name (the 48.3.3 chat icon getter that crashed DM chats) can't reach a phone. It takes about 40 seconds on TikTok.
* **Docs:** Coming from Kveld in the README gives Kveld's current TikTok target (48.3.3 on v2.14.1) and its ten patches that share a name with Hushfeed's, Ghost Mode now among them, and says where Kveld's Watch LIVEs Unseen lives in Hushfeed.

## 0.90.0 (2026-12-23)

### Features

* `Keep your LIVE's quality up` is a new switch in Hushfeed settings > App. TikTok lowers the picture size, frame rate and bitrate of a LIVE you broadcast when your upload slows down or your phone gets busy. This holds them where they started. With guests on, TikTok picks new sizes for the layout, and it holds those. It needs a fast, steady upload, and your phone may run warmer. Starts off (#778).
* The menu on a held Home tab can have a `Create` row that opens TikTok's camera, for when you've taken Create off the bottom bar. Pick it in `In the Home menu` (#784).
* The menu on a held Home tab can have a `Refresh For You` row too. It loads a new feed from the top, even with `Keep For You on a Home tap` and `Keep For You on a pull down` on. Pick it in `In the Home menu` (#790).
* `How long the For You list is kept` is a new choice under `Keep the For You list after a restart`. Pick 6, 12 or 24 hours, 2 days or 3 days. It was always 2 days (#790).
* New `Hide search words in captions` switch on the Feed screen page. TikTok puts a dotted line under some words in a caption and opens a search when you tap one. With this on they're plain text, and a tap on them does what it does on the rest of the caption. It works on videos and photo posts (#777).
* New `Hide hashtags in captions` switch on the Feed screen page, for videos and photo posts. The rest of the caption stays without a gap where they were, and one with nothing but hashtags takes no room (#777).
* New `Hide the line above the bottom bar` switch on the Feed screen page. It takes away the thin light line along the bar's top edge, the one that shows most under a photo post (#777).
* New `Hide the First comment label` switch on the Comments page. The first comment on a video looks like any other then (#777).
* New `Hide See translation under captions` switch on the Feed screen page, for videos and photo posts. The Translating and See original texts that take its place go too. A caption TikTok translates by itself still shows translated (#777).
* New `Center tall videos` switch on the Playback page. TikTok pushes most tall videos up to the top of their space, or down to the bottom on some phones, with one black strip on the other side. This puts them in the middle (#796).
* New `Comment sheet blur` slider on the Comments page, right under `Comment sheet opacity`. It blurs the video behind the comments, more as you raise it, with `Glass sheets and menus` on or off. It shows best with the opacity lowered, and it needs Android 12 or newer (#792).
* `Keep comments moderators delete in LIVE` is a new switch under `Hide LIVE chat`. When a moderator deletes a comment, it stays in the chat, dimmed, with `Deleted` in front. Comments deleted before you joined can't come back. Starts off (#798).
* `Slower swipes in the feed` is a new slider on the Playback page. It makes the next video take 1.25 to 3 times as long to slide in after a swipe, with a softer stop. The feed still follows your finger, and you can swipe again while a video is sliding. Starts off (#799).
* The menu on a held Home tab can have a `Search this image` row. It opens TikTok's own image search with the video frame or photo you're looking at. Pick it in `In the Home menu`, where you can also take out rows like `Your other feed tabs` and `Hushfeed settings` (#784).
* New `Hide the + on my profile photo` switch takes the small blue plus button off your picture on your own profile (#783).
* New `Hide the AI label` in Feed screen takes away the line on a video that says it contains AI-generated media, and TikTok's two AI banners. The video stays. Starts off (#777).

### Changes

* The diagnostic report has a new `Caption translation` line. For the captioned videos in For You it counts how many came with a translation in your language, how many TikTok can translate live, and why the rest got neither (#786).
* `See-through search bar` clears the band behind the other links TikTok puts in that spot too, like "Related drama" and the election notice. They still open with a tap (#770).
* `Stop analytics and tracking` also stops TikTok's monitoring from asking its server for commands every few minutes. Those could turn on more logging or ask for logs kept on your phone.
* With `AMOLED dark mode` and `Dark LIVE panels in dark mode` both on, the LIVE daily ranking is fully black, its rows and the strip along the top too, and so is the fan club's page. They were dark gray among black panels (#159).
* The diagnostic report lists which bars, labels and buttons TikTok wanted on the videos you watched, so a report about one of them says what it is.

### Bug Fixes

* Opening the comments with `See-through bottom bar` on moves the video up over them again, a wide video too. It could end up small and half hidden behind the comments, mostly on videos shorter than the screen. And with a shorter `Comment sheet height`, a wide video keeps both its sides on screen above the comments (#791).
* With `Fit the video to the screen` on, a video goes back to the exact spot it had when you close the comments. It could settle a little lower, mostly the first video after a LIVE (#791).
* `See-through bottom bar` no longer keeps TikTok busy the whole time some videos are on screen. The page was laid out again on every frame there, which cost battery and could make your phone warm.
* `Move video buttons to the bottom` keeps the buttons between the Search row and the bottom bar on every video. From the second video on they dropped onto the bar's icons with a see-through or floating bar (#781).
* With `Move video buttons to the bottom` on, the page no longer lays itself out over and over, which made the "reposted" note above the creator's name flicker and stretch (#781).
* `Move video buttons to the bottom` spreads the buttons evenly across the screen. With some of them hidden, Like and Save sat close together and Share was off to the right (#781).
* With `Override SIM details` on and a VPN running, or a SIM from a country where TikTok is restricted, TikTok's security check gets the country you picked again, and so does the network country the rest of its requests carry. In 0.89.0 they named your real network while the rest of TikTok got your pick, which is the likely reason videos shared in a chat showed as unavailable (#523).
* `Collapse the bottom bar` works on every tab. The arrow was only on Home, and Shop, Inbox and Profile had an empty spot where it should be. The page under the bar now moves down into its place there too, and the bar stays the way you left it from one tab to the next (#779).
* With `Collapse the bottom bar` and the bar put away, a LIVE in For You reaches the bottom of the screen. A black strip was left under its picture.
* `Keep the For You list after a restart` comes back to the video you left after you swipe TikTok out of Recents. TikTok was putting the videos you hadn't seen yet in front of the kept list (#761).
* `Keep the For You list after a restart` keeps up when you swipe TikTok out of Recents right after a video. The list was only written as TikTok left the screen, and the phone often stopped it before that was done, so an older list came back or none did. It's written while you watch now. Videos on the kept list don't come up a second time further down either, and the ones you hadn't got to can still come after a refresh (#789).
* `Story circle size` no longer cuts off the names under the circles at Large, and LIVE circles, their picture included, and the "+ Widget" one change size with the rest (#768).
* `Show Find song on paused videos` doesn't open the song card over the next video anymore. If you've swiped on by the time the song is found, or gone to a LIVE, a short note names it instead (#765).
* The labels under the buttons on a paused video have a dark band behind them, so you can read them over a white picture (#765).
* `Share actions in view` shows as many whole buttons as you picked. The last one was cut in half, because the space TikTok leaves between them wasn't counted (#732).
* On Samsung phones with large text, a short message doesn't put its last word in a second one anymore.
* Holding a video for the hold speed near the buttons on its right side doesn't open the menu on top of the sped-up video anymore. The two now agree on which one the hold is for (#780).
* `Hide my profile photo on this phone` leaves the "+" on your profile picture alone. The placeholder was drawn over it. The same goes for a picture you put on someone else's profile (#783).
* `Hide Create new collection` also removes "Create new collection" from Collections under Favorites on your profile. It only worked in the list you get when you save a video (#783).
* `Hide creator name` no longer cuts off the post date on photo posts. It was moved up out of its row, next to the "Photo" label (#785).
* Holding Like doesn't speed the video up anymore when the buttons are drawn higher than usual, or when the avatar and Comments above it are hidden (#675, #709).
* One hold opens one menu. After the home page had been rebuilt, TikTok could open two on top of each other, so you had to close it twice (#782, #330).
* `Glass bar motion` lets the bar spring back after you hold it and slide to another tab. It stayed stretched and lit until you touched it again (#787).
* `Next LIVE` in a LIVE's small window shows the next LIVE. The window could stay on the last one's frozen picture until you made it full screen, or go black after two quick taps on `Next LIVE` and `Previous LIVE` (#413).
* `Hide location labels` also takes the place, and the offers there, off the pictures in search results (#773).
* `Pages under the bar` works on Favorites on your profile too. Its grid stopped above the bar with a plain band behind the tabs, while Posts, Reposts and Likes ran on under it (#788).
* With `Dark LIVE panels in dark mode` on, the daily ranking's rows are dark as soon as they scroll into view. New rows came in white and went dark a moment later (#159).
* With a see-through comment sheet, "more" and "Hide" in the creator's caption at the top of the comments don't sit in a solid box anymore. The caption's words fade out before them, so nothing runs underneath (#792).
* With `Fit the video to the screen` and `See-through status bar` on, some videos you open no longer shake up and down. They jumped between two spots on every frame (#794).
* Putting the bar away with `Collapse the bottom bar` doesn't make a tall video bigger anymore. It grew in one jump and lost its edges. Now it slides down with the bar and stays the same size (#795).
* `Only videos that fill the screen go under the bars` leaves a tall video right where TikTok has it above a solid bar. Most of them sat a bit lower than that (#793).
* `Comment sheet blur` blurs photo posts too, and with a see-through comment sheet a photo post's caption, buttons and tabs don't show through your comments anymore. The photo stayed sharp, and TikTok only clears those away on videos (#792).
* Deleting one of the recent searches in the Hushfeed settings takes that one off the list right away. The list could flip its order and still show the deleted one until you opened the search again.
* `Edit unread count` in a held chat's menu opens its box instead of closing TikTok (#705).
* `Newest stories first in Following` is now `Newest stories first`, and it sorts the story circles at the top of the Inbox too (#738).
* `Blur the video` takes about half the extra drawing it did on every frame while you scroll, so a 120 Hz feed has more room to keep up. With `Stop the blink under the bar` on as well, it no longer copies the video off the screen 20 times a second (#797).
* The Thoughts bubbles in the Inbox follow `Story circle size` along with their text, so they don't lie over each other at Small (#796).
* `Hide the search bar below videos` catches the bar on every video now. Some videos kept it, because TikTok adds it there in a second way (#777).
* `Hide surveys` now also hides the Follow button TikTok puts by itself under some videos, and its help names the buttons it covers (#777).
* `Newest stories first` puts everybody in order, however many people you follow. TikTok loads a story tray one page at a time, and each page used to start over from its own newest, so a story from 2 hours ago could sit in front of one from 5 minutes ago. The rest of the pages load right behind the first one now (#738).
* `Show when messages were seen` works inside a one-on-one chat too. The Seen under the last message they read gets the same time as in the Inbox (#754).
* `Say when someone blocks you` covers a lot more people. If TikTok has shown you someone before, in a comment, a follower list, your activity, a feed or a profile you opened, and a later answer from TikTok says they've blocked you, you get the same note and they're added to `Show who blocked you`. It still asks TikTok for nothing extra, so some blocks never show (#550).
* With `Show exact counts` or `Show exact LIVE battle scores` on, the Viewer rankings sheet in a LIVE shows the whole scores TikTok sends. It said 10+ or 100+ even for viewers whose full number was in the header (#552).
* `Show exact LIVE battle scores` works in a battle's contributors sheet too. The top row and the points at the top could still say 1M+ (#552).

## 0.89.0 (2026-12-22)

### Features

* New `Turn off the pull-down speed lock` switch on the Playback page. TikTok locks the speed when your finger slides down while you hold a video for 2x. With this on it can't lock anymore. Holding still speeds the video up, and letting go always ends it (#755).
* New `Outlined video buttons` switch on the Feed screen page, under `Right column colors`. Like, Comments, Save and Share are drawn as outlines. A video you've liked or saved fills its button in with the usual color, or with your own like color. It works together with the black buttons (#760).
* Two new switches on the Playback page for landscape and square videos in the feed. `Shift wide videos` puts each one a little higher or lower than the last, so the edges of the black bars don't sit on the same pixels of an OLED screen. `Blurred backdrop for wide videos` fills the black space with a blurred, darkened still of the video. The caption and the buttons stay where they are (#756).
* The signal icon in the full screen player shows the signal your phone has. TikTok draws one fixed picture there, full whatever you get. Wi-Fi works on every phone, mobile data needs Android 9 or newer (#732).
* New `Show when messages were seen` switch under Hushfeed settings > Inbox. TikTok's Seen line in the chat list counts from when you sent the message, since its servers never say when it was read. With this on, your phone notes when it finds out and shows that time. If TikTok was closed or your phone was offline when they read it, the line says `Seen by` a time, and a message read before you turned this on just says Seen. Nothing is sent, and the times stay on your phone (#754).
* New `Find one person's comments` switch on the Comments page. Press and hold a comment and `Only comments by @name` leaves just that person's comments and replies on the list, with a bar above them to bring the rest back. Typing `@name` in the comment search does the same. It covers the comments that have loaded, and more load only when you scroll or tap `Load more` (#763).
* New `Highlighted commenters` list on the Comments page. Comments and replies by the usernames on it get a colored edge on every video. You can add or remove someone from the menu on their comment too (#763).
* New `Say when someone blocks you` switch under Hushfeed settings > Inbox, in the new `Blocks` group. When someone you follow or chat with blocks or unblocks you, a short note says so. It reads what TikTok already loads for your chats and the profiles you open, so nothing extra is fetched and the note can come later than the block. `Show who blocked you` lists everyone it noticed, and `Account facts` shows it too (#550).
* New `Menu on a held bottom tab` switch in Feed tabs. Press and hold Home, Inbox or Profile and a small menu opens above the tab. Home can list Hushfeed settings, Search, Friends, Following and your other feed tabs, and `Hidden feed tabs in the Home menu` adds the ones you turned off. Inbox turns read receipts on or off. Profile has Hushfeed settings, Watch history, Activity center and Switch account. You pick the rows for each tab. It starts off (#762).
* New `Keep the For You list after a restart` switch on the Playback page. When your phone stops TikTok in the background or restarts, For You opens at the video you left, with the videos around it still there and new ones below. The list is kept for two days, and it's dropped when you switch accounts or TikTok updates. It starts off and needs `Resume videos after scrolling` patched (#761).
* `Remove feed ads` is now separate switches in Hushfeed settings > Feed filter, so you can hide one kind of promotion and keep another. `Remove feed ads` hides ads alone, the new `Hide creator commission posts` starts on, and `Hide paid partnerships` and `Hide promotional music` each work on their own. The new `Also hide them on profiles` takes all three off profile pages too. If you're updating, Hushfeed keeps hiding what it hid before. Thanks to @CxdeBits (#718).
* New `Hide the Share with bar` switch on the Feed screen page, under `Hide the quick comment bar`. It takes out the bar with your friends' pictures that TikTok puts under some videos to send them in one tap. The share button on the right still works (#713).
* New `Keep stats of your videos` switch under Profile, below `Follow history`. When your own profile loads, the views, likes, comments, shares and saves TikTok already sent for your videos get noted with the time. `Your video stats` shows how fast each video grew, its views over the last day and which times of day your videos picked up fastest in their first three days. It saves as a CSV too, nothing is fetched or sent anywhere, and `Clear` has an Undo (#690).
* New `Keep a follow history` switch under Profile, below `Export followers and following`. Each time Hushfeed reads your whole followers or following list, it notes who showed up and who left, with the date. `Follow history` right under it shows new followers, the people who unfollowed you and new followers you follow too, has an `Update now` that reads both lists at scrolling pace, and saves everything as a CSV. Nothing leaves the phone, and `Clear` takes it off with an Undo (#689).
* New `Repost from a comment's menu` switch on the Comments page, under `Share any comment`. Holding a comment offers TikTok's Repost only on accounts TikTok has picked for it, and some accounts lost it moving to TikTok 48.2. With this on, the Repost row is back in that menu after TikTok restarts. TikTok's server can still turn a repost down (#694).
* New `Keep offline videos coming in For You` switch on the Downloads page, under `Best quality for Offline videos`. When For You can't load new videos it plays ones you saved for offline viewing, but only ones you haven't watched, and it holds some of those back. Now that they play there, a few got watched and For You ran dry. With this on it gets every one, and once you've watched them all it starts over (#627).
* New `Hide Promote offers on your videos` switch on the Feed screen page, under `Hide the search bar below videos`. It takes TikTok's Promote banner and Promote button off the videos you posted, keeps the "Tap go to start promoting it" prompt from coming up right after you post, and drops `Increase views` from your own video's share sheet. (#695)
* New `Minimum account age` limit on the Feed filter page, under `Maximum post age`. Pick a number of days and posts from accounts made more recently than that are hidden from your feeds, which catches the brand new accounts content farms post from. TikTok builds the time an account was made into its ID, so the age comes from the post itself and nothing extra is loaded. Old accounts from the musical.ly days carry no date and stay, and so does anyone in `Creator exceptions` (#687).
* Presets are on Backup and restore. `Apply a preset` offers Viewer (a clean feed with the best picture), Privacy (Ghost mode, read receipts and the tracking blocks), Creator (counts, limits and the wait between likes) and Research (countries, dates, exact numbers and detailed saves), plus any you saved. Each shows the settings it would change, page by page, before you tap Apply, and Undo puts them back. `Save current settings as a preset` keeps everything you changed from its default under a name, and `Export a preset` and `Import a preset` move one between phones as a small file. Only the preset's own settings change, and a preset never carries the SIM or region spoof, the network proxy, scheduled posts or LIVE auto tap (#685).
* `Count my likes and follows` does more on the Feed screen page. `Hourly like limit` and `Hourly follow limit` warn you once that many went out in the last hour, since quick bursts are what TikTok reacts to. `Count my comments` counts the comments and replies you send, with its own `Daily comment limit` and `Hourly comment limit`. `Counts start over` picks whether a count covers the last 24 hours or starts at 0 at midnight. Each day's totals stay on your phone for a year, and `Export count history` saves them as a CSV or JSON file in Download/Hushfeed. All of it starts off, and a like, follow or comment still goes through when you're past a number (#686).
* New `Only videos that fill the screen go under the bars` switch on the Feed screen page, under `Pages under the bar`. With `See-through bottom bar` on, a video shorter than the screen isn't zoomed to run under the tabs anymore. It sits between the status bar and the tabs, the way TikTok shows it on an iPhone, and a video tall enough to fill the screen still runs on under them. The caption and buttons stay put either way. It starts off (#582).
* Two new switches under Hushfeed settings > Inbox, in the `In a chat` group. `Hide chat tips` keeps TikTok's own notes out of a chat, like "New emoji game", "Keep interacting with each other to unlock a Streak", "Turn on direct message notifications", the "Create an avatar to unlock new stickers" card and the hints about stickers under a message. `Hide the shortcuts above the message box` takes away the row with Share post and Saved replies. Messages people send stay as they are (#681).
* New `Fold the country into a dot` switch under `Show the country and date under the caption` on the Feed screen page. The line shows a dot where the country goes so the date has room, and a tap on it shows the country or folds it back. The next videos stay the way you left it. It starts off (#652).
* A removal on the Privacy page shows a box while it runs. It counts what's gone, out of how many when that's known (picked comments and unfollows), with the time left, and keeps a log of each comment, video or account it removed or skipped and why. A sticker, voice or photo comment shows in the log as `[Sticker]`, `[Voice comment]` or `[No text]`, the way TikTok's Comment history marks them. Cancel stops it, and once a run ends the box stops saying it keeps going. A tap beside the box doesn't close it, Close puts it away while the removal carries on, and a tap on any removal row brings it back (#650).
* New `Comment sheet height` choice under Hushfeed settings > Comments, right below `Open the comments at full height`. Pick 40 to 90 percent of the screen and the comment sheet opens that tall instead of at TikTok's height. It starts on TikTok's height, and the full height switch still wins while it's on (#666).
* New `Let the music line use the free width` switch on the Feed screen page, right under `Hide the music line`. A long track name runs on across the room beside the caption before it's cut off, instead of stopping at TikTok's shorter width (#682).
* New `Raise the caption and buttons` setting on the Feed screen page. Pick how many dp the caption, the music line and the buttons on the right move up on the main feed, away from the progress bar and the tabs. It adds to the room the time over the progress bar already makes, and it starts at 0, which keeps TikTok's spot (#680).
* New `Minutes a LIVE has been on` range in the LIVE feed filters, under `LIVE followers range`. It hides LIVEs that started too recently or too long ago. TikTok's LIVE feed doesn't send when a LIVE started, so the minutes come from the room's ID, which carries the time it was made. A LIVE whose ID doesn't say is kept (#57).
* New `Show Auto scroll in the hold menu` switch on the Playback page, under Auto-advance. It puts TikTok's own Auto scroll in the menu you get when you press and hold a video, without turning on `Auto-advance videos`, so nothing scrolls until you pick Auto scroll there. It starts off, takes effect after TikTok restarts and needs `Automatic video advance` patched (#674, #638).
* New `Hide the Post to feed prompt` switch on the Comments page. Now and then TikTok puts a "Comment refined by AI for faster answers" box under a comment you just posted, with its own rewrite and a Post to feed button, and leaves a "Post to get answers" line once you close it. With the switch on, neither shows and your comment posts as usual. It starts off and needs `Comment tools` patched (#673).
* New `Excluded accounts` list right under `Ghost mode` in Hushfeed settings > Privacy. Ghost mode leaves the accounts on it alone, so they see your story views, profile visits, likes, your typing in a chat with just them and your joins to their LIVEs, and a link one of them shared opens with who shared it. In their LIVE the eye shows they can see you and stays that way when you tap it, since they see every visit. Hide online status still covers everyone, since TikTok sends your status for your whole account. Tick people in the checklist of your mutual friends, which keeps filling in from TikTok while it's open, or type a handle or user ID. It's empty to start and is on TikTok only, not Lite. Thanks to @Anto426 (#655).
* New `Extra button in the bottom bar` choice in Feed tabs, under `Search in the bottom bar`. It puts one more button after your last bottom tab that opens Watch history, Activity center, Favorites or Settings and privacy, and your other tabs stay where they are. Each one opens the way TikTok's own menus open it. It starts on None and needs `Feed tab navigation` patched (#659).
* `Search Liked and Favorites grids` now puts its Search button in each collection in Favorites too. A search there looks through that collection's videos only, and clearing it gives the whole collection back (#672).
* The Search button shows on a collection's Add posts list too. Search your Favorites there, tick every match you want and add them to the collection in one go (#671).
* New `Remove all notifications` row under Privacy > Clean up your account. It deletes every notification on your Activity page one at a time, with the same pauses and running count as the other removals, and a `Date range` there keeps it to older or newer ones. TikTok has no button that clears them all, so a long list takes a few minutes (#622).
* New `Vehicle motion cues` switch on the App page. Dots along both sides of the screen sway as the car speeds up, brakes and turns, which can ease motion sickness when you watch from the passenger seat. They only show while the phone feels the car moving, the motion sensor is read only while TikTok is on screen, and nothing goes online. It starts off (#651).
* New `Show descriptions under each setting` switch in Colors and language. Every row prints what it does right under its name, the way the settings used to look, and the ? buttons go away. It starts off (#676).
* New `Hide every pop-up` switch on the Feed screen page, right above the `Block popups` checklist. It hides every prompt and promo sheet TikTok's pop-up layer tries to show, the ones you haven't seen yet too, so you don't have to tick them one at a time. Sign-in, CAPTCHA, verification, age, privacy and ban prompts still show. It starts off (#647).
* `Hide tips on your profile` also hides the "+ Add college" pill under your bio. You can still add a school from Edit profile (#647).
* New `Keep the video below the top tabs` switch on the Playback page, under `Fill a tall screen instead`. With `Fit the video to the screen` on, a video in the main feed used to sit with its top behind For You and Following. Now it starts just under them, and a video too tall for the room left gets a little smaller. It starts off (#647).
* The About your TikTok account card at the top of Hushfeed settings has two new links. `Show them` lists every switch TikTok can see, the ones with the red exclamation mark, with the page each one is on, and a tap takes you right to it. `Turn them all off` turns off the ones that are on in one tap, with an Undo in case you change your mind. If you've already tapped Got it, both are in About Hushfeed > About your TikTok account too (#622).
* A `Region check` card sits at the top of the Region page while `Override SIM details` is on. It lists the country your SIM, operator code, locale and typed time zone each point to, and the store region TikTok's own servers saved with where it came from. It's all read on your phone, and nothing is looked up online. By default TikTok's servers still get your real SIM, so a store region from the country you're in is normal and the card says so. Only your own settings naming different countries reads as a mismatch. `Turn overrides off` switches `Override SIM details` off in one tap, with Undo (#688).
* New `Hide TikTok's sticker sets` switch under Hiding on the Comments page. It takes TikTok's own sticker sets out of the sticker panel in comments and chats, the ones TikTok puts there for you and any you added from its sticker store. Sets you made stay. It starts off (#640).
* New `Folder per creator` switch on the Downloads page, under `Photo filename`. Each creator's videos and photos go in a folder named after them, inside your video and photo destinations. It does what starting a filename with `{creator}/` already did, so you don't have to know that trick. It starts off (#706).
* New `Date saves by when they were posted` switch on the Downloads page, under `Folder per creator`. Photos and videos Hushfeed saves get the date the post went up written into the file, so your gallery and backups sort them by that day and not the day you saved them. It starts off. pbzin sent it in a pull request (#712).
* Two new switches on the Feed screen page put buttons beside the play icon while a video is paused. `Show Find song on paused videos` names the song that's playing with Shazam. `Show Translate on paused videos` sends the picture on screen to Google Translate or Google Lens, and adds the same button to the screen where you crop a video's picture, so you can translate one sign or caption. Both start off (#765).
* New `Hide the loading line` switch on the Feed screen page, under `Hide the progress bar`. It takes away the thin line that moves along the bottom of a video while it loads, and leaves the progress bar alone. It starts off (#770).
* New `See-through search bar` switch on the Feed screen page, under `Stop the blink under the bar`. It takes the dark band off the search bar below videos, so the video shows behind the words. A tap still opens the search. It starts off (#770).
* New `Collapse the bottom bar` switch on the Feed screen page, under `Pill corners`. It puts a small arrow beside Profile. Tap it and the bottom bar slides away, and the caption, the buttons on the right and the progress bar move down into its place. The arrow stays in the corner to bring the bar back. It remembers what you picked, works with the floating bar too, and Inbox, Profile and every page that isn't videos always keep the bar. It starts off (#766).
* New `Shop in the bottom bar` switch in Feed tabs, for accounts where TikTok took the Shop tab away and put Friends there. Turn it on and restart TikTok, and Shop has the second spot in the bottom bar. What the tab shows is still up to TikTok Shop, so it can be empty in a country that doesn't have it (#772).
* New `Hide film, show and game tags` switch on the Feed screen page, under `Hide effect and template tags`. It takes away the tag above a video's description that names the film, series, anime, book, podcast or game it's about. It starts off and changes as soon as you flip it (#774).

### Changes

* `Right column colors` set to black paints TikTok's Auto scroll button too, and takes the dark pill behind it away so you can read it (#732).
* `Video text color` and `Backdrop behind video text` work in the full screen player too. The creator's name and the description both kept TikTok's look there (#732).
* `Block popups` can now stop the sheet that asks you to rate TikTok with stars. It joins the checklist as `rate_your_experience` the first time TikTok tries to show it, and `Hide every pop-up` hides it too.
* See-through bars now fill 9:16 videos edge to edge on phones using gesture navigation too (#145).
* You can now hide TikTok's floating Auto scroll icon on videos without removing Auto scroll from the hold menu (#732).
* You can now fade TikTok's top tabs and bottom bar independently in Feed screen (#145).
* With the time or bigger handle on, TalkBack can move playback along the progress bar.
* Shop images can load through a proxy that requires a password.
* Local addresses stay off your proxy, even when you switch networks.
* After changing a comment filter, use the restart button to refresh comments TikTok already loaded.
* Videos and LIVEs stay in view as they shrink into picture-in-picture. Android could briefly cover them with the app icon.
* If text gets cut off on a tall phone, turn on Fit the video to the screen in Playback.
* You can rename For You and Following, hide the underline or turn the buttons on the right black.
* Comments stay open when you unfold your phone.
* A single tap no longer starts the vehicle motion cues.
* For You keeps playing the current video when a new batch matches your caption or recommendation filters.
* The mobile video quality limit now uses your current connection when you turn it on.
* Playback skips account checks when both watch history options are off.
* App settings now open when Story Highlights is the only option you picked.
* You can move Full screen to the menu you get by holding a video.
* Japanese and Chinese post times now put AM or PM before the hour on a 12-hour clock.
* Import rejects time zones with hidden control characters and keeps your previous Undo.
* Changing your local badge picture now updates it beside your username even without a display name.
* You can hide the progress bar on videos or hide the status bar just in Clear display.
* The push delivery report counts LIVE alerts TikTok skipped before notification handling.
* You can delete Activity and system notifications together. Switching accounts cancels the countdown.
* Clear old profile views on this phone and restore them later. New visits still appear.
* You can hide your profile photo on this phone without changing it for everyone else.
* Tall photos keep their edges when you open Clear display, swipe and return to the feed.
* Captions can turn on automatically when your phone is on silent, vibrate or low volume.
* You can hide the story count on Following and keep the circles.
* Glass settings now say which panels they change.
* With Stop video looping on, tap once to replay a finished video.
* Hide follower notifications now works with custom notification sounds too.
* Hide Settings and privacy rows now lists Close Friends in the right place and uses the names you see in TikTok.
* Preview a video from your gallery on the camera or LIVE setup screen. Only you can see it.
* Turn on Story Highlights under Profile to bring back the missing row on eligible accounts.
* If your Material You icon still shows the old colors after a wallpaper or dark mode change, your launcher may have kept a copy. The new colors appear when it refreshes the icon.
* Hold Record in a LIVE to schedule up to two streams. They can keep recording when you leave. Stop either one from the notification.
* Delete watched offline videos now runs even when TikTok skips its usual cleanup at startup.
* The Offline videos picker now includes your best quality saves when it estimates how much space a custom limit needs.
* Video playback quality can now pick 1080p when TikTok lists the resolution separately from the stream name.
* For You can load another page when the first batch falls short of your preload count.
* Turn on Pinch to zoom in LIVEs under Playback to hide chat while you zoom in on a portrait stream. Lift a finger to bring chat back.
* Use Comment sheet opacity in Comments to see the video behind the list. Set it back to 100% for the usual look.
* Don't start the first video now leaves other apps' music playing until you tap to start the feed.
* Button gradient lets you pick a second color for TikTok's primary buttons. Leave it off to keep a solid color.
* In Colors and language, you can make settings rows more compact or switch the category icons to Material.
* Top, Back and End stay visible while TalkBack or the keyboard is on a grid button.
* Restoring a backup updates the saved sticker shown in Inbox. Opening Inbox or Share sheet no longer interrupts TalkBack with a settings error.
* You can find Grayscale videos in Playback and search even if you install it on its own.
* Activity search stays available when you switch to New followers and back.
* If TikTok can't clear an Activity search, you can still refresh and load more notifications.
* Turning off Allow Duet and Stitch restores the original settings even on posts TikTok copied or refreshed.
* Swiping up to a LIVE or a photo post no longer lets a speed gesture change the previous video.
* Restore checks the time zone before changing any settings. The Time zone row now tells you when to restart.
* TalkBack starts on the tab you chose when TikTok opens, so Inbox comes before Add people.
* Simplified Chinese now uses 推荐 for For You, 关注 for Following and 清屏 for Clear display. The filter for unpersonalized videos also says which videos it hides.
* When you open replies while signed out, a message tells you if TikTok didn't load any more. Replies already on screen stay there.
* Keep Watch history and Keep Search history can put the shortcuts back on your profile if TikTok has shown them on this account before.
* Grayscale videos in Playback turns feed and search videos black and white. The controls keep their colors. This can use more battery.
* Remove watermark also works when you save your own unpublished photo draft to this phone. Required marks stay in place.
* Hide Streak Pet removes its chat shortcuts and floating widget. Streak invitations have a separate switch.
* Pick all now works in playlists. It selects loaded posts and skips videos already saved when that check is on.
* The like report shows when a later reply for the same video comes back with the heart off. A successful tap alone leaves the result unconfirmed.
* You can hide LIVE previews by creator and start a chat log for one room. Save it before leaving to keep up to 2,000 displayed messages without sender names.
* You can hide individual chat shortcuts without changing how you type or send a message.
* Archive new posts can watch up to 20 creators per account. It saves eligible new public posts while TikTok is open and keeps your copies if a post disappears.
* Uploads to WebDAV can back up new video saves. Locked vault keeps them encrypted on this phone instead. Both start off.
* Settings pages now keep their controls together. Search and the restart button stay in the same place.
* Mark notifications as read clears Activity and New followers when you open Inbox. Chats keep their unread counts.
* Turn on Save chat media under Downloads, then hold a photo, video or voice message to save it. Disappearing messages stay out of the menu.
* Search your followers checks up to 10,000 names and handles. Blocked accounts opens TikTok's list so you can unblock one person at a time.
* Share goes back to its original state when two swipes overlap in Clear display.
* Translate comments works from both the regular header and the comment management screen on 48.3.3.
* Turn on Thoughts recognizes the separate creation and viewing options on 48.3.3.
* The Share panel patch can run alongside the other 48.3.3 patches.
* Your Favorites hold action works when TikTok reuses the buttons.
* The feed Save button stays hidden after a video row refreshes.
* Hiding the bottom right Tako button covers the new fixed layout.
* Hide Thoughts on profiles covers the 48.3.3 avatar layout.
* Local profile backgrounds work with the new crop option on 48.3.3.
* The camera brightness setting covers the new flash controls on 48.3.3.
* Clear display no longer brings back a hidden button when TikTok reuses a video row.
* Seen history can keep 50,000 or 100,000 videos per account on supported devices. The default stays at 10,000.
* Choose how many upcoming feed videos to preload, up to 20. Leave it at zero to use TikTok's choice.
* Delete watched offline videos keeps the video you started while cleanup was running.
* Disable QUIC is available under Region. It leaves your proxy settings alone.
* Long settings page names wrap when you use large text.
* Offline videos can play again after you reach the end on 48.3.3.
* LIVE Audio only handles both ways a room can load its stream. Clear screen also follows the new room layout.
* The tablet Auto scroll button respects your setting on 48.3.3.
* Holding a profile picture opens the save menu on your profile and other profiles on 48.3.3.
* Languages you excluded from automatic translation stay excluded on 48.3.3.
* On TikTok 48.3.3, hiding the Know the facts banner works again.
* With see-through bars on, recommendation controls and shop or drama titles stay clear of the tabs. Tall LIVE previews reach behind the bar.
* Replies per tap uses the digits of your settings language.
* The streak picker reads out a number for each saved sticker. The prompt to open Inbox fits on smaller screens.
* Allow hardware decoding at startup lets TikTok try your phone's video decoder right away. It can still fall back to software.
* When you put the buttons below the caption, a partial refresh of the row keeps the other buttons available.
* Returning to a video that stalled off screen brings its cover back.
* Remove feed ads now covers sponsored videos added to profile lists in TikTok Lite.
* With Keep likes on this phone on, loading a fresh copy of a video no longer erases your local like.
* The unfollow preview shows the difference between your profile counts and the accounts TikTok returned. Inactive accounts stay hidden unless you choose to show them. A stalled follower scan stops before you can select anyone.
* You can open the player menu while watching a LIVE unseen, even before the host appears. It uses the quality choices and viewer count available for that room. Chat stays off.
* Choose streak friends shows your recent chats first. You can send a saved sticker instead of text. If the sticker is gone, nothing goes out.
* Glass sheets can blur photo posts and short videos behind comments. The effect also covers held messages, Inbox menus, message banners and the block prompt. A slider sets the opacity for sheets and the floating bar.
* Country and date text size and opacity now work beside the name too. Search and stories use the details TikTok supplies for that post.
* The edge strips leave swipes in Search, messages and other pages alone.
* Glass feed tabs adds a glass background behind Following and For You. The floating glass bar can blur Inbox and Profile when the page runs under it.
* Hold Favorites to go straight to all your collections, or choose how many appear before More. You can put your favorites first and hide Create new collection.
* Saving a video no longer brings up an empty share sheet when all the suggestions are hidden.
* You can replace Start recording with Saved collections in the menu you get by holding TikTok's app icon.
* Turn on Delay video covers in Playback to avoid a flash of the cover as you swipe. If playback takes a while, the cover appears after 1.2 seconds.
* Pause on comments takes effect again when you return from a profile to an open comment photo and its replies.
* Move video buttons to the bottom puts Like, Comments, Save and Share in a row below the caption on the main feed.
* Hide the floating Inbox count keeps the number on the tab. Show full Activity text lets long notifications wrap without opening them.
* Change the size of profile text and hide Followers or Following counts without losing the lists. You can hide those entries entirely too. Profile headers show the country when available, and hidden Reposts and Stickers tabs stay hidden.
* In Posting, Keep the original frame rate on upload lets your phone encode up to 120 fps. TikTok may still lower it after upload.
* To translate LIVE comments as they arrive, set Translate LIVE chat to Automatic in Playback and reopen the room. Manual only turns off automatic translation. TikTok still decides which languages it supports.
* Text and the progress bar stay above the floating tabs as you swipe between videos.
* Caption above comments now handles photo titles too. The title and translation button move with the description so they don't leave a gap on the feed.
* Exit clear display stays available if you tap it while two landscape videos overlap.
* Picking a classic emoji leaves any spaces the comment editor adds after it.
* Turn on Show shared posts separately in Inbox and reopen the chat to see which video each reply goes with.
* Feed screen can hide the creator's name or @username without hiding the caption or date.
* Open Share on a photo post and tap Make sticker to use the photo you're looking at.
* A drag that TikTok accepts just above the progress bar no longer opens Collections or comments.
* Playback adds a Full screen button for vertical videos. In landscape you can start with Clear display, make the menu black or choose a collection after saving. Leave Clear display from the three dots.
* Turn on Classic comment emoji in Comments and hold the smiley to pick from 46 faces. Codes like [proud] appear as emoji on your phone. Other people may see the code.
* The Reposts tab now follows your profile grid corner and spacing settings.
* The card above a chat uses your local follower and following counts. An opened greeting card shows the sender's name as you saved it.
* On TikTok 48.3.3 the comment sheet uses your chosen height even when TikTok has already saved its own measurement.
* Turn on Newest stories first in Following under Inbox to sort story circles by the latest post from each account.
* Set Replies per tap under Comments to request 20 or 50 replies at a time. TikTok may send fewer.
* Hold a comment to block its sticker. You can undo a block or edit the list under Comments. The Trending tab and comments with trending stickers have separate switches.
* See-through bars keep the sides of a wide video in view when TikTok draws it inside a taller player.
* Missed a streak milestone? Hold More in a private chat or open Create a streak card in Inbox settings. Save the animation to your gallery and pick it when you make a Story.
* Top search results get a second ad check when TikTok adds cards after the page first loads.
* The host menu can now appear on a LIVE opened unseen from the Inbox even when TikTok leaves the host out of the stream details.
* Drag the slider in Fade the video controls or type an exact percentage. The controls keep that opacity while you scroll.
* Hiding call buttons in a chat works with TikTok 48.3.3's new title bar and leaves Starred in place.
* You can now pick who to unfollow after checking who follows you back. Everyone starts unchecked. A retry only includes people you picked.
* In Inbox, `Hide the Create a story page` now hides the Add close friends prompt too. Restart TikTok after changing it.
* Turn on Separate download buttons in Downloads to choose a video with or without the watermark each time you open Share.
* Turning off Remove watermark now keeps TikTok’s watermarked copy when you save photos or videos, even with a video quality selected.
* Turn on Also filter it to keep your choices from TikTok’s Not interested sheet. Tap Submit to add the selected creator, song or hashtags to your local filters.
* One press on Share also copies the link on stories and highlights. Press again right away to open the sheet. If the copy fails, the sheet opens on the first press.
* On a photo with music, choosing Save video keeps the song even with Download original photos on. Save photo still gives you the image.
* Live Photos in stories save their motion as MP4s. Regular photos in the same story stay photos.
* At the same resolution, Highest prefers the higher frame rate for playback and downloads. The quality picker distinguishes 1080p60 from 1080p30.
* In Share sheet settings, rearrange or hide actions separately for Share and the long-press menu. Set an opening size for each or open it at full height.
* Hide Join this hashtag separately from Jam Sound and Use sound. The sound page switch now handles buttons without an accessibility label.
* Turn on Keep music playing alongside TikTok under Playback to hear your music even while a video has sound.
* The speed menu shows your saved playback speed after a swipe or restart.
* The block icon on short comments keeps the same shade as the time beside it.
* Hide like counts on comments takes effect before the first frame. Turn on Keep counts on my comments to see likes on your own comments and replies.
* Long like counts on stories now fit under the heart, including when Show exact counts is on.
* Show exact LIVE battle scores now works on the supporters list even with Show exact counts off. Rows with no score keep the text TikTok sends.
* LIVE controls now finds the co-host score on TikTok 48.3.3.
* Feed screen lets you set swipe left and double tap separately for profile videos, pick when each works in Clear display and move collections to the bottom right.
* Dragging the progress bar back keeps your place in the video without opening collections. Clear display remembers where Favorites was after you restart TikTok.
* In Feed screen, turn on Fade out the eye to hide the eye two seconds after you hide the controls. Tap the same spot to bring them back.
* Turn on Hide LIVE battles in Feed filter to skip battles while keeping other co-hosted LIVEs. Creator exceptions still apply.
* If a layer behind the glass bar fails to draw, captions on other layers and later videos can still blur with the video.
* Turn on Hold a comment to share in Comments to always get TikTok’s full menu on a long press, where you can send the comment to a chat. Block and Show account country stay in it.
* Message in the LIVE menu opens a private chat with the host. You can open it while watching unseen. Nothing is sent until you send it yourself.
* Set Comment translation languages in Comments to a list like `es, en`. Tap Translate under a comment or reply to see it in Spanish and English. Tap a language to fold it or Show original to hide both. Leave the list blank to keep the button off. TikTok has no text for some languages, Amharic among them right now, and then the line says so (#704).
* You can set defaults for creator folders, post dates, the Share with bar and the unread count editor when patching. Your chat counts stay on your phone.
* Names you set with Edit on this phone also appear on the card above a chat and in the notice when you’ve blocked that account.
* Not interested now tells TikTok which creator and feed the video came from, even if you opened the same video in two places.
* Auto streak and Send it now wait for TikTok to confirm a message or spark. You can try again if TikTok refuses it. A send with no answer stays unconfirmed so it won’t go out twice.
* The diagnostic report keeps LIVE alert counts after TikTok restarts. It shows how many arrived, how many were dropped and whether Android was asked to post them. Notification text stays private.
* Hide playable games also catches Minis posts that use a single link or a game card. Other mini apps stay in the feed.
* The diagnostic report separates failed likes from those TikTok accepted. A reply with no readable status counts as unconfirmed. The same check covers LIVE chat.
* Turn on **Edit unread count** in Inbox, then press and hold a chat to set its count on this phone. The number stays through refreshes and restarts. **Reset unread counts** brings back the real counts for this account. Read receipts stay the same.
* Browser protection keeps TikTok's controls off outside pages even when the browser is slow to switch pages.
* Restoring a backup tells you which privacy switches it turned off and where shared links and downloads now go.
* The network proxy closes idle connections after five minutes. A download in progress keeps its connection.
* Long filenames keep their extensions and album numbers. Videos leave room for the subtitle language, and downloads reject names that lead outside the folder.
* If Android can't open the screen lock, TikTok stays covered. Tap Unlock to try again. Time spent in picture-in-picture now counts toward the lock delay.
* The Feature Gate Lab waits for a known type before applying a saved rule. It also checks fields inside a rule for paid features.
* Grid controls and gestures reuse the methods they find instead of looking them up on every use.
* The Lab looks up a structured setting's constructor and fields once per class.
* Writing a diagnostic entry no longer counts every line in the log first.
* Dark LIVE panels reuse their color sample and look up each type of view's paint fields once.
* Hushfeed checks the TikTok Lite file before patching. If the file has the right version but a different build, the message tells you which APK to use.
* Hushfeed moves to TikTok 48.3.3, and only that one. 48.2.1 isn't supported anymore. Get the 48.3.3 bundle or APK from APKMirror and patch it with your usual signing key so your login and settings come along.
* Bundles from here on need Morphe Manager 2.12.0 or newer, or morphe-desktop 2.8.0 on a computer. Hushfeed is now built against Morphe patcher 2.9.1, the one those two ship, and older Managers won't load it.
* `Pick videos to save from profile grids` takes up to 5,000 posts in one run now, where it stopped at 50. `Pick all` picks that many of the posts TikTok has loaded, so scroll down to load more before you tap it again. Picking stories or drama episodes still stops at 50. pbzin sent it in a pull request (#702).
* A Live Photo in a photo post you save from a grid, or with a whole profile save, comes out as its own MP4 next to the other photos, the way a single save does. Only its still picture was kept before. When its video can't be found, the post counts as skipped instead of going out as a still. pbzin sent it in a pull request (#701).
* `Hide playable games` also hides videos that link to a TikTok Minis game, the ones with a game's icon and name over the caption. Marking them Not interested didn't stop them (#697).
* A long LIVE recording with the `Screen` source no longer stops at the 2 GB size limit either. It goes on in a new video while the LIVE is still on screen, the way `Stream only` does, and Android doesn't ask to record the screen again in between (#526).
* With `Override SIM details` on, the `IMAGE LOADS` part of the diagnostic report shows what TikTok's image loader saw once a picture fails or gets canceled, even with `Log diagnostics` off. That's where each picture server's address came from and what the server answered, and the heading says why it's there (#415).
* `Hide search result tabs` lists Top now. Tick it and the Top tab is gone from your search results, with Videos moved into its place, so a search opens on Videos. If Videos is ticked too, the search opens on the next tab left. Ticking every tab leaves the strip as it is, because a search has to open somewhere. The checklist is in Hushfeed settings > Feed filter (#669).
* `Stop search results playing on their own` covers the Videos tab of a search. It only reached the Top tab before, so the grid of videos still started playing by itself (#669).
* `Hide suggestions on the search page` says it needs a restart now. The hint word in the search box goes right away, but "You may like" and the trending searches card stay on the page TikTok already loaded until it restarts (#610).
* When TikTok turns down a comment, Hushfeed tells you what TikTok said. A comment that won't post only shows Tap to retry, and tapping it sends the same thing again. Now the reason shows once on screen, and the diagnostic report keeps TikTok's last answer to a comment, or the kind of error when the request never got one. It needs the `Follow diagnostics` patch, which is in by default (#654, #662).
* The Hushfeed menu on a LIVE has a `Mute` row now, right under Record. Tap it and the LIVE goes quiet while the picture keeps playing, and the row turns into `Unmute`. A LIVE you muted from the small window gets its sound back by itself when the window grows back into the room or closes. The row is in the small window's menu and in the one the share panel opens, with `LIVE controls` patched (#413).
* The host's card in a LIVE you watch with `Watch LIVEs unseen` shows their bio under their name now, cut off after three lines, when the room TikTok loaded has one. It's read from that room, so the card still sends nothing to TikTok (#554).
* `Unfollow accounts that don't follow you back` now explains the gap when your profile says you follow more accounts than it checked. TikTok leaves banned, deactivated and hidden accounts out of the list it hands over, so the box shows TikTok's count next to how many it listed, and how many of the accounts it found are still followed when the run ends. If TikTok cut the run short, `Try the rest again` goes back to the ones that are left with longer pauses (#663).
* The diagnostic report's `WHAT TIKTOK ANSWERED` part now keeps your last LIVE comment too, even with `Log diagnostics` off. It says whether TikTok took it and whether it went to the LIVE you'd entered last, without the LIVE's ID. If your LIVE comments don't show up for others, export a report right after one (#110).
* Hushfeed's LIVE menu has a `Follow` row now, right after Mute, for a host you don't follow yet. It's in the small window's menu and in the menu over a LIVE you watch with `Watch LIVEs unseen`, and neither of those shows the room's own Follow. A tap sends the same follow TikTok's Follow button sends, and a toast says whether it took. It needs `Account cleanup` and `LIVE controls` patched (#413, #554).
* `Hide inserted cards` names the People you may know card in its description now. It's the switch that takes that full-screen card out of For You, and the description only called it a friend recommendation card, so searching the settings for it found nothing (#678).
* Searching the settings finds each profile tab by name now. The tabs are only listed inside the `Hide or reorder profile tabs` picker, so searching "stickers" turned up the sticker features and never the Stickers tab. Each tab shows as a result of its own, and tapping it opens the picker with that tab's box in sight (#456).
* Searching the settings for "transparent" or "translucent" now finds `See-through bottom bar` and `Pages under the bar`. The second one also says it covers Profile and Inbox (#776).
* A category's page in the settings has Search at the top and the chips right under it now, and once you scroll past the chips a copy stays pinned over the rows. The page's bar holds just the back arrow, the way the other Hush packages do it.
* New `Show categories as a grid` switch on the settings' main page, right under `Show all settings as a list`. It lays the categories out as tiles, two across or three on a wide screen, and a tap on a tile opens its page. It starts off.
* The ? help sheet shows a picture of what a setting changes, Off beside On, for the switches you can see on screen, like `Hide the bottom tab names`, `Hide the Full screen button` and `Hide the unread badges on the bottom tabs`. `Bottom bar height` has a ? now too, with its shortest and tallest bar. The picture kit comes from HushGram by way of HushPine.
* A choice row keeps just its value under its name, and the note about what it covers waits behind its ?. A greyed row shows only what to turn on first, and its description waits behind a ? that still opens while the row is greyed.
* Saving a video with no connection works now when the whole video is already on your phone, from TikTok's Download in the share sheet, a long press or the save button. TikTok used to stop with "No internet connection" even for a video it had just played. With a connection, a save copies the file straight from the phone too when it's there in full, instead of downloading it again (#647).

### Bug Fixes

* A LIVE you watch with `Watch LIVEs unseen` keeps moving when it goes to the small window. The picture froze there while the LIVE played on, because Hushfeed's own line about the LIVE hid the view TikTok shows the video in (#413).
* `Swipe left on profile videos` now works on a video you open from its creator's profile, and on your own videos. TikTok never swipes there itself, so the setting did nothing before (#445).
* With `Swipe left` set to open comments, a left swipe on Following works while the stories and LIVE row is open at the top. TikTok hides the video's buttons then, so nothing opened. The row now folds away first and the comments open right after (#445).
* Videos you've already watched don't come back in the full screen player anymore when `Hide videos you have already seen` is on. The player loads its own pages, and those never went through the filter (#732).
* A video you marked Not interested in the full screen player stays gone. TikTok only took it off the screen, so it came back at the end of the next load or when you opened the player again (#732).
* With `Keep the next videos in full screen` on, marking a video Not interested in the full screen player moves on to the next video. It used to close the player and drop you back in the feed (#732).
* Auto-advance slides to the next video evenly now. The page used to jump most of the way on its first frame and creep the rest (#732).
* On accounts with a Shop tab, the Inbox's back arrow was drawn right on top of the add icon in the header. The icons now start beside the arrow (#758).
* With a dark theme on, the banner that drops from the top for a new message could be a white card with nearly white text. The card now takes its color from the same theme as its text, and its corners are as round as TikTok's sheets (#758).
* `Keep unsent messages` missed stickers and other messages without text when they were sent and unsent while your phone was offline. They stay now. If TikTok sends nothing but the fact that a message was unsent, you get TikTok's own unsent line instead of a gap (#757).
* Diagnostics logging costs less while it's on. Each line gets cleaned of private details once. It used to go through the same work up to seven times, on whatever thread wrote it (#759).
* The blur behind the bottom bar rests between pictures. It woke on every frame to see if it was time for a new one, and it made a fresh copy each time it found the same video (#759).
* The floating bottom bar measures its icons only when the bar changes. With `Stop the blink under the bar` on, it did that again on every frame of the video (#759).
* The font line in a diagnostics report says how many times TikTok asked for a font. It used to read as if that many fonts were built (#759).
* With `Watch LIVEs unseen` on, a LIVE you open from a creator's profile shows who's hosting and has its own X to close it. The chat and gifts still load only after you tap the eye to let the host see you (#744).
* `Disable telemetry` now stops TikTok's performance monitoring uploads too. Speed, network and error statistics still went out in batches with the switch on, because that part of TikTok sends them its own way.
* The colored tiles beside the categories in Hushfeed settings show whole again. Their top and bottom edges were cut off.
* App lock keeps track of dialogs that open as the lock comes on. On phones that hide the window lock, it checks for dialogs when the screen lays out.
* Background work sees the current screen when you switch activities.
* The network report keeps request counts and sizes together when different kinds of requests arrive at once.
* If several connections through Network proxy fail at once, Hushfeed checks the proxy once for the whole group.
* When a download finishes, the next save waiting for Wi-Fi can take its place even if another thread just added it to the queue.
* The feed filter log shows the count for the pass that wrote the entry, even when another pass starts on the same list.
* Opening a section or the Lab frees the previous settings screen's views. The page rebuilds them when you go back.
* With Dark LIVE panels on, a closed panel no longer keeps its room in memory or redraws on every layout. Reopening a page still brings back its dark theme.
* The comment sorting preset works on TikTok 48.3.3. One retired animation setting kept the whole preset from applying.
* The Excluded accounts picker under Ghost mode can list friends on Android 6 again. It tried to sort them with a method that arrived in Android 7.
* With the floating bottom bar on, the playlist, search and shop bars under a video's caption don't sit on the progress bar anymore. The pill takes the progress bar up, and the caption went up less than that, or not at all on the Following tab, so the bar along its bottom ran into the line. The caption now goes up as far as the progress bar and keeps TikTok's usual gap over it (#680).
* Hushfeed's settings draw a lot less while they sit open. The colors drifting through the page titles kept the screen drawing about 60 frames a second even when nothing else moved. Between the white sweeps that drift now draws half as often, and it looks the same.
* With `Best quality for Offline videos` on, the `Offline videos limit` row's storage estimate counts the bigger files it saves. It used to read as if every video were saved in TikTok's lighter quality, so it came out low. It scales TikTok's own 2 MB a video by how much sharper your recent saves were than what TikTok would have picked (#563).
* Opening TikTok's Offline videos page the first time doesn't wait on Hushfeed's list of saved qualities anymore. With thousands of saved videos that list can reach about 1.5 MB, and it's now read in the background while For You loads (#563).
* The page chips at the top of the settings keep their round ends with larger text sizes.
* The feed runs smoother with `Play SDR instead of HDR` and `Blur the video behind the bar` both on. With the SDR switch on, TikTok draws its videos inside its own window, and the blur used to copy the picture there in a way that made the app wait about 20 times a second. It copies the picture in the background now, the way it already does for videos TikTok draws on their own layer (#698).
* On Android 13 and later, `Play SDR instead of HDR` has a new switch under it, `Draw videos inside TikTok`. Since 0.88.0, Play SDR draws videos inside TikTok's window so a Dolby Vision or HDR10+ post stays at normal brightness too, and on some phones that extra work made the feed feel laggy. Turn the new switch off and videos go back on a layer of their own after TikTok restarts, while Play SDR keeps picking the standard version of every video that has one (#698).
* `Hide the TikTok Minis icons in the profile menu` also catches the icon card when TikTok puts it at the bottom of the menu or files it under another name. The switch used to miss it there (#697).
* Typing in `Search settings` doesn't make the keyboard flicker anymore. On some phones with Gboard or SwiftKey, a search with results (like "s" or "hidd") restarted the keyboard dozens of times a second, so letters got dropped and a capital came back after each one. The results list kept taking focus away from the search box for a moment every time it redrew, and now it leaves the box alone (#696).
* With `Override SIM details` on, TikTok's security check now reads your phone's own network code, the same one the puzzle request already carries. Before, it got the preset, so the two disagreed and a solved puzzle could come right back until Hushfeed was paused. The rest of TikTok still sees the preset (#612).
* `Keep a streak going` keeps messaging a friend who changed their @handle. It looked for the handle you typed and gave up once it was gone, so their streak message stopped. Now the chat their streak went to before finds them under the new handle (#626).
* A reply you send from a message notification no longer leaves the notification spinning on Android 15 and newer. The message went out, but TikTok only cancels the notification afterwards, and Android keeps a notification you just replied to until the app updates it. Now it's updated without a sound and goes away (#684).
* `Ask before Not interested, Unfollow and Block` asks before the Unfollow row too. That's the row in the sheet the Following button opens on an account's profile, next to Customize name, and it used to unfollow without asking (#639).
* `Confirm before a quick repost` covers holding Like now. On TikTok 48.2.1 a hold on the heart likes the video and reposts it about half a second in, with no menu, and the switch only knew the Repost button under the video, so the hold reposted without asking. With the switch on, the first hold does nothing and says "Hold again to repost", and a second hold on the same video within 4 seconds goes through. `Keep long press from reposting` still stops the hold altogether (#642).
* With `Dark LIVE panels in dark mode` on, a LIVE's daily ranking opens dark too. It sits on a white sheet of its own, so it stayed white while the other LIVE panels went dark. Now the sheet turns black, and so do the rows, which paint their own white fill, so the names on them stay readable. The strip along its top goes dark as well, and the top three's names and the ranking chip's text turn light so they show up on it (#159).
* While Hushfeed records a LIVE in the small window, the window's menu button turns into a white circle with its three dots cut out, and it goes back to plain dots after Stop. The dots were meant to turn red, but Android draws every button in the small window white, so a recording window looked like any other (#413).
* `Hide stories from accounts you don't follow` covers the full-screen story viewer on TikTok 48.2.1 now. The circles were gone from the tray, but swiping through stories still landed on the ones from people you don't follow, because this TikTok puts the viewer's pages together a different way. A story you open from someone's profile still plays (#449).
* With `LIVE time and viewers in the small window` on, the viewer count in a LIVE's small window keeps up with the room now. It stayed at the number the room had when it loaded. The count comes from TikTok's own counter in the room, so it needs `LIVE controls` patched, and a LIVE you watch with `Watch LIVEs unseen` keeps the number it loaded with, because Hushfeed doesn't ask TikTok about a room you're watching unseen (#413).
* `Hide the thumbs down on comments` leaves the share arrow beside a comment's heart alone. Where TikTok puts Share in that spot, and with `Share any comment` on, Dislike moves into the menu you get by holding a comment, but the switch hid the spot anyway and Share went with it (#667).
* With `Thumbs down blocks the commenter` on, the spot beside a comment's heart shows the block symbol even where TikTok puts its share arrow there. The arrow kept showing, so a tap on what looked like Share blocked the commenter (#667).
* The black "No picture from this LIVE yet" cover is gone from a LIVE's small window. It could get stuck over a LIVE that was playing, or over the top left corner after the window grew back to full screen (#413).
* With `Hide the caption` on, the creator's name no longer sits above an empty gap over the progress bar. The caption's frame kept its height and the space under it after the caption went. The frame goes with the caption now, the way it does on a video with no caption, and stays when TikTok shows something else in it, like See translation (#652).
* `Backdrop behind video text` now puts its band behind the country and date line under the caption too (#652).
* A long country name no longer pushes the date off the line under the caption. The country gets cut short with an ellipsis instead, so the date always shows (#652).
* The `Floating bottom bar` pill keeps its rounded top on phones and tablets where TikTok puts the bar in a box of its own height, or under a padded edge. The part of the pill that stands above the bar was cut off there, so its top looked shaved flat (#646).
* With `Pages under the bar` off, your own profile's grid no longer shows through the see-through bar or around the floating pill. TikTok lays that page out under the bar by itself, so it looked like the switch was on. The bar is now filled with the color around it there, the way other pages end at the bar (#582).
* `Glass sheets and menus` no longer leaves the comments fully see-through, with no tint and no blur. When TikTok repainted the comment sheet clear or gave it another background, the glass went away but the list inside stayed open. The list gets its own background back until the glass can draw again (#645).
* `Remove all comments` with a `Date range` removes the comments in that range again. TikTok 48.1.3's comment history stopped saying when each comment was posted, so every comment counted as having no date and the run removed none. The date now comes from the comment's own id, and likes and Favorites fall back to the video's id the same way (#650).
* A removal on the Privacy page now waits while TikTok isn't on screen and carries on when you come back. TikTok drops what it's asked to send once it's been in the background for a minute, so a run that kept going with the phone locked or another app open ended with a network error. Deleting picked posts from your profile waits the same way (#650).
* `Swipe alerts away sideways` works on the banners TikTok slides in over the app. TikTok's own swipe up grabbed the finger as soon as it moved a hair up or down, and a sideways swipe always wobbles a little first, so the banner never moved. Now the first real move decides, and a sideways one is Hushfeed's (#577).
* The picture you set for someone in `Edit on this phone` now shows at the top of a chat with someone who blocked you, where TikTok put its "Account not found" picture. The bar over a video they sent you shows your picture and name for them too, and its "Message" box uses that name (#599).
* Comments you stretch with the expand button now reach right up to the status bar, with no strip of video left above them. `Open the comments at full height` goes all the way up as well. It used to stop short of the status bar by the height of the navigation bar (#556).
* With `Open the comments at full height` on TikTok 48.2.1, comments fill the whole sheet and the comment box sits at the bottom of the screen. The sheet's top went up while the list kept TikTok's shorter size, which left the box floating over an empty strip. A picked `Comment sheet height` fills its sheet the same way. Turning either one on or off now shows on the next comments you open, without restarting TikTok (#556, #666).
* After you pick a comment sort like Most recent or With media, the longer title and its sort arrow no longer slide under the expand button in the comments. The arrow stays where you can tap it, so you can open the sort menu again and switch back (#449).
* With `Search in Add to collection` on, the first collection no longer sits under the search field when the sheet opens. The rows stayed under it until the keyboard came up and went away again (#623).
* `Haptics on the tabs` ticks on a tap with the phone's animations turned off. A tap from a video tab to Profile or Inbox moved the lens there without a tick, since nothing slid across the tabs (#660).
* `Blur the video behind the bar` blurs the caption, the sound name and other text under the bar along with the video. The pill used to cover that text with the blurred video alone, so it was cut off at the pill's edge (#573).
* Holding Like doesn't speed the video up anymore on accounts where a held Like has nothing to do. TikTok only gives some accounts its held-Like repost, and where that's off the heart told TikTok's speed hold the press wasn't on it, so holding Like played the video at 2x. With `Long-press controls` patched, a hold on the heart isn't sped up on any account. Holding Like still only reposts where TikTok has turned that on for your account (#675, #709).
* The daily hold covers only the feed now. Once a budget ran out, the hold also stopped videos you opened from a profile's grid, a search, a message or a link, and with `Lock today's budget` on that lasted until the day started over, even though the panel says messages, profiles and search still work. Those videos play now, a link's video included. The next video in the feed is held again (#692).
* On TikTok Lite, `Only from these countries` and `Never from these countries` in the Feed filter work now. Lite's videos don't keep their country where the filter looked, so every video stayed. The filter now reads the same country `Show author region` shows on Lite, and it does that with `Show author region` off too (#657, #670).
* On TikTok Lite, `Remove feed ads` takes out the spots in For You that Lite keeps for another network's ads. Lite fills those spots after the feed is read, so they looked like ordinary videos then and played later as "Sponsored" (#668).
* With `See-through bottom bar` on and `Pages under the bar` off, a video that plays on under the bar outside For You, like a LIVE on Home's LIVE tab, no longer has its bottom covered. The bar took it for a page that stops at the bar and painted over the bottom of the picture. It stays clear over any video under it now, the way it does on For You (#656).
* Hushfeed reads TikTok's message contacts file for `Auto streak`, the names in the activity log and Ghost mode's `Excluded accounts`, and it leaves that file alone now if it ever can't make sense of it. Android's default answer to a database it can't read is to delete it, which would have cost TikTok its copy of your chat contacts (#655).
* The `About your TikTok account` card at the top of the settings shows its red exclamation mark again. The one in its sentence is red too, so it points at the mark the switches wear.
* A change that needs a restart shows one green `Tap to apply changes` button, pinned at the bottom of the settings. It used to sit between the chips and Search and push the page down, and a white bar with `Restart now` came up beside it for a few seconds.
* The status card on the settings' main page lines up with the cards around it. It ran almost edge to edge.
* `Video text color` and `Backdrop behind video text` print only their value in pink, like the other choices. Their description came out pink too.
* The ? beside a setting's name answers a touch anywhere in a finger-sized square around it now. A tap that landed just under it, or a little to its side, flipped the switch instead of opening the help (#676).
* With `Where the date goes on grids` set to `After the view count`, a date too long for its cell shrinks until it fits on the count's line, year and all, instead of getting cut off. The view count and the dot before the date keep their size (#647).
* When `Creators hidden on this phone` or Ghost mode's creator list turns down what you typed, the reason shows under the add box. It used to take the box's whole row, so the box and its Add button disappeared and you had to close the list to fix the entry.
* The Inbox switches work again on TikTok 48.2.1 and 48.2.3. Hushfeed mistook the Inbox's top bar for the list under it, so `Hide the add people icon` came right back and `Hide stories tray`, `Hide TikTok Shop` and the other row switches never reached their rows (#679).
* A stories tray your own switches emptied closes up instead of leaving a blank gap at the top of the Inbox. That happens when `Hide the Create circle in story rows`, the two "from accounts you don't follow" switches, `Hide the Widget circle` and `Stories tray shows` together leave no circle. It opens again as soon as one shows (#679).
* With `Hide the comment bar on opened videos` on, a post opened from a sound's page keeps the dark strip under its "Use CapCut template with this sound" bar. The strip went from under that bar, so the progress bar ran right through it. The plain "Use sound" bar was fine.
* The row of category names stays at the top of a settings page after `Tap to apply changes`. When TikTok came back partway down the page, the row was missing until you changed something.
* Searching the settings now finds the home page's `Report a problem`, `If your account gets suspended` and `Support`, also by words like bug, banned or coffee. Tapping one opens it, and so does Build details when the search started on another page.
* A message that comes up while TikTok plays in the small window, like the one for a saved LIVE recording, shows on your screen instead of squeezed into that window.
* Tako's bubble in the bottom right corner fades with the other controls. It used to stay bright with the controls set to invisible or dimmed.
* `Open external links directly` covers more links. The news link on a video, the article sticker and website links in chats now open in your phone's browser. Before, only links on profiles and in stories did. Links to TikTok itself stay in the app (#764).
* The comment search box starts empty when you open the comments of the next video, and the keyboard goes away with the comments instead of staying up over the video. A search with few results also gets a `Load more` button, since a short list has nothing to scroll (#763).
* A LIVE you moved to with an arrow in the small window fills the screen again when the window grows back. Rooms with guests or a co-host kept the small window's size and sat in the top left corner, because TikTok works out their layout only once and it did that while the window was small (#413).
* `Story circle size` set to Small no longer leaves an empty gap between the circles and your chats in the Inbox. A new size also shows as soon as you're back in the Inbox (#768).
* `Hide tips on your profile` also hides the post ideas TikTok puts in a row above your own videos, like "Design a creative triangle banner" with a Create button (#767).
* With `Hide tips on your profile` on and no bio, the blank strip the Add bio prompt left between your name and the rest of your profile closes up too (#769).
* With `See-through bottom bar` on, square, 4:3, 4:5 and landscape videos and photos no longer sit too low. They keep the place they have over a solid bar, with `Fit the video to the screen` on too, and only move to the middle of the screen when `Collapse the bottom bar` puts the bar away (#771).
* Long messages no longer get cut off at the bottom of the screen on Android 12 and later. What doesn't fit in two lines comes up in a second message, and 31 Bulgarian, Indonesian, Russian and Thai ones are short enough to fit now.
* `Hide location labels` now takes away the place tag TikTok 48 puts beside a creator's name, and the one videos in the Nearby feed get. TikTok started sending those as a different kind of tag, so the switch missed them (#773).
* `Pages under the bar` works with the clear bar again. Profile, Inbox, Shop and Friends show behind the tabs now, where a solid white or black band used to cover them. The Inbox list reaches the bottom of the screen too (#776).

### Build

* **Tooling:** Updating TikTok now moves the build number in diagnostics and the bundle description even when the same line names TikTok Lite. The update also checks resource IDs against both builds and flags uncertain method changes for review.
* **Tooling:** a release's index step writes the README's other patch counts from `patches-list.json` too: the Browse link, and how many patches Simple mode picks for TikTok and how many wait for Expert mode. They were typed by hand and had drifted to 151, 158 and 141 against a 163-patch bundle.
* **Tooling:** dependency verification knows the Linux aapt2 jar and the kotlinx-coroutines-bom 1.8.0 pom, so the project builds on Linux. pbzin found both, and their hashes match the ones Google's Maven and Maven Central publish (#701, #702).
* **Tooling:** each unit test run empties its temporary folder first. The test JVMs left about 140 unpacked class files there every run, and once 145,000 had piled up, Morphe's settings plugin spent over fifteen minutes walking them before a build could even start.
* **Tooling:** the bundle is built with Morphe's patches plugin 2.3.1. It's the fix for building with Gradle's configuration cache on, which we sent upstream, and `:patches:jar` and `:patches:buildAndroid` now pass with `--configuration-cache`. It brings the same Android Gradle plugin and Kotlin as 2.3.0, so the bundle comes out the same.
* **Tooling:** `scripts/DexDiff.java` checks register types now. For each TikTok method the bundle changes, it lists every type problem the bundle added, since Android's verifier refuses the whole class over any one of them. It and the patch tests' `BridgeTypeFlow` keep booleans, bytes, shorts and chars apart the way the verifier does. On 48.2.3 it found two hooks that handed an int to code that wants a boolean, in Picture-in-picture's page select and in `Hide quick comment reactions`. Both are fixed. The page select answers come back as booleans now, and the reaction row gets hidden right after TikTok sets it, so TikTok's own value stays as it was.
* **Tooling:** with `Log diagnostics` on and `LIVE controls` patched, a LIVE battle logs the hidden Enigma scores TikTok sends with each side's scores, and each co-host window's own line on whether its hidden score may be revealed. It's numbers only, never who a supporter is, and nothing on screen changes. It's there to find out whether a hidden score arrives before the battle reveals it (#509).
* **Tooling:** `verify-all-patches.ps1 -Force -ProbePackage com.zhiliaoapp.musically.go` checks TikTok Lite properly now. It runs the patches that declare Lite, Dark mode included, instead of all of TikTok's, and skips the language pack check for a run without `Remove unused language packs`. Before, every Lite run failed on patches that never apply there (#48).
* **Tooling:** `verify-all-patches.ps1` names each patch that failed and the first line of its error again. The desktop patcher writes failures in a new shape, so the script had been printing "unknown patch" with an empty reason.
* **Tooling:** the retarget's view name pass maps a view that only a layout file names, by finding the same element in both builds' layouts. Before, those names stayed at the old build's ids, and six of them were wrong on 48.2.3.
* **Tooling:** the saved video mark, grid picker and seen video tests don't time out on a fresh test run anymore. The first database open in a test JVM unpacks Robolectric's native SQLite, which took 12 seconds on Windows, so those tests load it before any timed wait, and the saved video mark test runs its reads itself.
* **Tooling:** the device audit's catalog has entries for the five TikTok patches it was missing (`Fix notifications on OPPO, OnePlus and realme`, `Group likes per comment`, `Hide TikTok's sticker sets`, `Split activity list` and `Turn profiles and comment pictures on tablets`), and its two report checks look for TikTok 48.2.3. `run-audit.ps1 -Validate` no longer asks for an entry for TikTok Lite's `Dark mode`, which a TikTok audit can't run, and it knows the Hushfeed language setting.
* **Tooling:** the verification probe has three new actions. `fitdiag` shows where the fit reads TikTok's top tabs as ending, the room it holds back and its last six decisions. `playercache` lists the keys of the video on screen and how much of each file TikTok's player holds, and `playercopy` copies one of them out so its streams can be checked.
* **Tooling:** the view name anchor test takes `under:<type>[#n]`, which matches a view whose type or any of its parent classes is that type, and the Inbox list uses it. An `at:` anchor that breaks now warns that it counts places, so the name has to be read off the live screen first. That's how the Inbox list ended up on its top bar. Three feed anchors that moved on 48.2.3 and two stale name records are up to date.
* **Tooling:** Translators can edit a settings file in Weblate and bring it back as XLIFF. A local test with Russian kept every source key, placeholder and plural form intact.
* **Tooling:** Updating the TikTok target keeps older build notes intact. If a name still needs checking, its version label stays put.
* **Tooling:** The feed, LIVE and settings patches check which values TikTok still needs before reusing a register.
* **Tooling:** If a patch needs a register that TikTok's method doesn't have, the error now names the method and shows its register count.
* **Tooling:** Compressed settings text and release notes cut the extension from 11,196,968 to 7,641,948 bytes in local tests. The test bundle went from 11,168,191 to 10,630,732 bytes. The first Thai lookup took 5.32 ms in Robolectric. Hushfeed now reuses each language table (#441).
* **Tooling:** The extension no longer carries an unused account management screen or its translations.
* **Tooling:** The register check reads each DEX entry once per APK.
* **Tooling:** Resuming a release after a code change reruns the affected tests and device checks. A timed-out device lease stays in place until its holder checks it.
* **Tooling:** The app walk and audit share the list of buttons they leave alone. An audit stores each build once and can still open older reports.
* **Tooling:** Repeated patch checks reuse the same decoded APK without reading the whole file again for every lookup.
* **Tooling:** Device checks now look for the same TikTok build as the patches. Two report checks still expected the previous version.

## 0.88.0 (2026-12-12)

### Features

* New `Ask before Not interested, Unfollow and Block` switch on the Feed screen page. With it on, a short sheet asks if you're sure before Not interested or an unfollow goes through, and Cancel sends nothing. It covers Not interested in TikTok's share and long press menus, and the Following button in your Following list. It starts off and needs `Confirm feed interactions` patched (#639).
* New `Hide the Create a story page` switch on the Inbox page. When you swipe through stories full screen, TikTok can add a page after the last one asking you to post your own. With this on that page doesn't come. It takes effect after TikTok restarts (#449).
* `Show the LIVE itself, not its highlight` has a LIVE in the feed play what's on the stream right now. Some LIVEs play a highlight TikTok picked from earlier in the stream instead, with a label over it, until you open them. The switch starts off and sits under `Hide the summary on LIVE previews` in Hushfeed settings > Playback, with `LIVE controls` patched. Pausing Hushfeed brings the highlights back (#625).
* New `Hushfeed menu in a LIVE's share panel` switch on the Playback page, under `LIVE buttons in the long-press menu`. It adds a Hushfeed menu row to the panel a full-screen LIVE's share button opens. The row shows the small window's menu (stream quality, Record, Copy username and Share) right over the room, so you don't have to shrink the LIVE first. It starts off and needs `LIVE controls` patched (#554).
* Three new switches for comments and sharing (#622). `Hide the heart on comments` takes the heart and its number off each comment and reply, and `Hide the comment bar` takes the Add comment bar off the bottom of the comments. `Keep Repost` keeps Repost in the Share via row when `Hide sharing apps` is on, so only the apps go.
* `Search in Add to collection` puts a search field at the top of the Add to collection sheet. Type a word and the sheet shows the collections with that word in their name. It starts off and sits under Hushfeed settings > App, next to `Dark Favorites popup` (#623).
* `Send a spark instead` has `Keep a streak going` send TikTok's own spark, the one the streak button in a chat sends, in place of your message. It starts off and sits under the streak settings in Hushfeed settings > Inbox (#626).
* `Keep a streak going` has new options for people who keep streaks with several friends. `A different time for each chat` gives every chat its own random time inside the `Random time each day` window, so the messages don't all leave in the same minute. `A different message for each chat` picks one of the lines you put in `Message` for each chat every day, and `Add built-in messages` adds a few short emoji messages to pick from. They all start off, and messages still only go to the chats you picked (#637).
* `Hide the email prompt` takes the "Subscribe to get emails when people interact with your account" banner off the top of the Inbox for good. Its X only holds it off for a few days. The switch starts off and sits next to `Hide the group chat prompt` in Hushfeed settings > Inbox, with `Hide inbox items` patched (#641).
* New `Glass bar motion` switch on the Feed screen page, under `Light the glass rim`. With `Liquid glass look` on, the glass pill swells a little and lights up under your finger when you press and hold anywhere on it, and it squishes flatter while the feed scrolls, then springs back. It needs Android 13 or newer and starts off (#573).

### Changes

* Bundles from here on need Morphe Manager 2.11.0 or newer, or morphe-desktop 2.7.0 on a computer. Hushfeed is now built against Morphe patcher 2.9.0, the one those two ship, and older Managers won't load it.
* The video count that `Show how many videos a profile has` puts under the @username is bold now and a little bigger than the Following and Followers words. At their size it still read as small print (#519).
* Hushfeed moves to TikTok 48.2.1, and only that one. 48.1.3 isn't supported anymore. Get the 48.2.1 bundle or APK from APKMirror and patch it with your usual signing key so your login and settings come along.
* `Sign in without a passkey` now starts on. A passkey can't finish signing in to a patched TikTok, because password managers won't hand one to an app with another signature, so TikTok offers your password or a code from the start. You can turn it off in Hushfeed settings > App (#648).
* The `Liquid glass look` pill is much clearer now, so the video shows through it instead of a gray slab over dark videos and a whitish one over bright ones. The white glass over TikTok's light pages lets the page through too, and the borders on the pill and the tab lens are thinner and fainter. If you liked it denser, set `Glass opacity` to Frosted (#573).
* Searching the Hushfeed settings for "TikTok can see" now lists every switch with the red `TikTok can see this.` line under it, so you can find them all in one place. It works with the translated line too (#635).
* TikTok Lite gets `Double tap` in Hushfeed settings > Feed screen. Set it to Do nothing and a stray double tap won't like the video anymore (#631).
* TikTok Lite keeps Clear display on as you swipe to the next video, like TikTok does with `Keep Clear display across videos`. Turn that switch off in Hushfeed settings > Feed screen if you'd rather each video start with its buttons showing (#630).
* TikTok Lite can hide the Following and Friends tabs above the feed, and Explore, Create and the other bottom tabs, with `Filter feed tabs` and `Filter bottom tabs` in Hushfeed settings > Feed tabs. For You, Home and Me always stay, since Me is how you get to Hushfeed settings in Lite (#629).
* TikTok Lite's feed can drop the buttons on the right (profile, like, comments, favorites, share and the sound disc) and their counts, plus the video's description and the suggested search under it. They're the same switches TikTok uses in Hushfeed settings > Feed screen: `Hide buttons in the right column`, `Hide the caption` and `Hide the search bar below videos` (#628).
* `Hide the search bar on opened videos` is its own switch in Hushfeed settings > Feed screen now. It takes the search bar off the top of videos you open from a profile, search or your watch history. Before, it only showed up under `Hide the search button on the feed` and needed that one on as well (#456).
* `Hide read receipts` covers greeting cards now. Opening a card someone sent you in a chat told them you'd opened it even with the switch on, because TikTok reports that with a request of its own. The card still opens as usual on your side (#644).
* `UI scale` and `Enable voice comments` no longer go through every class of TikTok while patching. They read only the classes that can hold what they change. Measured on a PC patching 48.1.3, `UI scale` dropped from 3 to 9 seconds to about a tenth of a second, and `Enable voice comments` from 1.3 to 2.5 seconds to under 0.2. `Comment tools` finds TikTok's AB settings the same way now and takes about half a second instead of a full one. The run as a whole is only a few seconds shorter, since loading TikTok's half a million classes and writing the APK take most of it (#608).
* `Block popups` leaves the prompts for TikTok's ad-free plan alone, like the choice between ads and paying that accounts in the UK get. They don't join the checklist and can't be ticked off, since that choice is yours to make.
* The Licenses page under About now names [hxreborn's](https://github.com/hxreborn/hxreborn-tiktok-patches) and [kveld9's](https://codeberg.org/kveld9/kveld-morphe-patches) patch projects, which a few Hushfeed patches were adapted from. The NOTICE file lists them too.

### Bug Fixes

* Patching on a phone with a 32-bit processor in Morphe Manager no longer gets the theme colors wrong. Manager's own Java on those phones gives wrong answers for some math, so `Custom` accent colors could come out too dark or too bright, and a few other color and size numbers worked out while patching could drift. That math now runs a way that phone gets right. Credit to Hushfacebook, where the fix came from.
* `Open the Story when a creator is LIVE` works again on TikTok 48.1.3. A creator's Story hides behind their LIVE ring, and that build moved where TikTok keeps it, so a tap on the picture on their profile or their chat in the Inbox went straight to the LIVE. The first tap opens the Story again and the next one the LIVE (#636).
* When `Keep a streak going` can't get a message out, it keeps trying for most of the day. It used to try four times inside about an hour and then wait for tomorrow. Now each wait is longer than the last (15 minutes, then 30, then an hour, up to four hours), for six tries over almost eight hours, and a try never spills past midnight. The new `Missed messages` row under the streak settings lists every try that didn't go through, newest first, with the chat and the reason (#637).
* `Hide search rewards` now also reaches the points card under the search box ("Type 12 searches to get 864 points"). TikTok's search page can read whether the points feature is on your phone, and where its tasks show, from the storage TikTok keeps for its built-in web pages, and that went around the switch. With the switch on, that storage now reads as if the points feature was never downloaded. When TikTok checks for that feature at startup, it stores the same answer (#522).
* With `Watch LIVEs unseen` on, a LIVE you open from the LIVE row at the top of the Inbox could stay blank. The Inbox sometimes hands the room a player it started itself, and a room you're hidden in didn't take it. Now the Inbox opens a hidden LIVE the way a profile does, so it plays and the eye is there to tap. You're still kept off the viewer list (#620).
* `Play SDR instead of HDR` no longer turns some videos green and pink or blocky. 0.87.0 started asking the phone's video decoder for an SDR picture, and some phones (a Galaxy S23 Ultra, a vivo on Android 17) drew it wrong. The decoder is left alone again. HDR posts still play their normal version, and on Android 15 and later the screen still stays at normal brightness for them (#624, #633).
* `Play SDR instead of HDR` goes further for a Dolby Vision or HDR10+ post, which has no standard version to pick. On Android 13 and later, TikTok now draws the feed's and search's videos inside its own window while the switch is on, and Android turns an HDR picture into a standard one there before it reaches the screen. The brightness hold 0.87.0 added sat one layer above the one Android puts the video's frames on, so some phones (a Galaxy S22 on Android 16) still jumped to full brightness. Drawing videos this way can use a little more battery, and the switch now takes effect after TikTok restarts (#575).
* `Glass haptics` ticks once when you tap a tab. The tick plays each time the glass lens passes a tab, and a tap sends the lens sliding across every tab on the way, so a tap from Home to Profile buzzed two or three times. A lens sliding by itself now ticks once for the whole slide. Sliding it with your finger still ticks on each tab (#660).
* Holding Like, Comment or Share doesn't speed the video up anymore on accounts where it did. TikTok is testing a change on some accounts that lets its speed hold start on those buttons, so holding Like for the like panel, Comment for the emoji row or Share for the quick send row also played the video at the hold speed. With `Long-press controls` patched, that test reads as off and a hold on one of those buttons only opens its menu. `Hold speed on Comment` and `Hold speed on Share` still give those two the hold if you want it (#661).
* `Fit the video to the screen` leaves photo posts alone. With `Fill a tall screen` on, a photo post sat in the space TikTok sizes for videos and got stretched and zoomed along with them, and a feed spot that had just shown a video could hand its size to the photo after it. Photos and text posts now keep TikTok's own size, and videos are fitted as before (#624).
* Offline videos TikTok slips into For You play again with `Best quality for Offline videos` on. The feed asked for the lighter quality TikTok would have saved, which wasn't on the phone, so it showed only the cover. They worked from the Offline videos page all along (#627).
* With `Dark LIVE panels in dark mode` on, the prompt that offers to block keywords after you block someone in a LIVE is readable now. Its title, text, keyword chips and the line at the bottom were dark gray on the dark sheet (#362).
* `Share any comment` brings back the share button under comments on accounts where TikTok leaves it out, along with the send to chat row of a comment's long-press menu. Before, the switch only lifted the block on single comments, so those accounts had nothing to share with (#632).
* With `Floating bottom bar` on, your own profile no longer gets a band across the bar. The profile already runs on under the bar by itself, and the strip meant for pages that stop at the bar was painted over its grid anyway (#582).
* Turning `Pages under the bar` off in the settings and going back to TikTok puts the pages back right away. Before, a page stayed under the bar until something on screen moved (#582).
* With `Hide the bottom tab names` on, each tab icon now sits in the middle of the bar at every `Bottom bar height`, TikTok's own included. It stayed at the top, so the room the names had left an empty gap along the bar's bottom. The `Floating bottom bar` pill lines up with the icons where they're drawn now, so they sit in its middle too (#614, #643).
* A LIVE's small window keeps its Previous button at every size. Resizing the window could move Previous into the Hushfeed menu or drop it (#413).
* While Hushfeed records a LIVE in the small window, the window's menu button stays where it is. Stop is the menu's first row, and a phone that allows four buttons in the window shows Stop beside the menu too. Before, the button turned into Stop and the menu was out of reach until the recording ended (#413).
* After an arrow in a LIVE's small window, the next room's video is fitted again when its picture shows up, so a video that arrived late no longer sits cut off in a corner. If the next room's picture never shows, the black cover over the last room comes down after 6 seconds instead of staying. The window is backed in black only while an arrow moves it, so its edges stay see-through when you resize it (#413).
* With an earlier recording still waiting to be saved, its Retry or delete list could open inside a LIVE's small window, too small to use, and Record kept refusing to start. The list now waits until TikTok is full screen again (#413).
* `Open TikTok on` Following works again when TikTok had been closed in the background. Android hands a restarted TikTok the tab it was on before, and Hushfeed went along with that, so a phone that's short on memory mostly opened on For You (#622).
* `Hide TikTok Shop` now hides For You videos that sell a Shop product, the ones with a product card showing the price, how many sold and a coupon to claim. The switch only knew Shop ads and selling LIVEs, and the card isn't one of the shop buttons under a caption, so those videos stayed (#642).
* On a tablet, `Glass lens on the current tab` without `Floating bottom bar` stays over the tabs on Inbox, Profile and TikTok's other pages. TikTok keeps the tabs in a group in the middle of the bar there, and with `Slide across the tabs` a finger could drag the lens out into the empty sides, over no tab (#567).

### Build

* **Tooling:** `scripts/patch-for-device.ps1` and `scripts/verify-all-patches.ps1` start the desktop patcher with a 2.5 GB heap of its own. Without one Java sized its heap from the PC's memory and could die at startup when the page file was full. A `-Xmx` in `JDK_JAVA_OPTIONS` still wins.
* **Tooling:** the patch list generator's classpath is made with `configurations.create`, since Gradle 10 drops the `by configurations.creating` form.
* Kveld's patches moved from GitHub to Codeberg, so the README credit and the notes at the top of the files adapted from them link its new home. Coming from Kveld in the README now describes Kveld's TikTok patches as they are today.
* The release walk opens each settings page from the settings home, scrolls it to its end and comes back, the way the new settings look works. It also finds TikTok 48.1.3's search button, which has no label, and gets past TikTok's precise location prompt at launch through Open settings, so nothing on the account gets turned on.
* The build runs on Gradle 9.9.4, the newest release. Everything from 9.9.2 on fixes the four Gradle security advisories published on November 19. The wrapper jar and the distribution checksum match what services.gradle.org publishes.
* Bouncy Castle moves to 1.87 and androidx.annotation to 1.11.0, the newest release of each. Both are only used to build, sign and test the bundle, so nothing that goes into TikTok changes.
* The bundle is built with Morphe's patches plugin 2.3.0, which brings the Android Gradle plugin 9.5.3 and Kotlin 2.4.21. It now comes from the Gradle Plugin Portal under its new `software.morphe` name, and its checksums match the ones the Portal publishes. The build no longer has to hold Kotlin back, and Netty drops out of the build entirely, so its pin went too. The plugin also adds a list of the bundle's patch classes to it, and two builds of the same commit still come out byte for byte the same.
* The shared extension library and the TikTok stubs now compile against the Android 17 SDK (API 37), the same one the plugin uses for the extension itself. They were still on API 35 and 34 from the project template.

## 0.87.0 (2026-12-05)

### Changes

* Hushfeed moves to TikTok 48.1.3, and only that one. 48.0.4 isn't supported anymore. Get the 48.1.3 bundle or APK from APKMirror and patch it with your usual signing key so your login and settings come along.
* `Block location` also covers the IPv6 check TikTok 48.1.3 added, which asks location-v6.tiktokv.com where you are straight from your connection. With the switch on it goes to your phone itself, like TikTok's other location lookup (#379).
* The Feature Gate Lab's `AI Self` preset is gone. TikTok 48.1.3 doesn't read the switches it turned on anymore.
* Likes you keep on the phone with Ghost mode's `Keep likes on this phone` now show on your own Liked videos tab, newest first at the top, ahead of the likes TikTok has. They're only on this phone. TikTok still never gets them as likes, and unliking one takes it off the tab the next time the tab loads (#615).
* The settings have a new look, the same one the other Hush packages use. Categories sit on cards in five groups (Privacy, Content, Media and storage, Look and App), each with a colored icon, and a category opens as a page of its own. Chips along its top hop to the next page, and `Reset to defaults` at the end puts the page back, with Undo. Switches are pills that turn green when on. `Show all settings as a list` still gives you one long list, and `Show categories as a grid` brings the cards back.
* A green `Tap to apply changes` button now shows while a change waits for TikTok to restart, in the settings and in the Feature Gate Lab.
* A card at the top of the settings, `About your TikTok account`, explains that TikTok's terms don't allow changed apps like Hushfeed and that nobody has reported an account banned for using it so far. It stays until you tap `Got it`, and the row of the same name at the end of About Hushfeed shows it again. Switches TikTok can see carry a red ! and a line saying so: Ghost mode and the switches under it (keeping likes on the phone aside), `Hide read receipts`, `Keep videos out of Watch history`, `Stop analytics and tracking`, SIM and region spoof and a new device identity. Their patch descriptions say it too.
* The bottom of the settings gets `Export settings`, `Import settings` and `If your account gets suspended`, which opens in place with TikTok's appeal steps and a link to its help page for banned accounts. Pause Hushfeed and Diagnostics moved to `Pause and diagnostics`, and the theme, Animated text and language rows to `Colors and language`. The bar at the top keeps just the back arrow now. The status card on the main page still says whether Hushfeed is on or paused.
* On a settings page, a switch's description sits behind a small ? beside its name. Tap the ? to read it. With TalkBack on, descriptions stay in the row.
* `Keep playing in the background` works in TikTok Lite now. Turn it on in Hushfeed settings > Playback and restart Lite, and the video you're watching keeps playing after you leave Lite or turn the screen off. A notification lets you pause it, play it again or close it, and it goes away when you open Lite again. Lite's long-press menu has no background play row, so that switch stays TikTok only (#611).
* New `Hushfeed menu in the small window` switch on the Playback page, right under `Keep watching in a small window`. A video's small window gets a button that opens a Hushfeed menu while the video keeps playing there: Save video, Copy username, Share and Previous. Save video saves the way Hushfeed's download button does, at the quality your Downloads settings pick, and Share sends the post's link with `Clean up shared links` applied. On phones the button takes Previous's place, so Previous moves into the menu. The narrow window a video gets by default only has room for two buttons, so there it shows the menu button and play or pause, and Next video moves into the menu as well. That window no longer turns sideways when you tap it. The menu opens above or below the small window, wherever there's more room, and moves with it, so the window never sits over a row. Each row works on the video playing in the window when you tap it, even if the window moved on after the menu opened. It starts off (#413).
* New `Hide Find your contacts` switch on the Inbox page, under Rows. It takes the Contacts row with its Find button out of the Inbox. Your phone's contacts permission stays as it is, and the switch starts off (#578).
* New `Swipe alerts away sideways` switch on the Inbox page, under Controls. With it on, a banner TikTok slides in over the app, like someone sending you new messages, goes away with a swipe left or right. Swiping it up and tapping it work as before. It starts off (#577).
* New `Hide the quick comment bar` switch on the Feed screen page, after the repost chip one. It takes out the Comment bar with one-tap emoji TikTok puts under some videos, like your friends' posts, and the comment button on the right still opens the comments. It starts off and needs a restart (#576).
* The comment filter button moves out of the translate button's way on accounts where TikTok puts it in the row with the comment count. In 0.86.0 it still sat on top of translate there (#558).
* `Hide surveys` also takes away the Interested and Not interested buttons TikTok puts under some videos to learn what you like, and the Follow and Not interested pair some videos get in the same spot (#439).
* With `Remember expanded comments` on, the comments open at full height from their first frame, and their top stops just below the status bar, where stretching them by hand stops it. Before, they showed at TikTok's usual height for about a second and then grew (#558).
* The video stays full size behind comments you've stretched to full height, and behind comments that open stretched with `Remember expanded comments`. It used to shrink into a tiny box in the strip under the status bar (#556).
* New `Hide Not interested` switch on the Share sheet page. It takes Not interested out of the share sheet, so a stray press while you're reaching for Save can't change your For You feed. It starts off (#580).
* With `Keep captions in Clear display` on, the kept caption no longer sits on top of the comments when you open them with a gesture in Clear display, like a double tap set to open comments. It comes back once they close (#456).
* With `Swipe left` set to open comments or save to a collection, a left swipe on the Following tab does that instead of switching to For You. Photo posts still swipe through their photos first. In Clear display the collections popup now opens where it does with the buttons showing, beside Favorites, instead of lower down (#445).
* New `Light the glass rim` switch on the Feed screen page, under the glass bar rows. With `Liquid glass look` on, the glass pill's edge is lit from the top left, so it shines on the curve facing the light, fades where the edge turns away and catches a little back on the far side, instead of the plain bright line along the top. The light adds to the video under it rather than covering it. It needs Android 13 or newer, starts off and doesn't need a restart (#573).
* `Account facts` shows the account's user ID on a line of its own, right above the SecUID, and `Hide lines in Account facts` can leave it off. TikTok 48.0.4 stopped sending the gifter level with the profile, so it said Unknown on every account. It now comes from the account's videos behind the sheet when the profile lacks it, and shows on its own without the points (#581).
* New `See-through lock prompt` switch on the Playback page, under the hold speed rows. The prompt TikTok shows while you hold a video with the pull-down lock on was a pale white box over the video. With the switch on it's drawn like the `Floating bottom bar`, a dark see-through pill with the same thin edge, and it still turns white once letting go locks. It starts off and doesn't need a restart (#587).
* `Comments beside the video` has two new rows under it on the App page. `Comment panel side` puts the comments on the right or the left instead of where TikTok puts them, and the comments and the video's buttons still read the right way round. The tab bar and the seek bar stay under the video on either side, so they don't cover the comment box. `Comment panel width` sets how much of the window the comments take, from 35 to 65 percent, or 0 for TikTok's own width. Both only apply while the comments are beside the video, grey out while it's off, and need a restart (#589).
* `Play SDR instead of HDR` now also covers videos TikTok streams adaptively. Those carry their HDR version in a separate stream list the switch didn't touch, so the screen could still jump to full brightness on them (#575).
* `Play SDR instead of HDR` now also works on HDR videos that don't say they're HDR, like a Dolby Vision or HDR10+ post. TikTok's video decoder is asked for an SDR picture, and on Android 15 and later the video is kept at normal brightness, so the screen doesn't jump to full brightness for those either (#575).
* `Best quality for Offline videos` now works on videos TikTok streams adaptively, which is most of them. Those were still saved in the lighter quality TikTok picks, so offline videos stayed blurry with the switch on (#563). It also works when TikTok's offline list sends a video in just one quality, which it did for every save in the report. Hushfeed then reads that post's own list of qualities, with the same plain read TikTok uses to open a shared post, one post at a time, and saves the sharpest. `Prefer H.264 video` now counts for offline saves too, even for a video saved again right after you flip it. With `Log diagnostics` on, each offline save now lists every quality TikTok sent for that video and both of its play addresses, with the video named by a short code, and says which quality and codec it saved, how many it chose from and how many of the post's own were H.264.
* On Android 14 and later, a LIVE recording with the `Screen` source asks Android for the entire screen straight away, so its choice between a single app and the entire screen doesn't come up. Android still asks you to allow the recording each time (#529).
* A LIVE you watch with `Watch LIVEs unseen` gets three dots at the end of the host's pill, in builds patched with `LIVE controls`. They open the same Hushfeed menu as the small window's button (stream quality, Record, Copy username and Share) right over the room, without entering it. Tapping the host's name still opens their profile page, since TikTok's own profile box loads through its LIVE server with your account and would give you away (#554).
* With `Watch LIVEs unseen` on, how long the host has been live and how many people are watching now follow the room a LIVE's small window moves to. After a couple of taps on the window's arrows they showed the room before, and then went away (#554).
* A hold on the save button with `Hold TikTok's save button to download` on no longer speeds the video up while it saves. That happened when you were signed out, or when you pressed beside the icon on accounts where TikTok only counts the icon and its count (#499).
* `Hide already seen videos` now also hides watched videos among the first ones TikTok shows as it opens. TikTok brings those back from what it kept last time, and they were checked before your watch record had been read (#585).
* Exported diagnostics get a `[WHAT TIKTOK ANSWERED]` section. It says whether TikTok accepted or refused your last follow and your last like, with the code it gave and whether Hushfeed was on or paused at the time, and counts them since TikTok started. With `Log diagnostics` on it also says whether TikTok's own profile of that account still showed the follow a few seconds later, so a follow TikTok takes back afterwards shows up as one (#579).
* That section also covers signing in. It names the last sign-in step TikTok turned down, like a code it won't send, with TikTok's error code and the reason it gave, and says when TikTok asked for a puzzle. Nothing from a sign-in TikTok accepted goes in it (#455).
* New `Country code letters` picker on the Feed screen page, under the flag rows. With `Three letters` picked, a country's code shows the way ISO 3166 writes it in three letters, like USA, PNG or NZL, by the creator's name, by a commenter's time and in Account facts. `Keep two letters for` lists the countries that stay at two, like FJ for Fiji. It starts on two letters (#592).
* New `Accent color` picker on the App page, under Appearance, in builds patched with `Accent color`. It switches TikTok's buttons and red text, the follow plus and the unread dots and counts (the Inbox badge on the bottom bar too) between TikTok's red, blue, green, purple, orange and teal without patching again, and `As patched` keeps the color picked while patching. A new pick needs a restart (#591).
* `Accent color` on the App page gets a Custom choice at the end of its list. Type any color code, or move the Hue and Brightness sliders, and a swatch shows the color before you save it. TikTok can only show colors the patch put in, so a typed color lands on the closest of 75 shades the patch now adds, and the editor tells you which one. A new `Lynx text color` row right under it does the same for the red words on Lynx pages, like the suggested searches, and that one takes your color exactly. Both need a restart (#591).
* New `Like color` and `Save color` rows under `Lynx text color`. They change the heart on a video you liked and the bookmark on one you saved to Favorites, their animations too, without patching again. `Save color` can also go back to TikTok's yellow, and a color code you type shows exactly. Both need a restart (#591).
* `Sanitize sharing links` works in TikTok Lite. Links you share or copy there come out as the full link with the tracking taken off, instead of the short link Lite makes, and `Swap the website in shared links` works there too. Its rows are on the Privacy page, under Links. With `Clean up shared links` off, Lite makes its usual short link (#588).
* Profile grids in TikTok Lite get the grid rows of `Always show publish date` on the Feed screen page: `Show dates on profile grids`, `Write grid dates the way TikTok does`, `Where the date goes on grids`, `Show video length on profile grids` and `Hide view counts on profile grids`. Hiding the counts takes Lite's play icon away too. The corner, gap and sort rows stay TikTok only, since Lite builds its grids its own way (#588).
* `Downloads` works in TikTok Lite. Lite's own save shows up on videos whose creator turned downloads off. With `Remove watermark` on, every way Lite saves a video gives the copy without TikTok's watermark and without the end card Lite adds after the video. That covers Save video in the share sheet, the download button on Lite's own pages and sharing a video to another app, even for posts that loaded before you turned the switch on. Photo posts save as before. That switch is the only one on Lite's Downloads page, since Lite keeps its own folders and file names (#588).
* TikTok Lite gets a way into Hushfeed settings from inside the app. The menu button at the top of your profile, which usually went straight to Settings and privacy, now opens a short menu with Hushfeed first and Settings and privacy under it. Pressing and holding the app's icon still works too. `Hide the Hushfeed row` leaves it there, since no long press in Lite opens the settings (#604).
* `Enable voice comments` and its `Allow voice comments` row no longer say they haven't been tried. A voice comment posted with it played for someone else, signed out and with the switch off.
* New `LIVE time and viewers in the small window` switch on the Playback page, under `Keep watching in a small window`. A LIVE in the small window keeps how long it has been on and how many people are watching beside its video, with Ghost mode off too. The small window only keeps the video, so TikTok's own count went with the rest. It starts off and doesn't need a restart (#554).
* New `Share in a LIVE's small window` switch on the Playback page, with the LIVE rows. It needs `Keep watching in a small window` on, and its rows stay grayed out until that one is. Settings search grays them out too and says to turn that switch on first, the way the Playback page does, and tapping one still takes you there. The small window a LIVE goes into gets a button that opens a Hushfeed menu while the LIVE keeps playing there, so you don't have to go back to full screen for it. One tap in the menu picks the stream quality, records or stops, copies the host's username, shares the LIVE's link or sets the recording quality. `The small window's button opens` can make it open your phone's share sheet instead, which has Record too on Android 14 and later. The button takes Record's place between the arrows, and a recording's Stop keeps its spot. In a window too narrow for three buttons, it shows the button and the next arrow, Previous LIVE moves into the menu, and the window stays upright when you tap it, with those same two buttons. The menu opens above or below the small window, wherever there's more room, so the window never covers a row. A stream on Auto shows an Auto row with the check mark. Nothing goes to TikTok, so it works with Ghost mode on. A quality you pick there says Switched only once the stream really plays it. If the stream stays where it was, the toast names the quality it stayed at, and only a quality it switched to is kept for `Keep the LIVE quality after TikTok restarts`. Changing `The small window's button opens` while the window is up changes its button right away. It starts off (#554, #413).
* New `Save all saved stickers` row on the Downloads page, under `Save box for chat stickers`. One tap saves every sticker on your Saved stickers page to the sticker folder, with a count while it runs. Moving ones come out in the format `Animated sticker format` picks, and stickers it saved before that are still in the folder are skipped. The new `Save stickers as you save them` switch under it saves each sticker you add to Saved, whether from a comment, a chat or the sticker panel, a few seconds after the add goes through. It starts off (#597).
* `Save stickers as you save them` also catches a sticker you save from a comment once TikTok has its chat features loaded. Those adds went around the switch before. With `Log diagnostics` on, the report lists each request TikTok sends about stickers, emoji or favorites by its path alone, along with the code that sent it (#597).
* New `Date range` row on the Privacy page, first under Clean up your account. Pick Everything, `Older than a date`, `Newer than a date` or `Between two dates` on your phone's calendar, and Remove all reposts, Remove all likes, Clear Favorites and Remove all comments only take what falls in it. Reposts and comments go by when you made them. Likes and Favorites go by the video's post date, since TikTok's lists don't say when you liked or saved a video. The countdown says which dates it's taking, and anything TikTok lists without a date stays and gets counted at the end. Everything is the default and works as before (#598).
* The `IMAGE LOADS` part of the diagnostic report no longer counts a picture TikTok stopped waiting for as a failed one. Those get their own line with how long they ran, so a picture you scrolled past reads apart from one stuck on a server that never answered. Real failures say how long they took too (#415).
* With `Log diagnostics` on, the `IMAGE LOADS` part of the report also follows TikTok's image loader down to the server. It starts by saying which of TikTok's two ways of fetching pictures carried them, its media loader or its regular network stack, and how many requests the media loader never answered. For pictures the media loader took, it says which server address each one went to and where that address came from, like your phone's DNS or a list the feed sent. It also says whether TikTok's route config moved a picture server somewhere else, how long a failed picture spent looking up and connecting, and what the loader said about it. Addresses show as letters, never the numbers themselves (#415).
* With `Local edits on other profiles` on, tapping the profile picture of someone you picked one for opens your picture full size, not the one they set (#599).
* The profile picture you pick for someone also shows on their Inbox row, at the top of your chat with them and beside their messages there. Group chats keep their own picture (#599).
* `Edit on this phone` has two new fields, `Display name` and `Username`. What you type shows instead of their name and @username on their profile, in its top bar, on their Inbox row and over your chat with them. Only your phone shows it. Mentions, shares, a copied @username or link and searches still use their real name and @username, and their verified badge stays where it is. Leave a field empty, or clear it, and TikTok's own shows again right away. `Pause Hushfeed` shows TikTok's too (#599).
* `Edit on this phone` moved into the share sheet of someone else's profile, next to `Copy username` and `Account country`, in builds patched with `Copy bio and IDs`. It's off the profile page to start with. If you liked it there, the new `Edit button on profiles` switch under `Local edits on other profiles` puts it back under the @username (#599).
* After `Save` or `Use TikTok's` in `Edit on this phone`, the follower, following and likes counts on the open profile change right away, like the name and @username already did. A cover is the exception. A new one for a profile that had no banner when you opened it, or one taken off with `Use TikTok's`, changes on the next open, and only then does the toast ask you to open the profile again (#600).
* `Lift text length limits` also lifts the hashtag cap TikTok's app puts on captions on some accounts, where it stops you at 5. With it on, a # typed past the cap stays and pasted hashtags aren't stripped. The app also stops holding the post back before it's sent, so your caption goes out as you wrote it. TikTok's servers can still turn down a post with too many hashtags (#593).
* Patching with `Remove unused language packs` left on `all` is quicker. Keeping every language empties nothing, so the patch now checks the language files by name and no longer unpacks and reads all 207 of them, which took about 7 seconds of the patch (#608).
* `Animated text` can color TikTok's own text too, with two new switches right under it that start off. `Animated comments` moves its colors along the words of comments, and `Animated counts` does the same for the counts under a video's buttons and the view counts on profile grids (#606).
* `Hide Popular LIVE on the search page` is a new switch right under `Hide suggestions on the search page`, and it starts off. It turns off the Popular LIVE list TikTok's search page shows before you type, the accounts that are live right now. Your search history and the suggestions switch work as before. With `Log diagnostics` on, the export lists the sections the search page asked for and each one the switch turned off (#610).
* The count `Show how many videos a profile has` adds under the @username is now as big as the Following, Followers and Likes words below it, so it's easier to read. When the follow status or the join date shows too, the count gets a line of its own, so the profile picture never cuts it off (#519).
* `Hide suggested accounts` also hides the Trending creators grid TikTok puts on an empty Following tab. With it on, that tab just shows TikTok's plain empty message (#449).

### Bug Fixes

* With `Swipe left` set to open comments or save to a collection, a sideways drag on the stories at the top of Following now just scrolls them. Dragging on past the last story used to open the comments or the collections popup (#445).
* `Sort pinned videos with the rest` now works with `Original order` too. It used to do nothing there, so pinned videos stayed at the top. They now go where TikTok's own order puts them, by date (newest or oldest first) or by views, worked out from the videos after them (#449).
* Blocking a creator with Hushfeed's block button, or with Block in the share sheet over the playing video, now takes the feed on to the next video once TikTok confirms it. Their other videos already loaded in the feed go too, the way TikTok's own block clears them (#449).
* New `Hide Thoughts in the Inbox` switch on the Inbox page. The Thoughts circles in the stories tray at the top of the Inbox go, note bubbles and all, and the circles after them close the gap. `Hide Thoughts on profiles` still covers the bubble above a profile picture (#449).
* New `Story ring color` pick on the Inbox page. It colors the ring around stories you haven't watched yet with TikTok red, blue, green, purple, orange or teal, and rings around stories you've seen stay gray. It shows after TikTok restarts (#449).
* Two new picks on the Inbox page for the stories trays at the top of the Inbox and the Following feed. `Stories tray shows` keeps only the stories or only the LIVEs in them, and your own circle always stays. `Story circle size` makes the circles small or large while the names under them keep their size (#449).
* TikTok's puzzle check could keep coming back while Hushfeed was on, even with `Hide CAPTCHA popups` off. TikTok serves the puzzle's page from three places, and `Protect external pages in TikTok's browser` only knew one of them, so on the other two the solved puzzle never got its answer back to TikTok. It now knows all three. The puzzle's requests and TikTok's security checks also go out with the phone's own region and SIM while `Match region fields in requests` or `Override SIM details` is on, and `Block motion sensors` lets the puzzle read the motion sensors while it's open. With `Log diagnostics` on, the log and the exported diagnostics say what Hushfeed let through or changed for the puzzle (#612).
* A display name you set for someone in `Edit on this phone` now shows in the big name at the top of their profile and in the top bar when you scroll down. A cover you pick for them shows as their banner too, even when they never set one. Both kept TikTok's own on 48.0.4, which draws other people's profiles its own way. With `Log diagnostics` on, the log says when either one is shown (#599, #600).
* Download as video on a photo post (Share, then Download) saves a video without TikTok's logo, the creator's handle or the end card while `Remove watermark` is on. Hushfeed makes it from the post's photos and sound, the way `Save photo posts as a video` does, unless `Download original photos` is on. TikTok's own render also said the download failed even though the video was saved, since it looked for its copy in DCIM/Camera instead of your video folder. It now looks in the right place, so it says it's saved (#605).
* With `Hide stories from accounts you don't follow` on, those stories stay out of the full-screen story viewer too, so swiping from one story to the next skips them. The stories row on the Following tab hides them as well. Before, only their circles left the Inbox tray (#449).
* `SIM spoof` now works on a phone with no SIM card. TikTok only read the SIM country and carrier once the phone said a SIM was ready, so without one it skipped them and went by your connection's region (#607).
* On a tablet, the glass bar's pill now leaves the same small gap at its sides a phone gets. In 0.86.0 it kept 5% of the screen's width clear on each side, which is a wide empty strip on a tablet in landscape (#567).
* With `Bottom bar height` on Short or Shorter and `Hide the bottom tab names` on, the tab icons keep TikTok's full size again. They used to shrink toward the top as if the names were still under them, which left an empty strip at the bottom of the bar. Turning the names back on shrinks the icons again right away, so each name still fits (#614).
* The `Settings` patch description now says where Hushfeed settings are in TikTok Lite. It used to send Lite users to Settings and privacy and the For You hold, which Lite doesn't have (#604).
* Patching in Morphe Manager 2.10.0 no longer stops at `Show the progress bar` with "Index 0 out of bounds for length 0". That Manager's patcher refused how the patch jumped back to TikTok's own check, and the jump is now written in a form it takes (#603).
* `See-through bottom bar` no longer stops working partway through a session. One video laid out its own way, with its caption pushed under the tabs, used to put the room under every video back until TikTok was restarted or repatched. Now that video keeps the room and the next one goes back under the clear bar. It only stays off for good when three videos in a row do it. (#582)
* With `LIVE profile card background` on black or dark gray, the card's white boxes and round buttons no longer sit on it as pale patches, and its dark icons don't vanish. Each gray box now sits a shade lighter than the card with its text in the card's text color, and a one-color icon takes the text color too. Picking white over TikTok's dark card works the same way in reverse (#581).
* `AMOLED dark theme` is now picked in Morphe Manager's simple mode. Its `AMOLED dark mode` switch in App starts off, so dark mode keeps TikTok's own grays until you turn it on and restart TikTok. If you had it on before this update, it stays on (#521).
* New `Search in the bottom bar` switch in Feed tabs. It adds a Search tab after your last bottom tab that opens TikTok's search, and Home, Friends, Inbox and Profile stay where they are. It starts off, and `Search instead of Home` takes its place while that one's on (#558).
* With no name set on your profile, TikTok's newer profile header shows the `Local verified badge` check and your `Badge picture` again. On the older header, picking or removing a badge picture shows up when you go back to your profile, without a restart (#549).
* A cover you pick for someone else with `Local edits on other profiles` now shows as the banner across the top of their profile, even if they never set one, and `Profile background` doesn't need to be on for it. `Save whole profile` also saves the banner an account set, next to its cover. `Account facts` gets a `Profile banner` link, and turning off `Profile cover` in its list hides both (#549).
* `Hide read receipts` now holds back the read mark newer TikTok builds send through their own chat layer when you open a chat, and the one they send for several chats at once. On 48.0.4 those went out anyway, so people still saw "Seen" (#595).
* `Keep unsent messages` no longer lets an unsend through when TikTok was started in the background for a DM and couldn't say yet who's signed in. It now asks TikTok's chat service, which always knows whose chats it's syncing, so a message unsent while TikTok was closed should stay in the chat (#596).
* `Show where a video was posted` now puts the country beside the creator's name in the story viewer too, as a flag when `Show the country as a flag` is on. Each story gets its own country, photo stories included (#572).
* New `Show likes on stories` switch under Playback puts the like count under the like button on someone else's story. TikTok usually sends someone else's story without its count, so Hushfeed then asks once for that story's post, the same plain read TikTok opens a shared post with. It isn't the request TikTok reports a story view with. Your own like adds to it. Off by default (#586).
* New `Enable creator playlists` patch with an `Allow playlists` switch under App > Profile. It shows TikTok's own playlist option on accounts TikTok hasn't offered it to yet, so you can make playlists of your videos from your profile, the post page or a video's menu. TikTok's servers may still refuse to save one. Off by default (#593).
* New `Activity status log` patch with a `Keep an activity log` switch under Inbox. It keeps the times TikTok showed people in your inbox as active, on this phone only, and `Show the activity log` lists them, newest first. TikTok only sends this for people who share their activity status with you. Off by default (#594).
* Diagnostics no longer call every follow TikTok accepted a failed request. TikTok 48.0.4 keeps the HTTP status somewhere new, so follows came out as `response_not_success`, and likes, LIVE comments and LIVE likes had no status at all (#579).
* `Show exact LIVE battle scores` now turns TikTok's cap off where a battle's rule first comes in from the server, before anything reads it. The supporters list takes the rule from there too, so it can show whole numbers where it said 1M+ (#552).
* `Play original audio` now also covers videos that carry their dubs as extra sound tracks inside the video itself. TikTok switched to the track in your app language as the video started, so the dub came back even with the switch on. Now it switches to the video's own language instead. With `Log diagnostics` on, the report gets a line for the video on screen, three seconds after it comes on, naming it by a short code and its length and saying which language its captions call the original. A line that says no original language yet gets a second look at 15 seconds. If another page opened after the video came on (a drama opened from a link, say), that second line calls it the video shown before another page opened, since it may not be on screen anymore. Some mini dramas come from TikTok's servers already dubbed into your app language, as the only sound in the file, so there's nothing on the phone to switch back to. For those the switch now also turns off TikTok's own auto dubbing preference, the way TikTok's toggle does, and turns it back on when you turn the switch off. If you'd turned it off yourself before, it stays off (#463).
* After a tap on an arrow in a LIVE's small window, the next room's video plays there. The last room's picture used to stay frozen in the window and could still show in full screen, and a window Android had turned sideways for an upright LIVE now stands up again. When the next room has sent no moving picture a second and a half after the tap, the window goes black and says "No picture from this LIVE yet" until its video starts, instead of holding the last room's frame. That second and a half counts from the tap, so a phone busy loading the next room no longer stretches it to five seconds or more, and the black cover sits above the video, where the last room's frame used to show through it (#554).
* With `Hold TikTok's save button to download` on, holding the Like button no longer likes the video when you let go. TikTok's own long press on Like does nothing while the switch is on (#499).
* `Hide search rewards` also hides the coin pendant over Shop's search results. TikTok's shopping part builds it from its own settings, so it went around the switch. With `Log diagnostics` on too, the exported report gets a `[SEARCH PAGE]` section that lists each view the search pages build by its class, its resource name and the template it loads, never what it says, and whether the switch removed it. It covers TikTok's own search page and its results, which open inside the app's main window, along with anything over them that looks like a reward. That way a points card that never shows on our account can be named from yours (#522).
* `Hide search rewards` now also turns off the search page's own rewards switches, like the points banner and its popup, which TikTok's downloaded search page asks the app for. Search result cards that ask for one get it off too. Two of them only make the rewards gentler or let you close the banner, so those stay as TikTok sent them. With `Log diagnostics` on, the log names each switch it answered (#522).
* With `Watch LIVEs unseen` on, the host's pill and its three dots also show in LIVEs that arrive without the host's details, like the one the LIVE button on For You opens and the next one up in the LIVE feed. Hushfeed now finds the host in what the room was opened with, and the pill turns up as soon as it's there. `Share` in that menu keeps the LIVE full screen behind your phone's share sheet instead of shrinking it into the small window. After an arrow in the small window, the next LIVE's video fills the window once its page settles, where only a strip at the bottom used to show it, and `Auto` stays in the stream quality list after you pick another quality (#554).
* With `Watch LIVEs unseen` on, a LIVE opened from the LIVE icon at the top of For You while TikTok's Discover LIVE tray is open shows the host's pill too. Hushfeed now reads the host from the list of LIVEs the room was opened from. After an arrow in a LIVE's small window, a next room's video that TikTok lays out too low moves up into the middle of the window, and the window stays black behind it where your home screen used to show through the top. Tapping Expand after an arrow no longer leaves the first room's frozen picture over the room you moved to, which took a Back to clear (#554).
* On TikTok Lite, the count ranges (views, likes, comments, favorites, shares), `Maximum views per like` and `Maximum views per comment` work now. Lite keeps a video's counts in a different shape, so setting any of them made the feed filter fail and let the whole list through unfiltered (#588).
* A profile grid you have open now follows `Show dates on profile grids`, `Show video length on profile grids`, `Hide view counts on profile grids` and the other grid rows as you change them, in TikTok and TikTok Lite. Turning one off used to leave the grid as it was until you restarted the app (#588).
* With `Automatic clear display` on, the notification bubble TikTok shows as it opens sits over the Inbox tab's spot again, the way it does without Clear display. Clear display put the bottom bar away before TikTok had laid it out, so the bubble had nothing to point at and landed at the far left of the screen (#456).
* On a tablet, `Floating bottom bar` draws its pill behind TikTok's centered group of tabs on Inbox, Profile and the other pages outside the feed, so Home and Profile show again and the lens sits on the tab you picked. The pill used to stretch across the whole bar and spread the tabs into the empty space TikTok keeps at the sides, where they got cut off. When you switch between the feed and those pages, the lens now slides over from where it was instead of jumping in from the side (#567).
* New `Schedule posts` switch under App > Posting, next to `Always upload in HD`. It's off to start. Turn it on and the post page shows TikTok's own Schedule option, so you can pick a date and time for a post even if TikTok hasn't offered it to your account. TikTok's servers still decide whether a scheduled post goes up (#364).
* New `Open shared links privately` switch under Ghost mode on the Privacy page. It's off to start. With it on, a TikTok link you open from another app loses the parts that say who shared it and the share tracking before TikTok reads it, so TikTok isn't told whose share you opened and the video opens without the shared by line. A short link like vm.tiktok.com or vt.tiktok.com is opened on the phone first, once, without your account, and TikTok gets the full link. If that doesn't work, TikTok opens it the usual way and a toast says so (#613).
* With `Watch LIVEs unseen` on, tapping the host's picture and name at the top of a LIVE opens a card for the host instead of going straight to their profile. It shows their picture, name, @username and follower count when the room has one, with `Open profile` and `Copy username` buttons. The card is Hushfeed's own, drawn from what the room already loaded, so TikTok's LIVE server isn't asked and isn't told you're there (#554).
* `Keep a paused video paused` now also keeps the video paused when you open a picture from the comments and come back. TikTok started it again as the comments came back, through its player's own resume rather than the play the switch was watching. A video you left playing still plays, and a tap on the video plays it as usual (#616).
* New `Count my likes and follows` switch on the Feed screen page, under the confirm switches. After each like or follow you send, a short note says how many you've sent in the last 24 hours. Unlikes and unfollows don't count, and the count stays on your phone. `Daily like limit` and `Daily follow limit` let you pick a number for yourself, from 100 up to 1000. The note tells you when you're close to it and when you've reached it, and the like or follow still goes through. They're your own reminders, not TikTok's limits. `Wait between likes and follows` (1 to 5 seconds) holds back a like or Follow tap that comes too soon after the last one, so the heart doesn't flip and nothing is sent, and a note asks you to wait. All of it starts off (#619).

### Build

* The release text now counts only the patches that apply to global TikTok when it says how many there are for TikTok, so a Lite-only patch no longer adds one. The README's release line also stops saying the Morphe Manager floor twice.
* Built against Morphe patcher 2.8.2, the one stable Morphe Manager 2.10.2 and morphe-desktop 2.6.3 ship. Bundles from here on need Manager 2.10.2 or newer (#603).
* The patch list has the five options added since 0.86.0. Its generator needs Kotlin's reflection library to write an option's type, and patcher 2.7.0 stopped bringing it, so the generator gets it on a classpath of its own now. The bundle stays without it.

## 0.86.0 (2026-11-29)

### Changes

* `Block this creator` shows up in a photo post's share sheet now, as well as a video's. TikTok builds that sheet as its own kind of share, and the button only looked for videos.
* `Keep unsent messages` also covers a message that was sent and unsent while TikTok was closed or offline. When TikTok's servers still send what it said, it stays in the chat, marked unsent (#568).
* New `Best quality for Offline videos` switch in Downloads. With it on, videos TikTok saves for offline viewing keep the sharpest quality it offers instead of the lighter one it usually picks, so each takes more storage. It starts off, and videos you already saved stay as they are (#563).
* With no connection at all, like in airplane mode, `Video bitrate limit` doesn't use its mobile data choice anymore. On the offline page that could ask for a quality the download never saved (#563).
* New `Remember expanded comments` switch under Comments. Once you stretch the comments with the expand button, they open that way on the next videos too, until you shrink them again. It starts off (#558).
* The comment filter button sits beside the translate button at the top of the comments now, instead of on top of it (#558).
* `Hide Balance in the profile menu` also hides the row when TikTok calls it Wallet, and the Balance row in the sheet some accounts get from the same button (#194).
* New `Save sound button in the share sheet` switch in Downloads, right after the Save cover one. With it on, the share sheet of a video or a photo post gets a `Save sound` button near Download that saves just the sound, in the format picked under `Sound format`, even with `Save the sound as well` off. On Android 10 and later the file lands in Music, in a folder with the same name your videos use, and a photo post saves its song (#562).
* New `Hold saves with` row right under `Hold TikTok's save button to download`. `Same as Download` keeps things as they were. `Hushfeed` saves the video here even when `Send links to another app` is set, so Download can go to your other app while the hold saves here. `Your other app` does the opposite, and only the hold sends the link to that app. A tap on the save button still adds the video to Favorites right away (#570).
* With `Hide Play Store update offer` patched in, TikTok Shop loads again instead of showing ERROR LOADING. TikTok's own code reads the real version number now, and only the Play Store sees the raised one (#506).
* Add to Spotify opens Spotify's sign-in page inside TikTok when the Spotify app on your phone turns TikTok down, which a patched or re-signed Spotify does. It used to send you to Spotify's Play Store page (#569).
* `Auto tap` in a LIVE battle taps the host's own video now. In 0.85.0 its battle taps hit the streamer's name at the top, which opened their profile, or the supporters bar at the bottom, which opened the ranking. The taps stay on the host's side, away from the bars above and below the videos and the badges the battle puts on them, and if something covers the middle they find another open spot on the host's video. If there's nowhere safe to tap for about 3 seconds, Auto tap stops and a toast says so, instead of sitting at 0 (#335).
* Stopping `Auto tap` doesn't open the LIVE share sheet anymore. A stop that landed in the middle of a tap left it pressed, and TikTok took that for a long press (#335).
* With `Keep watching in a small window` on, a LIVE's small window shows the whole picture now, shrunk to fit, in every room, with `Watch LIVEs unseen` on or off. Before, it showed a zoomed-in corner or middle of the picture. Tapping Expand brings back TikTok's usual room with its top bar, chat and comment box, where on some phones it came back with just the video (#554, #413).
* The small window's large-screen check hands TikTok back a yes or no, the same kind of answer TikTok asked for. A number there worked on the phones checked so far, but Android would refuse TikTok's whole LIVE room screen the day TikTok passes that answer on to something that only takes a yes or no (#413).
* With `SIM spoof` on and a SIM or network from Russia, TikTok's servers get the preset country again, the way they did before 0.85.0. Since 0.85.0 they'd been told your real SIM, which kept you on Russia's limited TikTok, so the region wouldn't change, recommendations went strange and posting failed. A new `Use the preset for TikTok's servers` switch under SIM spoof does the same anywhere else your region won't change or you can't post. It's off to start with and needs a restart, and without a VPN pictures may not load while it's on. The IMAGE LOADS section of the diagnostic report now says why the preset was kept (#560).
* New `Community in the bottom bar` switch in Feed tabs. Turn it on and restart TikTok, and Community leaves the tabs at the top of the feed and gets a button in the bottom bar with TikTok's own icon for it, a grid with a magnifying glass drawn in the same style as Discover's compass. TikTok only lets that button sit in the second spot, where Friends or Discover usually go, so it takes that spot (#558).
* The translate button at the top of the comments, beside the comment count, translates them again. On accounts TikTok has moved to its newer comment translation, a tap left every comment in its own language and the icon didn't change. That goes for TikTok's own button and the one `Translate button in comments` adds (#561).
* New `Keep out of the Inbox` row on the Inbox page, under Rows. Tick a kind of notification, like LIVE or system notices, and it stops showing in your Inbox. Its row goes (System notifications for system notices, New followers for followers), the Activity page leaves those notices out of every list except that kind's own tab, and the Inbox badge stops counting them. Kinds you leave unticked show up as before (#558).
* New `Leave out of the Inbox badge` row on the Inbox page. Tick the kinds of notification you don't want counted, like LIVE or system notices, and the red count and dot on the Inbox tab stop counting them, and so does the bubble that pops up over Inbox when TikTok opens. Likes and comments you leave unticked still count. Everything still shows up in the Inbox itself, and it takes effect the next time TikTok updates the count (#558).
* New `Show the value before copying` switch in App, under `Copy bio and IDs`. With it on, Copy name, Copy username, Copy user ID and Copy video ID on a share sheet open a small sheet at the bottom of the screen with the value, so you can check it, or select just part of it, before you tap Copy. `Account facts` opens at the bottom too, with a Copy button on every line and Copy all for the whole list. It's off until you turn it on, and the buttons copy straight away as before (#549).
* Two new rows in App under `Account facts on profiles`. `Account facts in rounded bars` puts each line of the sheet in a rounded bar of its own, its name small over its value, and a tap on a bar copies the value. `Hide lines in Account facts` lets you leave any line off the sheet. The gifter level line also shows how far the account is toward the next level now, like 12 (1,500 / 2,000), from the points TikTok sends with the profile. It can't be a percent, since TikTok doesn't send where the current level starts (#549).
* The glass bottom bar spans the whole width of a tablet or an unfolded phone now, with the same small gap at each end it has on a phone. On a wide screen it used to stop at a phone's width in the middle of the bar, leaving empty space on both sides (#567).
* New `Hide coin purchases` switch in App, under Hide profile shortcuts. With it on, TikTok's Get Coins page closes as it opens, and so do the coin package sheets that pop up from gifts and LIVEs, so no coin packages or prices show. A short toast says why. Your coins, the gifts you send and the Balance page itself stay as they are (#565).
* `Glass sheets and menus` is a new switch on the Feed screen page, right after the glass bar rows. Turn it on and the comment sheet, the share sheet, a video's long-press menu, the profile's side menu and Hushfeed's own windows turn into see-through glass in their own color with a thin bright edge. On Android 12 and up what's behind them is blurred too. Some phones can't blur behind a separate window, and on those the screen under the share sheet and Hushfeed's own windows is blurred while they're open, then sharp again the moment they close. `Glass opacity` and `Pill corners` set how solid and how round they are, and text stays readable in both of TikTok's themes. It's off to start with and doesn't need a restart. A LIVE room's own panels stay as they are (#549).
* `Local edits on other profiles` is a new switch under Show follow status in App, off to start with. It puts an `Edit on this phone` button under the @username on someone else's profile. There you can set their follower, following and likes counts and pick a profile picture and a cover for them. The picture covers their avatar as soon as you save it and every time the profile opens after that. A cover shows where TikTok shows a picture background. Everything stays on your phone by account, nothing goes to TikTok, and `Use TikTok's` puts that one profile back (#549).
* `Animated text` is a new choice on the first page of Hushfeed settings, right under `Settings theme`, and it's off to start with. `Gradient` drifts TikTok's cyan and red along the text the way the Hushfeed title does, and `Rainbow` runs the colors of the rainbow through it. It colors the row titles in Hushfeed's settings and, with Show follow status in your bundle, your name and @username at the top of your own profile. A new pick shows there the next time you look, with no restart. When your phone's animations are off, the colors stay still (#549).
* New `Export button on Followers and Following` switch in Downloads, right after the whole profile rows. Turn it on and anyone's Followers and Following lists get an Export button at the bottom. It saves each account's username, name, user ID and follow status to a CSV or JSON file in Download/Hushfeed (on Android 10 and later), named for the list's owner, the same file `Export followers and following` makes for your own lists. `Accounts in a list export` sets how many (500 to start with and up to 2,000, 0 for only the ones already loaded) and `List export file type` picks CSV or JSON. When the list holds fewer than you asked for, it scrolls the list for you, one page every 1.6 seconds, so TikTok loads the rest the way it does when you scroll, and the button turns into Stop with the count so far. It stops as soon as TikTok says there's nobody left to load, so a short list is saved whole right away, even with suggested accounts still showing below it. Suggested accounts in the list stay out of the file. If TikTok asks for a check, shows an error, or anything opens over the list, it stops right away, says why, and saves what it had with a note that the file is partial. A private list shows nobody, so nothing is saved (#549).
* New `Save whole profile in the share sheet` switch in Downloads, under `Delete your picked posts`. Turn it on and a profile's share sheet gets a `Save whole profile` button. It saves the profile picture, the cover, a details file and the first posts of the grid into one folder named for the account. The details file is JSON with the username, name, user ID, bio, links, counts, region and when the account was made. `Posts in a whole profile save` sets how many posts (50 to start with, 0 for none) and `Whole profile video quality` picks their quality, which follows `Video download quality` unless you change it. When the grid holds fewer posts than you asked for, it scrolls the grid for you, one page every 1.6 seconds, so TikTok loads the rest the same way it does when you scroll. It stops with a message if a captcha or anything else opens over the profile, or if you leave it, and a private account only gets its picture, cover and details. On Android 10 and later the folder sits in Download, since that's the only place a JSON file can go (#549).
* With `SIM spoof` on and no VPN, avatars, covers and photo posts could still stay gray when your real SIM is from another country than the preset. TikTok's feed can hand its image loader the server addresses to connect to, and the feed request that gets them names the preset's country. While the spoof keeps TikTok's network side on your real SIM, those addresses are now set aside and your phone looks the image servers up itself. The IMAGE LOADS section of the diagnostic report says how many address lists the feed sent and whether they were used, and marks the image servers they named (#415).
* `Seek back / forward` is a new Double tap choice. A double tap on the left third of a video jumps back and one on the right third jumps forward, while a double tap in the middle still likes it. `Double tap seeks by`, right under it, sets how far, 10 seconds to start with. Each corner of Double tap by corner can pick it too, and it works without Long-press controls in your bundle. A photo post or a For You slideshow has nothing to seek, so a double tap anywhere on one likes it, and so does a side double tap on a video that hasn't started playing yet. While `Double tap by corner` is on, the greyed `Double tap` row now says to turn that switch off first (#555).
* Expanding the comments with the expand button no longer slides their top under the status bar, where the buttons along it couldn't be tapped. The sheet now stops a little below the clock on every phone (#556).
* `Remove all comments` and `Remove selected comments` now delete your comments on videos you can't see anymore, like one made private since or someone's expired Story. They ask TikTok the way its own comment history does, where they used to stop with "TikTok refused". A comment TikTok still won't delete gets skipped, the run keeps going, and the last message says how many were skipped. A captcha, a rate limit or being signed out still stops the run right away, and so do 10 refused comments in a row (#557).
* The picture you pick in `Badge picture` now shows on every profile header. Your own profile had kept the blue check. Now the picture takes its place beside your name on first open, after a refresh and after a restart, and in the top bar name once you scroll down. It's drawn at the check's own size, and accounts TikTok really verified keep their blue check (#549).
* A LIVE you watch with `Watch LIVEs unseen` on shows the host's picture and name at the top left again, and tapping them opens their profile. Under that you'll see how long they've been live and how many people are watching, and those two stay in the small window too. The host's name sits under the top of the video, so it moves down when the Discover panel opens and stays off that panel's buttons. It's all read from what TikTok loaded with the feed, so nothing is sent and the host still can't see you (#554).
* With `Keep watching in a small window` on, a LIVE's small window shows only the stream and its buttons, whether `Watch LIVEs unseen` is on or off. Once you'd entered a room, its comments, gifts and banners filled the window, and more piled in as they arrived or when the arrows moved to another LIVE (#413).
* `Keep unsent messages` now also keeps a message whose unsend reaches your phone another way, which happens mostly after it's been offline. TikTok can mark a message unsent by sending its newer details, or by fetching it again and saving the unsent copy over yours, and the switch never saw either of those (#568).
* Saving to a folder in Download or Documents works on Android 10 now. There, every save to those folders stopped with "Couldn't save. Try again, or choose Automatic.", because Android 10 won't let an app rename a file in them and Hushfeed names each save once it's written. A subtitle or details file saved next to a video in DCIM goes in Download now, in a folder with the same name, since Android 10 keeps those files only in Download or Documents (#564).
* With `Show exact counts` on, a LIVE's supporters list shows each viewer's whole score, like 1,234,567, where it showed 1.2M or a rough 1M+. LIVE coin and viewer counts come out whole too (#552).
* `Record` with the `Screen` source works again after a screen recording that stopped before its first picture. That empty recording stayed behind and turned down every later one with "The recording couldn't be saved", even right after you allowed the capture. It's cleared now, and one an older version left behind goes away the next time TikTok starts. When an earlier recording really is still waiting to be saved, Record says so and opens it, so you can retry or delete it (#551).
* Hushfeed moves to TikTok 48.0.4, and only that one. 47.9.3 isn't supported anymore. Get the 48.0.4 bundle or APK from APKMirror and patch it with your usual signing key so your login and settings come along (#566).
* With `Long-press Profile for Watch history` on, holding Profile opens your watch history again. It had started opening a blank white page, since TikTok moved Watch history to a new page and stopped serving the old one.
* `Hide suggested replies` is gone from Inbox settings. TikTok 48.0.2 doesn't show suggested replies in chats anymore, so the switch had nothing left to hide.
* New `Show how many videos a profile has` switch under `Show when an account was made`. It adds TikTok's own count, like "1,234 videos", to the line under the @username on any profile, yours too (#519).
* New `Use this date format everywhere` switch under the publish date rows in Feed screen. Turn it on and `Day before month`, `Write the month as a word` and `Date instead of age` also change the dates on comments, the date headers in chats and the dates on search result cards. It's off until you turn it on, and comment dates need `Show commenter handle and region`, which is on by default (#536).
* `Random time each day` can now run past midnight. Set `Latest time` earlier than `When to send`, like 11 PM to 2 AM, and each day's message goes out late that evening or early that morning (rimixyz's idea, from their pull request, #507).
* New `Hide LIVE chat` switch under LIVE controls. It hides the messages that scroll over a LIVE so you only see the stream, and the comment box stays where it was (#525).
* `SIM spoof` no longer leaves TikTok saying "No internet connection" on a phone with a SIM from China, Hong Kong, India and the other places TikTok isn't offered, or while a VPN is on. TikTok's network side keeps the preset there instead of going back to the real SIM (#523).
* A LIVE recording now carries on when your internet drops out. It waits up to two minutes for Wi-Fi or data to come back, then reconnects and keeps writing to the same file instead of stopping with `Nothing was recorded` or a cut-off video (#526).
* A long LIVE recording no longer stops at the 2 GB size limit. With `Stream only`, the recording goes on in a new video while you're still in the LIVE, so a three hour stream is saved as a few videos (#526).
* Hold the Record button in a LIVE to switch between `Stream only` and `Screen` without going into settings. The next recording uses whichever you pick (#529).
* The `Auto tap` button and the other LIVE buttons on the right move below panels TikTok shows there that you can't tap, like a shop room's LIVE specials offer, instead of covering them (#335).
* `Hide search rewards` now also hides the points bubble by the search icon ("Type 12 searches to get 864 points") (#522).
* With `Keep suggestions on profiles` on, `View all` above a profile's suggestions opens a full list again instead of an empty page (#462).
* `Save episodes` only saves whole episodes you can already watch. An episode of a drama you haven't unlocked saves as the short preview TikTok shows, since the rest is what TikTok sells. Episodes TikTok sends with no video at all show as `Locked` in the list and can't be picked (#527, #463).
* `Record` in a LIVE starts again after a recording that ended before any video came through. Stopping right away, or leaving the LIVE in the first second or two, left an empty recording behind that blocked every later one, and `Retry` couldn't clear it (#531).
* With `LIVE buttons in the long-press menu` on, Ghost mode's eye moves into that menu too, under Record and Auto tap, so nothing sits on the stream. The row says what a tap does, `Let the host see you` or `Hide from the host next time`. A LIVE you're watching unseen doesn't get that menu, because TikTok holds back the room's chat and buttons along with your visit. So in those rooms the eye, Record and Auto tap stay on the video until TikTok lets you in (#359).
* `Video bitrate limit` has a 1.5 Mb/s choice between 1 and 2 Mb/s (#533).
* Azerbaijan is in the `SIM country preset` list now, on Azercell (#537).
* `Hide streak pop-ups` also takes down the "Grow a Streak Pet together!" invite at the top of the Inbox (#539).
* New `Block sound on sound pages` patch. Tap the spinning record on a video and the sound's page has a `Block sound` button under `Save`, which skips every video using that sound. Tap it again to unblock. It needs `Feed filter`, and you can switch it off in Hushfeed settings > Feed screen.
* New `Hide sound page buttons` patch. Turn on its switch in Hushfeed settings > Feed screen and a sound's page no longer shows `Jam Sound` and `Use sound` at the bottom (#535).
* TikTok's feed should start over less often when its memory runs high. Android closes TikTok's main screen once the app fills three quarters of its memory, and the feed reloads when you come back. Now, when it gets close to that point, Hushfeed asks TikTok to clear its image caches first, the same request Android sends when memory runs low. It's on by default and does nothing until memory gets that high. `Free memory early` under Diagnostics turns it off, and the diagnostic report's `JAVA HEAP` section shows how high memory got and how much each cleanup freed (#419).
* New `Pages under the bar` switch under `See-through bottom bar`. Home's Community grid and other pages that end at the tabs used to stop above them, so a see-through or floating bar sat on a black (or white) band. With the switch on, the page runs on to the bottom of the screen and shows through the bar, and its last row still scrolls up clear of the tabs. It's off by default (#436).
* With `Floating bottom bar` and `Hide the bottom tab names` on, the + on Create sits level with the other icons now. TikTok draws it in the top part of a box as tall as the whole tab, so lining the tab up by that box still left the + a little high (#474).
* `Hide the close button in comments` and `Hide the expand button in comments` take effect as soon as you turn them on. Comments you'd already opened used to keep the button until TikTok restarted.
* In a LIVE's long-press menu, a screen reader now reads Hushfeed's rows by their names. Their icons used to be read as "Error".
* A diagnostic report now remembers suggested video notifications after TikTok restarts. Its push section says how many `Block suggested video notifications` stopped and how many got through, and when the last one came, so a report exported the next day still shows them.
* With `Dark LIVE panels` on, a LIVE you open from search results shows the line under the sender's name in its gift banner again. It was there but drawn in no color at all (#362).
* Turning `Country and date opacity` down now fades the shadow under that line too. The letters went faint but the shadow stayed as dark as before, so a low setting looked like a smudge (#519).
* On profile grids with dates or video lengths turned on, the little play icon stays next to the view count. It used to sit halfway between the count and the date, or next to the date when a long one wrapped (#519).
* `Hold TikTok's save button to download` now works when you're signed out too. Signed out, TikTok gives the save button a tap and no long press at all, so holding it did nothing. A tap on it still does what it did before (#499).
* `Show the room ID and your connection` can leave parts off the line now. Pick the room ID, ping, latency or download speed in the new `Hide parts of the room line` row right under it. In a LIVE, a tap on the line shrinks it to a small dot that stays out of the way from room to room, and a tap on the dot brings it back. Copying the room ID moved to a long press on the line (#534).
* The block button and Hushfeed's other feed buttons no longer float over Home's Community grid. They stayed there for the last video you watched, since the Home tab stays selected on that page. Swipe back to For You and they're right back.
* The Record button in a LIVE's small window records the room the window shows. After a few taps on the window's arrows it said "No stream found to record. Reopen the LIVE." in every room. With `Watch LIVEs unseen` on, Record also found no stream in the first room you opened, even though it was playing. It records the stream that's playing now (#413).
* `Video bitrate limit` no longer lets a heavy video through when Hushfeed can't read the addresses of its lighter versions. Those videos kept every version, the heaviest too. Now the lightest one is kept. The exported report has a new PLAYBACK part that counts the videos the limit made lighter, the ones with nothing under the limit (and the lightest rate that played), and the ones that came in a single heavy version, so a report sent right after a heavy video shows which it was (#533).
* `SIM country preset` can take several countries now. Tick two or more and tap Done, and each time TikTok starts it uses the next one in turn. The store and request regions follow the same country. It changes per start rather than per feed page because TikTok reads the SIM once as it starts and keeps it, so switching in the middle would mix countries. The row says which order is coming. One ticked preset works as before, and SIM details you type by hand stop the turns until you pick presets again (#538).
* New `Dark mode` patch for TikTok Lite. Lite has TikTok's dark theme built in, but nothing in Lite ever lets you turn it on, so it stayed light. Turn on `Dark mode` in Hushfeed settings > App and restart TikTok Lite. It starts off, and turning it off puts Lite back on the mode it had saved (#543).
* Saving a subscriber-only or copy-protected video no longer leaves a file in your gallery that plays black with no sound. Hushfeed says "Subscriber-only posts can't be saved" or "Copy-protected videos can't be saved" and saves nothing. Any other download that doesn't come through as a video that plays gets thrown away too, with "Not saved. The file wasn't a playable video." (#544).
* With `Hide Balance in the profile menu` on, the menu behind your profile's top right button shows again. On TikTok 48.0.2 it opened as a black panel with nothing in it. Now only the Balance section goes and the rest of the menu stays (#194).
* `Hide Balance in the profile menu` and `Hide TikTok Minis icons` now work in TikTok's newer profile menu too. Some accounts get a different menu behind the top right button, built from TikTok's servers, and Balance stayed there with the switch on. Now Balance and its `Assets` heading go, and the rest of that menu stays as it was (#194).
* `Save as video` on a photo slideshow and `Save the original sound` now find the sound on posts where TikTok leaves the sound's main address empty. Those slideshows were saved silent. Hushfeed now looks for the sound in the other places TikTok keeps it, the same ones TikTok's own sound page uses.
* New `Double tap to let the host see you` switch under `Watch LIVEs unseen` in Privacy. With it on there's no eye on the LIVE at all. Double tap the LIVE and that host can see you, and the next LIVE you open hides you again. Once the host can see you, a double tap is TikTok's usual like (#359).
* `Accent color` paints TikTok 48.0.2 again. Buttons, red text, the follow plus under feed avatars and the unread badges on the Inbox tab take your color, and `Like color` and `Save color` reach the liked heart and the saved bookmark. The patch was still looking for 47.9.3's names for those colors and pictures.
* The patches are built with Morphe patcher 2.6.0, the one stable Morphe Manager 2.8.0, morphe-desktop 2.4.0 and morphe-cli 2.4.0 ship. Bundles from now on need Manager 2.8.0 or newer, and the README and the bug form say so.
* When a picture fails to load, the diagnostic report's IMAGE LOADS section now adds the error code TikTok's image loader gave, so a "native error" or "task canceled" line shows what actually went wrong (#415).
* New `Only show videos with these words` list under Feed filter. Fill it with words or hashtags, like #recipe, and For You keeps only the videos whose caption matches one. A batch with no match still keeps one video so the feed doesn't stall, and Creator exceptions get through too (#548).
* Two new rows in Interface for profile grids. `Corner size on profile grids` sets how round `Round the corners on profile grids` makes them, from 1 to 48 dp (8 is what you had before). `Gap between videos on profile grids` adds up to 24 dp of space between the videos, and 0 keeps TikTok's own thin line (#549).
* `Account facts` now ends with links to the profile picture in its three sizes and to the profile cover, and shows the gifter points TikTok sends next to the gifter level. Tap any value on the sheet to copy just that one. TikTok doesn't send which phone or system an account uses, so the sheet has no line for that (#549).
* New `Yellow counts for private lists` switch in App, under `Show what changed since your last visit`. On a profile whose followers or following list is private, that count turns yellow, so you know before you tap it and get TikTok's "this list is private" notice. It reads the same privacy value TikTok checks for that notice, and it's off until you turn it on (#549).
* New `Links to other apps in bios` switch in App, under `Tap @names in bios`. When a bio names another app before a username, like "IG: nasa", "snap @nasa" or "X: @nasa", that name becomes a pill in the app's color. Tap it and the account's public page opens in that app or your browser. It knows Instagram, Snapchat, YouTube, X, Twitch, Threads and Facebook, checks the name against that app's own username rules, and looks nothing up before you tap. It's off until you turn it on (#549).
* Two new rows in App under `Local verified badge`. `Badge picture` lets you pick any picture on your phone to show in place of the blue check beside your name on your own profile, and `Remove the badge picture` brings the check back. Your profile shows either change as soon as you go back to it, with no restart. The picture is shrunk and copied into TikTok's own storage on this phone, and nobody else ever sees it (#549).
* New `Keep the letters after the flag` switch under `Show the country as a flag` in Feed screen. With both on, a country shows as its flag and its two letters together, like 🇹🇷 TR, so a flag you don't know still tells you where the post came from. It works by the creator's name, after a commenter's time and on TikTok Lite's name row. The line under the caption already writes the country's name out, so it keeps just the flag and the name (#547).
* New `Write grid dates the way TikTok does` and `Where the date goes on grids` rows under `Show dates on profile grids` in Feed screen. The first writes a grid's date the way TikTok writes it by the creator's name, like 2d ago or 10-12, and `Day before month`, `Write the month as a word` and `Date instead of age` change it the same way. The second puts the date under the view count, after it or above it. `Hide Add bio` under App is now `Hide tips on your profile`, and it keeps TikTok's tip bubbles closed on your own profile too (#546).
* Hushfeed's own notices, like a finished save, a block's Undo or a running save's row, now go away with a swipe left or right, and TalkBack offers the same as Dismiss. A swiped save row only leaves the screen, and the save keeps going. Two new switches under App: `Show notices at the top` puts them just under the status bar instead of above the tab bar, and `Blur behind notices` blurs the video behind them like frosted glass on Android 12 and up. Away from a video, or on older Android, they keep the plain dark look (#545).

## 0.85.0 (2026-11-24)

### Features

* `Remember saved videos` is new in Feed screen, next to the Favorites grid options. As your Favorites load, Hushfeed keeps each video's cover, creator, caption and post date on your phone. When TikTok later marks a saved video as deleted or unplayable, its grey tile shows the kept cover and creator instead, and a tap shows the rest. `Unavailable saved videos` lists them all with a search box. It can only keep what it saw while a video was still up, so tiles that were already grey stay grey (#516).
* `Fill wide videos too`, right under `Fill the screen with the video`, crops landscape and square videos to cover the screen as well. Fill on its own still leaves those whole, so you see all of a landscape video with bars above and below it. Turn this on and every video fills the screen, showing the middle of a wide one (#505).
* `Keep your place in chats` stops a chat you've scrolled up in from jumping to the bottom on its own. Coming back from a video you opened in the chat leaves you where you were, and so does sending a reply to an older message. A plain message you send and the down arrow still take you to the newest. It starts off and sits under `Show message times` in Hushfeed settings > Inbox (#503).
* On the floating bottom bar, `Glass lens on the current tab` is the same thin outline as on TikTok's own bar now, with nothing filled inside, so the video shows through it like it does around it. The glass and see-through bars keep the glass bubble (#483).
* When the diagnostic report says the phone destroyed TikTok's main screen, it now says why it might have. Either Don't keep activities is on in Developer options, or it gives how full TikTok's memory was, since Android closes an app's screens in the background once three quarters of it is used (#419).
* `Show how long a LIVE has been on`, with the other LIVE options in Playback, adds how long the host has been live to the small line in LIVE rooms, counted from when the room started and ticking every second. It sits under the room ID when that's on too. A room opened from the LIVE feed shows it once TikTok has that room's start time. It starts off (#494).
* `Show exact LIVE battle scores` shows a battle's whole score where TikTok caps it for viewers at 1M+ (or at the server's own limit with a + after it) and only the host sees the number. It covers the battle bar, the co-host windows and the high score notice. The supporters list is a page TikTok's server draws, so it isn't covered. It starts off (#495).
* `Start LIVEs at` is new under `Offer LIVE quality in more rooms`. Pick a quality there and every LIVE room opens at it until you pick another one in a room, and that pick then carries to the next rooms until TikTok closes. A room whose stream doesn't have the quality opens at TikTok's choice. It starts at `The quality you picked last`, which is how rooms opened before (#57).
* `Skip promo lines` is new under Feed filter, with its own `Promo words` list. When a line of a video's captions has one of your words, like casino or promo code, the video jumps past it and shows Undo, which goes back and lets that part play. It reads the video's own captions, so a video without any plays as usual. It's part of Subtitle tools and starts off (#493).
* `Show the country and date under the caption` has three settings of its own under Feed screen now: a text size (0 keeps the post date's size, or pick 8 to 48 points), an opacity from 10 to 100, and a shadow under the letters for bright videos (#500).
* `Tap brings the controls back` is new under `Automatic Clear display`. A tap on a video whose controls it hid shows them again instead of pausing the video, and they hide again after the delay, or after 3 seconds if the delay is shorter (#501).
* `Burn-in guard dim level` sets how solid the buttons, caption and tabs stay while the burn-in guard has them dimmed, from 0 to 90. It used to be fixed at 25. At 0 they're gone until your next touch (#501).
* `Hold speed bubble size` is new under `Slide to change the hold speed`. It draws the bubble from 50 to 150 percent of its usual size. Since 0.82.0 the bubble grows with your phone's font size, which made it big with large text on, so set it under 100 to bring it back down (#452).
* `Fade the controls out` is new under `Automatic Clear display`. The buttons, caption and tabs fade away over a quarter second before the clear instead of vanishing at once, and a touch during the fade brings them back. It starts off (#501).
* `Date instead of age` is new next to the publish date options. Recent videos show the day they were posted, like 10-12 or Oct 12, where TikTok writes 2d ago, and today's and yesterday's videos get a date too. `Day before month` and `Write the month as a word` change it the same way. It starts off (#461).
* `SIM spoof`, `Ghost mode`, `Always show publish date` and `Show author region` work on TikTok Lite now. SIM spoof uses the same Region settings as in TikTok. Lite's Ghost mode has `Hide story views`, `Hide profile visits`, `Hide typing` and `Hide online status`. The publish date shows next to the creator's name on every Lite video, For You included, and the date options change it there too. With `Show where a video was posted` on, the country comes after the date, or stands alone where Lite leaves the date off. Lite's video data does carry it, but Lite throws it away while it reads the feed, so Hushfeed picks it up there (#502).
* `Random time each day` is new under `Keep a streak going`. The message goes out at a different time every day, somewhere between `When to send` and `Latest time`, so friends don't get it at the same minute each day. It starts off (#507).
* `Jump to a date on Favorites grids` does for your saved videos what the Liked one does for likes. A button in the Favorites grid's top corner starts the list at the year or month you pick, so old saves load without scrolling through thousands of newer ones, and Newest saves goes back. It starts off and sits under `Jump to a date on Liked grids` in Hushfeed settings > Feed screen (#508).
* `Pick a built-in font` is new under `Import a font file` on the App page. It lists 26 fonts that come with Hushfeed, like Bebas Neue, Lobster, Press Start 2P and VT323, and each name in the list is drawn in its own font. The one you pick becomes your imported font, so turn on `Use an imported font` and restart TikTok to see it (#487).
* `Delete your picked posts` is new under `Pick videos to save from profile grids` in Downloads. While every post you've picked on a grid is your own, the picking bar gets a trash button. It counts down from 5 with Stop, then deletes the posts from your account one at a time with a short pause between them, and each one leaves the grid as it goes. A deleted post can't be brought back, so it starts off (#487).
* `Account facts on profiles` shows how many posts an account has. Liked videos, favorites and reposts get a line of their own on the profiles TikTok sends those numbers for, and many profiles come without them. A number TikTok left out or sent as 0 gets no line, since the two look the same (#487).
* The settings screen now comes in Bulgarian, shown when TikTok runs in Bulgarian or when you pick it under `Hushfeed language`. It's a first pass, so corrections from Bulgarian speakers are welcome (#517).
* `Export followers and following` can save a JSON or plain text file as well as CSV. Tapping it lists each choice, like `Followers (JSON)` or `Following (Plain text)`. The JSON file has the same details as the CSV, and the plain text one is a username on each line (#487).
* TikTok Lite's settings no longer list switches that did nothing there. Lite's feed filter works on the videos in the feed and nothing else, so its Feed filter page drops `Hide TikTok Shop in search`, the search tab list, `Show only mutual friends on the Friends tab`, `Latest first on Following`, both offline video switches and `Show how many were filtered`. Its Feed screen page drops `Hide the search bar below videos`, `Hide the playlist bar` and `Hide the event badge`. Every rule that hides a kind of video stays, and so does `Hide inserted cards` (#48).
* `Swipe LIVEs in your Following row's order` is new with the other LIVE options in Playback. Open a LIVE from the row at the top of Following, and swiping up takes you through the row's other LIVEs in the order they sit there, starting with the next one and then going round to the ones before it. TikTok's own picks come after them, and the row's LIVEs don't show up a second time among those (#511).
* The Feature Gate Lab leaves TikTok's paid features alone. Gates tied to subscriptions, Super Fan, paid series, LIVE gifts, coins and the like aren't listed any more and can't be saved. A backup or shared profile holding one restores everything else, and a rule saved on one before this stays stored but does nothing.

### Bug Fixes

* `Remove feed ads` now takes out the sponsored block some searches open with, the "Ad" banner for a brand with its videos and a Follow button. Searching "wildwood" showed one for a movie (#484).
* New patch, `Fix notifications on OPPO, OnePlus and realme`. On those phones TikTok also signs up for OPPO's push service, and OPPO only delivers to TikTok as TikTok signed it, so notifications sent that way can't reach a patched TikTok. TikTok now uses Google's push service there, the way it does on a Samsung or a Pixel. Other phones don't change. It's in the default selection, with no switch (#496).
* With `SIM spoof` on, pictures and thumbnails could stay grey unless a VPN was on. TikTok's network stack picked its image and API servers by the preset's country while the phone was on another country's network. The network stack now gets your real SIM's country and carrier, and the rest of TikTok still sees the preset (#415).
* With `Keep captions available` on, a video whose caption tracks don't include the one in its original language now shows one of the others. TikTok used to say the video had no captions even though it carried some. The export's Captions line counts those videos as `tracks:unmatched` (#217).
* `Show the country and date under the caption` no longer sits on the progress bar on videos without a search line under the caption. The line now goes right under the caption and keeps the gap TikTok leaves above the bar. It's white like the name and caption too, not the post time's grey (#498).
* `Hold TikTok's save button to download` works wherever you press on the save button. TikTok gives some accounts a check that only starts the long press when the press lands right on the icon or its count, and a hold beside them did nothing at all (#499).
* Record in a LIVE's small window used to do nothing when the room it belonged to had gone away in the meantime. Now it says "No stream found to record. Reopen the LIVE." and writes which part was missing to the log (#413).
* A translated caption at the top of the comments showed TikTok's raw tags around its hashtags and mentions, like `<h id="288">#flowers</h>`. It shows the plain text now, with the hashtags and mentions where TikTok draws them (#488).
* Tapping "more" on a translated caption at the top of the comments no longer switches it back to the original language. Captions with line breaks kept their original lines for the expanded view (#488).
* With the floating bottom bar, the top of the pill stuck up over the last row of Home's Community grid. On a page that ends at the bar, like that grid or the other tabs, the strip above the bar now matches the bottom area, so the pill sits inside it. Over videos it still stands a little above the bar (#436).
* A speed locked on one video and carried to the next ones by `Remember the last speed` now counts as locked there too, so pulling down on those videos lets the lock go. TikTok took them for 1x videos, so the pull just locked the same speed again and the bubble's padlock showed open (#485).
* With `Hide suggested accounts` on, following someone on a profile you opened from a video no longer leaves an empty "Suggested accounts" box under the buttons, and `Keep suggestions on profiles` now shows the suggestions there too. Both only worked on a profile opened on its own page (#462).
* With `Dark LIVE panels in dark mode` on, a pinned comment's Pinned and timer tags look the same in a LIVE you open from a search result as in any other room. That LIVE plays inside the search's video feed, which never got the room's light colors, so the tags sat on pale pills there (#362).
* `Hide Balance in the profile menu` no longer leaves a thin empty card where Balance was. Balance sits in a card of its own in that menu, and hiding its only row left the card's edges behind (#194).
* Photo saves from TikTok's own servers now send the sign-in TikTok's app sends there. Photos from a friend's story were refused without it, every copy, while TikTok showed them fine, and so were photos from private accounts you follow. No other site gets a cookie (#464, #504).
* Patching takes a lot less memory with most patches selected. All of them together now fit in a 1 GB patcher heap, where they used to run out at 1.5 GB. On a phone where Manager runs 32-bit, every patch now fits with TikTok's bundle and with the APK, where they ran out partway before. Several patches only look through TikTok's code, but every look made the patcher keep an editable copy of the method until the end. And each patch that changes TikTok's resources left the parsed resource table behind for the rest of the run, about 140 MB on the APK (#497, #460, #310, #441, #48).
* Stickers made from a video get the save box in chats now. Tapping one opens it after TikTok's own preview, and holding one shows Save media, which photo stickers, GIF stickers and AI stickers get in that menu too. TikTok handles all of those apart from its own stickers, so neither showed up for them (#470).
* With `Hide the music line` on, a video with a music line now has its caption the same distance above the progress bar as a video without one. The music line hid, but the space TikTok keeps under it stayed, so those captions sat a little higher (#512).
* `Keep captions in Clear display` shows a video's first caption when it's spoken now. 0.84.0 held on to that first caption for the kept line, but on the phone it looked for it in the wrong place and never found it, so the line stayed empty until TikTok sent the next caption, sometimes seconds later (#456).

### Build

* The release tools name only global TikTok's version in the README, the Manager text and the update steps. With TikTok Lite declared too, v0.84.0 went out saying "TikTok 47.8.2 and 47.9.3", and the README still pointed at 47.8.3.
* Three of the patch tree's own checks pass on main again. The SIM spoof's network stack file has its source notice, TikTok Lite's region patch fills its reader stubs from a list the bridge check can read, and the check for made-up TikTok names no longer counts the month pattern `Jump to a date on Favorites grids` formats with.

## 0.84.0 (2026-11-22)

### Features

* `Long press` and `Double tap` can now be set to `Save this video`. It saves the video on screen the way the save button does, with your download settings, mini drama episodes included. It's offered when Advanced downloads is patched in (#463).
* With `Watch LIVEs unseen` on, letting a host see you now lasts for that visit only. Leave the LIVE and you're hidden again the next time you open it. Tap the open eye to stay hidden on your next visit without leaving.
* Three new LIVE options in Playback change the profile card a tap on a name opens in a LIVE room. `LIVE profile card background` paints the card black, dark gray, light gray or white, and `LIVE profile card text` picks the color of its text, or Automatic for whichever of white and black stands out. Chips, buttons and boxes on the card keep TikTok's colors. `Hide rows on LIVE profile cards` takes off the rows you pick: upcoming LIVE events, products, the shop and its rating, group chat, the bulletin board, the gift gallery and festival honors. They all start off and apply the next time a card opens (#487).
* `UI scale` is new on the App page. Set its `UI size` below 100 to make TikTok's whole interface smaller, text and buttons alike, so more fits on screen. It takes 50 to 100 and needs a restart, and 100 changes nothing. It works together with `Smaller text sizes`. inxomnyaa sent it in a pull request (#477).
* `Smaller text sizes` is new on the App page. It adds three stops below the smallest size on TikTok's own Text size slider, in Settings and privacy > Accessibility, so text and everything around it can be smaller than TikTok allows. Pick one there, then restart TikTok. Turning the switch off puts TikTok back on its own smallest size. It starts off. inxomnyaa sent it in a pull request (#476).
* `Show the room ID and your connection`, with the other LIVE options in Playback, adds a small line to LIVE rooms with the room's ID and how your own connection to the stream is doing. That's ping, latency and download speed, the same numbers TikTok's player keeps for its own LIVE debug panel. A number the player doesn't have for a stream is left out, and nothing about the host's phone is shown. Tap the line to copy the room ID. It starts off (#487).
* `Account facts on profiles` shows two more lines, the account's gifter level and its SecUID, both from what TikTok already sent with the profile. A detail TikTok left out now says Unknown (TikTok didn't send it) in place of Not sent. Hushfeed shows the username and display name change dates exactly as TikTok sends them, so when an older change has no date, it's TikTok that left it out (#487).
* `Round the corners on profile grids`, with the other profile grid options under Interface, gives each video on a profile grid 8dp rounded corners. It works on your own profile, anyone else's, the Liked and Favorites tabs, and the videos inside a Favorites collection. It starts off and turns on or off as the grid scrolls, no restart needed (#487).
* With `More opens the comments` or `Caption above comments` on, the caption at the top of the comments now shows in the language the feed shows it in. If TikTok translates the caption (Always translate, or See translation on that video), the comments get TikTok's own translation, hashtags and mentions included, and See original keeps it as posted. A translation TikTok hasn't fetched yet leaves the caption as posted until the next time you open the comments (#488).
* `Exit with one Back` is new on the Feed tabs page. One Back on Home leaves TikTok, with no "Tap again to exit" toast. From any other tab, Back still goes to Home first, or to the tab `Open TikTok on` picks. It starts off and doesn't need a restart (#489).
* `Hide the pause icon` is new on the Feed screen page. A tap still pauses and plays the video, but the big play icon doesn't pop up over it anymore. It starts off and doesn't need a restart (#489).
* `Hide playable games` is new under Feed filter. It takes the mini games tagged Playable out of For You before they show. A creator on your exceptions list keeps theirs. It starts off and needs a restart (#486).
* `Hide the Tako bubble` also covers the Tako icon some accounts get in the home top bar. inxomnyaa found where TikTok sets it up and sent the hook in a pull request (#475).
* Two new Comment tools switches for the comment sheet (#479). `Always show the expand button in comments` gives every video's comments the button that stretches them over the whole screen, which TikTok only hands to some accounts. `Keep the video full size under comments` stops the video from shrinking into a small box when the comments open, so they cover its lower part instead. Both start off and take a TikTok restart.
* `Share any comment`, under Comments, lets you share a comment or send it to a friend when TikTok says it can't be shared. TikTok's server marks those comments, and with the switch on the long-press menu treats them like any other. The link it shares is the video's link with the comment's id on it, the same kind TikTok makes for every comment. It's part of Comment tools and starts off (#481).
* On TikTok's own bottom bar, `Glass lens on the current tab` is a thin outline now, white on a dark bar and dark on a light one, with nothing filled inside, so it doesn't sit on the icons like a heavy frame. Sliding across the tabs works the same. The glass, floating and see-through bars keep the glass bubble (#483).
* A name typed after an @ in a bio, like @First Last, opens TikTok's search on the Accounts tab now, where the person is usually the first row. It used to open the Top results. A typed @username still opens that profile, and `Tap @names in bios` turns all of it off (#247).
* `Identify the song with Shazam` is a new choice for Long press and Double tap, the corners included. It takes 12 seconds from the middle of the video's sound, turns them into a Shazam fingerprint on your phone, and shows the song and artist with Copy and YouTube Music. Only the fingerprint goes to Shazam, never the audio, and only when you use the gesture. The fingerprint code is ported from SongRec.
* `Unfollow accounts that don't follow you back` is new under Privacy > Clean up your account. It reads who you follow and your followers first, with a running count and Stop, then tells you how many it found and counts down with Cancel before it unfollows them one at a time. An account only counts when your Following list marks it as followed and not mutual and it isn't on your followers list, so the people who follow you back stay followed.
* `Show what changed since your last visit`, under Profile, puts a line under the @username when you come back to a profile, like "Since Nov 18: +12 followers, +1 video". It covers followers, following, likes and videos. When your last visit was earlier the same day, it shows the time instead of the date. The counts stay on your phone, nothing is recorded while the switch is off, and a profile you haven't opened before shows nothing until your next visit. It starts off.
* `Export followers and following`, under Profile, saves your followers or the accounts you follow as a CSV file in Download/Hushfeed. Each row has the username, name, profile link and IDs, plus whether you follow each other. The list is read at about the pace of scrolling it, with a count and Stop, up to 10,000 accounts. Stop keeps the ones read so far, and the notice says the file is partial.
* `Save your likes from a TikTok data export`, under Downloads, saves the videos you liked or favorited. Ask TikTok for your data in JSON format (Settings and privacy > Account > Download your data), then pick the file it sends you, or the zip it comes in. Hushfeed tells you how many liked videos and favorites it found and you tick which to save. They save one after another with a count and Cancel, up to 1,000 per run. With `Check for already-saved videos` on, the ones you saved before are skipped, so picking the same file again carries on where the last run stopped. Videos TikTok doesn't have anymore are counted at the end.
* Ghost mode has a new switch, `Keep likes on this phone`. With it on, a like you give a video turns the heart red but never reaches TikTok, so the creator isn't told and the video stays off your profile's Liked tab. The heart is still red after you reopen TikTok. Unliking one takes it back on the phone. Unliking a video you liked before turning it on still goes to TikTok. `My likes on this phone`, right under it, lists them newest first and opens each video. TikTok's like count doesn't include them, and comment likes still go out.
* AMOLED dark theme has a new option, `Switch in Hushfeed settings`. It's on unless you turn it off, so your builds stay the same. Off, it leaves out the AMOLED dark mode switch, whose hooks change more of TikTok's code than any other Hushfeed patch, so patching needs less memory, and dark mode stays black. On a computer with every Hushfeed patch picked, the patcher rebuilt 1,777 classes with it off and 2,513 with it on.
* TikTok Lite 47.8.2 gets its first Hushfeed patches: Settings, Diagnostic tools, Feed filter, Change app name, Trust user certificates, Disable screen capture detection, Network request report, Block contact list access, Block installed app scanning, In-app browser privacy guard and Camera and microphone indicator. Lite has no For You tab to hold, so press and hold the app's icon and pick Open Hushfeed settings. The Feed filter works on For You and leaves a profile's videos and a video you opened alone (#48).
* `Liquid glass when held` brings the glass lens to your finger now, and it swells more. Move your finger along the bar and the lens goes with it, tab to tab, then slides back to your tab when you let go. The tab under it grows, and on Android 13 and up the tabs bend and split into color at the lens's edge, the way the video does with `Blur the video behind the bar` (#440).
* With `Keep watching in a small window` on, a LIVE's small window now has previous and next buttons, like a video's. They move to the LIVE above or below the way a swipe does, Record (or TikTok's own button) sits between them, and the one with no LIVE its way shows dimmed (#413).
* A save that a server turns down now shows up in the diagnostic report's new SAVE REFUSALS section. It names the server, says how it refused (like HTTP 403), and tells whether the save's link had already expired. Before, each refused address only read "url omitted" (#464).
* The diagnostic report's DOWNLOAD PICKER section also lists what's in the video models TikTok keeps beside a video's qualities, each rendition by name and height, so a report can show whether one of them is taller than what Save offers (#471).
* When TikTok freezes ("isn't responding") or crashes in native code, the last exits in the diagnostic report now show the stack Android kept. A freeze lists the main thread's top 40 frames, and a native crash lists its signal and the crashing thread. Android 17's memory limiter and anomaly exits are named too, where the report used to show a bare number.
* Holding one of TikTok's own stickers in a chat now shows Save media in the menu that opens. It saves the full sticker the same way Save in the sticker box does, and turning off `Save box for chat stickers` takes it away too (#470).
* `Show the picture before saving`, under `Save a profile picture on a long press`, opens a held profile picture full screen at full size first. Save under it saves the picture, and a tap anywhere else closes it. It starts off (#467).
* `Report a newer phone to game LIVE` under App tells TikTok's LIVE server you have a Galaxy S25 Ultra while you set up a LIVE. If the server keeps a game LIVE under 1080p 60fps because of your phone, this gives it another chance. It starts off (#459).
* `Seconds per photo` now goes up to 300, so a photo can stay on screen for up to five minutes in a video made from a photo post (#465).
* The "Save photos or a video?" question has a seconds box now, filled in with `Seconds per photo`. Change it there and that video uses it, and so does the next one, with no trip to settings (#465).
* Picking photos and videos together in a photo post asks "Save photos or a video?" too. Save as video makes one video with each picked video playing in its place between the photos and the post's sound under all of it. Save photos still saves each one as it is (#465).
* A video made from a post with just one photo runs as long as the post's sound now, up to five minutes, so the music plays to its end instead of stopping when `Seconds per photo` runs out (#469).
* `Sort pinned videos with the rest` lets a profile's sort put pinned videos in the order with everything else, so Newest first shows them at the date they were posted instead of at the top. It starts off (#466).
* `Hide or reorder profile tabs` (it used to be `Hide profile tabs`) now has arrows on each tab. Move Liked to the top and it's first on your profile, while the tabs you didn't touch stay where TikTok puts them. `Original order` puts TikTok's back (#466).
* `Hide Add bio` under App takes the Add bio prompt off your own profile while it has no bio. Edit profile still lets you add one. It starts off (#466).
* `Hide the people you may know tag` under Feed screen takes that tag away from beside a creator's name. The Friends and Following labels stay (#462).
* `Hide inserted cards` takes the full-screen people you may know card out of For You too. TikTok doesn't even ask for it while the switch is on, and if one shows up anyway it's dropped from the feed (#478).
* `Hide stories from accounts you don't follow` clears the recommended stories TikTok mixes into the Inbox's stories tray. Stories from accounts you follow, and your own, stay (#462).
* `LIVE buttons in the long-press menu` takes Record and Auto tap off the video and puts them in the menu you get by holding the middle of a LIVE. TikTok won't open that menu right after a like, so while Auto tap runs, holding the LIVE stops it instead. Hold again and the menu opens (#359).
* `Fade the name, date and caption` gives the creator's name, the date, the caption and the music line their own opacity over the video (#462).
* `Write the month as a word` shows TikTok's date by the creator's name as Oct 12, or 12 Oct with `Day before month` on (#461).
* `Use an imported emoji font` draws emoji in a font file you pick, separately from the text font. It's part of `Use system font` and needs Android 12 or newer (#458).
* `Video bitrate limit` keeps a heavy video from eating your data. Anything over the limit plays a lighter version, and videos under it aren't touched (#454).
* Double tap and Long press can mark the video on screen as not interested, with the same follow-up choices as the button. It needs the Not interested patch (#452).
* The diagnostic report says when TikTok's main screen starts over while the app is still running, and what happened to the screen before it. That's what a feed jumping back to the top with no crash looks like (#419).
* With `Stop recording watch history` in the patch set, the diagnostic report counts TikTok's view reports, the ones Watch history is built from. It shows how many were made and how many TikTok groups into one send. Then it counts the ones sent on their own, sent together, dropped because TikTok's server told the app to slow down, held back by `Keep videos out of Watch history` or failed, with the last failure's reason (#448).
* The diagnostic report's IMAGE LOADS section counts failed images by how they failed, not one line per picture, so a few hundred refusals from one server read as one line with a count. Request headers in a failure show their names only, never their values. The section also says which country TikTok has placed your phone in and how it decided, next to the SIM country Hushfeed is showing it, so a report can tell when the two don't match (#415).
* `Freeze TikTok's experiments` under App keeps the settings TikTok's servers already sent and ignores new ones, so a layout or feature TikTok starts testing on your account doesn't show up out of nowhere. If something in TikTok stops working, turn it off so the fix can reach you. It starts off. The switch has been in the patches since 0.81.0 without a note here.
* Hushfeed moves to TikTok 47.9.3, and only that one. 47.8.3 isn't supported anymore. Get the 47.9.3 bundle or APK from APKMirror and patch it with your usual signing key.

### Bug Fixes

* With `Copy the link with one press on Share` on, the Share button's screen reader label says it copies the link as soon as a video shows. Before, it kept TikTok's usual Share label until you'd pressed the button once.
* Searching for a product no longer logs an error, or shows an error toast with diagnostic logging on, when TikTok or the videos themselves mark every result on a page as an advert. The page still shows as TikTok sent it, and the diagnostic report says why. A page where every card carries an advert's shape still counts as an error, since that points at a broken check.
* On a tablet held sideways, opening a profile from search or a picture in the comments no longer flips the screen to portrait. The new `Turn profiles and comment pictures on tablets` patch has both turn with the rest of TikTok wherever TikTok's own check lets its main screen turn. Phones aren't affected (#490).
* With `Translate button in comments` on, the suggested search at the top of the comments stops before the translate button instead of running under it (#479).
* `Translate button in comments` now offers the restart button when you flip it. TikTok keeps one comment sheet for the whole feed and only checks for the button when it builds that sheet, so the change waited for a restart anyway.
* `Remove feed ads` takes another kind of search ad out of the results. Some search ads carry their video tucked inside the card rather than on it, and TikTok itself doesn't call them ads when asked, so they stayed in the grid (#484).
* With `Floating bottom bar` and `Hide the bottom tab names` on, the bar lines each tab up by its icon, and an empty box inside a tab doesn't count as the icon anymore. TikTok's Create tab can carry one, and lining up by it could leave the + sitting higher than the other icons (#474).
* TikTok doesn't freeze and crash anymore with thousands of offline videos saved. Every few minutes TikTok checked how many saved videos were still unwatched by loading all of them, and with a big `Custom offline videos limit` that filled its memory. It asks the database for the number now (#482).
* With `Slide to change the hold speed` on, pulling down to lock keeps the speed the bubble shows on every video. Once a lock carried its speed into the next videos, TikTok counted each of them as locked already, so a slide and a pull there unlocked the video and dropped it to 1x instead. A pull without sliding still unlocks (#485).
* `My watch history` is up to date when you come back to it from a video you opened in it. It used to show the list from before you left until you closed and reopened it.
* The checklist under `Hide Settings and privacy rows` now names the rows the way TikTok 47.9.3 shows them, in the same order as the page, and it has the Visibility and Interactions rows too, like Blocked accounts, Mentions and Direct messages. Before, those showed up under made-up names like "Shared links", and a few others still had their old labels, like Inbox mode for what's now Inbox & Messaging. In German, Italian, Russian and five more languages, Family Pairing now has TikTok's current name too (#244).
* With `Bottom bar height` on anything but TikTok default, the tab icons no longer sit on top of their names. TikTok pads its tabs differently once the bar's room isn't the size it expects, and the new height counted as unexpected, so the icon and the name got pushed into each other. On a taller bar they keep the same gap as on TikTok's own bar now. On a shorter one they shrink a little with the bar, so the selected tab's outline still fits around them.
* With `Bottom bar height` on Tall or Taller, the search strip at the bottom of a video no longer slides under the bar, and on Short or Shorter it no longer floats above the bar with a gap. The caption, the strip and its progress line keep TikTok's distance from the bar at every height now.
* TikTok no longer crashes a few seconds after launch on some phones with "Final field cannot be written to". The Feed filter's check on videos TikTok saved for later wrote a value TikTok had marked read-only (#472).
* With `Log diagnostics` on, Hushfeed settings no longer log a failure for the App icon row each time the page opens or refreshes. It stays out of the diagnostic report, and `Show failures on screen` doesn't pop an error for it anymore. That row saves nothing, so it was never a missing setting.
* `Copy quick report` puts the report together in the background, so the settings page no longer stalls while it reads saved crashes. The other patch bundles line is filled in on the first copy too, where it used to ask you to copy again.
* Native crash lines in the diagnostic report keep their function names. A name like `HttpNetworkSession::GetSocketPool` read as a session value and was blanked.
* The Feature gate lab's list of TikTok settings is right where TikTok's code branches. A few entries were named after a setting loaded on another path, or showed another setting's default, and some settings read after a jump weren't listed at all.
* `Show account country` and `Block this commenter` show up when you hold a comment on accounts where TikTok is trying out its newer share-style comment menu. That menu never got the rows. With either switch on, TikTok opens its regular menu instead, and the share button on comments stays (#417).
* With `Keep the middle unstretched` on, search results play in the app's window like the feed does. A search video on a layer of its own used to leave every video cropped and stretched until the next restart (#468).
* With `Keep the middle unstretched` on, a video's cover picture keeps the same size as its video. When TikTok played a video on a layer of its own, the cover could still take the whole screen, so it showed at the wrong size and flickered as the video replaced it. Once that happens the video and its cover are both cropped and stretched evenly, and the diagnostic report says so (#468).
* Searching the settings for `SIM country preset`, or just "preset", finds that row now. It used to find nothing.
* With `Auto-advance videos` and `Keep playing in the background` both on, a creator's videos keep coming after you start one from their profile and leave the app. TikTok used to play that first video and stop. `Auto-advance session limit` counts these too, and screen-time holds stop them the same way (D292).
* A copy made with Morphe's `Clone app` can log in with the default selection now. `Run beside the store app` is part of Simple mode, and it does nothing on a copy that keeps TikTok's own package name. Without it, TikTok's servers wouldn't give the renamed copy a device ID, so every login said you'd hit the maximum number of attempts (#455, #284).
* The date and length on profile grids don't get cut in half anymore. The label's bar now grows when it needs a third line (#449, #462).
* Patching no longer stops at `Settings` when TikTok's Open Debug row can't be found. You lose only the Hushfeed row in TikTok's settings, and holding Home still opens the page (#460).
* `Save episodes` loads a mini drama's episode list again. It used to stop at "Couldn't load the episodes" (#463).
* The `Save episodes` list goes past the free episodes of a drama you haven't unlocked, and saving one of those gets the whole episode. TikTok's list sends those episodes without their video, so Hushfeed asks for each one on its own instead of stopping at "This video isn't available as a complete file" (#463).
* When TikTok's server turns down every copy of an original photo, `Download original photos` saves the copy TikTok shows on screen instead of stopping at "None of the photos could be saved" (#464).
* With `Hide suggested accounts` on, following someone doesn't leave an empty Suggested accounts box on their profile anymore. Turn on `Keep suggestions on profiles` if you'd rather keep that row while the other suggestions stay hidden (#462).
* `Play original audio` also covers videos TikTok dubs with a whole second copy of the video, which is how some mini dramas get theirs. Saving one of those with the switch on keeps the original sound too (#463, #444).
* The note on the `White on black`, `Black on white` and `Material You` app icons, and on themed icons, has clean round edges now. TikTok's own note has dents that its colored echoes normally cover.
* `Keep captions in Clear display` shows a video's first caption right away, sits near TikTok's own caption spot when it hasn't seen one yet, and stays above the progress bar (#456).
* The country and date line doesn't get cut off anymore when you open a long caption, and the caption above it keeps every line after you open or close it with more and less (#457).
* `Show the country and date under the caption` keeps the two together on photo posts and on videos with no caption. With no caption they go right under the creator's name (#453).
* A sorted profile grid loads up to 1,000 videos on its own before it sorts, up from 300, so a long profile's oldest and longest videos make it into the order. On a long profile that takes around 35 seconds. Tap the loading grid to see the order it has right away, and your scrolling loads the rest. A slow connection stops after 45 seconds the same way. The notes under the profile and sound page sort settings say 1,000 now too, where they still said 300 (#180).
* With `Dark LIVE panels in dark mode` on, the Unmute and Remove buttons in a LIVE's Muted and Blocked lists show their label in white. The buttons are a see-through gray on the dark sheet and the label stayed dark gray on them, so you could barely read it (#362).
* With `Dark LIVE panels in dark mode` on, every row of a LIVE's Muted, Blocked and Moderation lists stays readable as you scroll. Rows the list brought in while scrolling kept their dark gray text on the dark sheet, and the readable ones seemed to jump around as the list reused them (#362).
* With `Dark LIVE panels in dark mode` on, an outlined button on a LIVE settings page gets a white outline with its label inside it. The white filled the whole button, so the Moderation list's buttons showed up as blank white boxes (#362).
* With `Dark LIVE panels in dark mode` on, the "Find an open guest spot" bar under a LIVE guest's card reads light on a dark gray bar. TikTok always draws that bar in its light colors, so its text and arrow were black on the black sheet (#362).
* With `Dark LIVE panels in dark mode` on, a pinned comment's Pinned and timer tags sit right on the video again, the way they look with the switch off. They still had pale see-through pills behind them, because the comment's rows took the colors meant for the dark panels (#362).

### Build

* The Settings patch marks itself applied in one place for TikTok and TikTok Lite, after the last of its changes went in. Lite's half used to do it on its own, which broke the check that every patch does that last, and that check had failed since Lite support came in.
* The GitHub release notes leave out the Build changes and the What was checked list now. Build changes are still listed here in the changelog.
* The build runs on Gradle 9.9.1, which fixes the three Gradle security advisories published on November 10. The wrapper jar and the distribution checksum come from services.gradle.org.
* The patches are built with Morphe patcher 2.5.0, the one stable Morphe Manager 2.7.0 and morphe-desktop 2.3.0 ship. Bundles from now on need Manager 2.7.0 or newer, and the README and the bug form say so.
* Patching for a phone, the full patch check and the release tools work again now that some patches also name TikTok Lite. They read TikTok as the target because every patch names it, and Lite's versions no longer count. Before this they stopped with "Expected one compatible package".
* The register check that runs after patching accepts the 47.9.3 APK. It still expected 47.9.2's checksum, and moving to a new TikTok build now swaps that checksum along with the version.
* The scripts that move the patches to a new TikTok build are in `scripts/retarget/` now. `retarget.ps1` takes the old and new fixture folders and runs the whole renaming pass, and concepts/patch-development.md says how to read what it reports.
* `Custom offline videos limit` stops the patch with an error if TikTok ever puts a branch between its clean-up answer and the return the patch rewrites. The check for that never matched an if or a goto before.
* The README's advice for a 32-bit Manager now says to patch the bundle and leave out the patches you don't need. It used to say every patch fits once AMOLED dark theme's `Switch in Hushfeed settings` is off, which came from 1 GB tests on a computer. On a phone running a 32-bit Manager 2.7.0 (1.5 GB for the patcher), TikTok 47.9.3's APK ran out of memory about halfway through every patch with that option on or off.

## 0.83.0 (2026-11-17)

### Features

* Hushfeed moves to TikTok 47.8.3, and only that one. 47.7.3 isn't supported anymore. Get the 47.8.3 bundle or APK from APKMirror and patch it with your usual signing key so your login and settings come along.
* You can switch the home screen icon from Hushfeed's settings now, without patching again (Discussion #114). Turn on `Pick the icon in Hushfeed` in the Custom launcher icon patch and an `App icon` row shows up under Appearance with every icon style, plus Your icon if you set a picture or a background color. Needs Android 8 or newer. Some home screens drop the icon when it changes, so if yours does, add TikTok back from the app list.
* `Liquid glass when held` makes the glass lens on the main feed's tabs react to your finger, the way the iPhone's tab bar does. Hold a finger on the tabs and the lens swells, then it wobbles back when you let go. With `Blur the video behind the bar` on Android 13 and up, the video under the lens bends harder while you hold it and splits into a little color at its edge. It works with or without `Slide across the tabs` and sits under `Glass lens on the current tab`.
* `Tap a video to remove it` (under Clean up your account on the Privacy page) turns a tap in your own Liked videos, Favorites or Reposts into a removal. The video dims while TikTok takes it back, then leaves the grid, and nothing opens. Other people's profiles and your own videos open as usual. It's off by default. (#401)
* `Remove all comments` and `Remove selected comments` are new on the Privacy page, under Clean up your account (#442). The first deletes every comment you've posted, one at a time with a short pause between them, and shows a count with Stop while it goes. The second opens your comment history so you can tick just the ones you want gone. Either way you get a few seconds with Cancel before anything is deleted.
* `Play original audio` plays mini dramas and other videos in their own language instead of the AI dub TikTok picks for your app language (#443). Captions and translations stay as they are, so you can keep TikTok in your language. Turn it on in Hushfeed settings > Playback. It's off by default.
* `Swipe left` has a new choice, `Save to a collection` (#445). A left swipe on a video opens TikTok's own popup for saving it to one of your collections, the same one you get by holding the Favorites button, so you never land on the creator's profile by accident. It works in Clear display too, where the buttons are hidden. Pick it under Hushfeed settings > Feed screen.
* `Group likes per comment` gives each comment or video people liked one row in the Inbox's Likes list, with everyone who liked it counted. TikTok's server only bundles the likes that come in close together, so a comment that keeps getting likes used to fill the list with rows like "A likes your comment" and "B, C and 5 others like your comment". Each row now sits where its newest like is, and older pages fold into it as you scroll. It starts off, sits under `Expand activity list` in Hushfeed settings > Inbox and applies the next time the Likes list loads. Thanks to @X-15 (#446).
* `Split activity list` turns the Inbox's Activity page into two of TikTok's own lists, your newest comments and replies on top and likes below, each scrolling and loading on its own, with the same Like and Reply buttons on each comment. TikTok mixes both into one list and puts likes it ranks as priority in front, so a reply to you could sit below twenty likes. The bar between the two lists stays put. Its ⇅ swaps which list is on top, its ✕ hides whichever list is below until the `Show` bar at the bottom brings it back, and Hushfeed remembers both. The Activity menu still works. Pick Likes, Comments or Mentions to see just that list, and Activity to get the split back. With `Search loaded activity` on, each list gets its own search bar. It starts off, sits under `Expand activity list` in Hushfeed settings > Inbox and applies the next time the page opens. Thanks to @X-15 (#447).
* Picked photo posts can come out as one video. With `Save photo posts as a video` on, pick two or more photo posts on a grid and tap Save, and you're asked whether you want one video or one per post. One video plays each post's photos in the order you picked them, each with its own sound, and any videos you picked still save on their own (#430).
* `Offer full screen in more LIVEs` gives LIVEs streamed from a phone the full screen button TikTok keeps for LIVEs from a computer or a shared screen. TikTok still shows it only when the stream is wide, and a tap turns the room sideways to fill the screen (#57).
* `LIVE name alerts` tells you when your name comes up in a LIVE. It catches chat lines that mention you or type your name, and in a room with captions on, your name said out loud. With TikTok's notifications on you get a notification that vibrates, and with them off a banner shows in the room. Your handle and TikTok name are always listened for, and `Names to listen for` adds the other names people call you. On Android 13 and newer, `Listen for your name` also listens to the LIVE's sound through your phone's own speech recognition, so a name said out loud counts in rooms without captions too. In a LIVE you're watching unseen, that listening starts once you tap the eye. They all sit under `Auto tap speed` in Hushfeed settings > Playback, with `LIVE controls` patched (#424).
* `Watch LIVEs unseen` keeps you off the viewer list of the LIVEs you open, so the host doesn't see you come in. The LIVE stays open and keeps playing while you're hidden, and doesn't skip ahead to the next one. A crossed-out eye in the room means you're hidden, and a tap on it lets that host see you until you close TikTok. It starts off and sits under Ghost mode in Hushfeed settings > Privacy (#420).
* Diagnostic reports get an `IMAGE LOADS` section. It counts the images TikTok fetched from each server since it started, how many of them failed and why, so a report can show what's behind covers and avatars that stay gray. Only the server's name goes in, never the image's address (#415).
* `Crop and stretch to fill the screen` covers the whole screen with a bit of both. It crops half as much as `Fill the screen with the video` and stretches half as much as `Stretch the video to the screen`, so neither one stands out. Turn it on in Hushfeed settings > Playback (#421).
* `Keep the middle unstretched` covers the whole screen and leaves the middle of the video at its own shape, so faces in the middle look normal. A little comes off each side, and the rest of the gap is made up along the top and bottom, stretched least where they meet the middle. It needs Android 13 or newer and asks for a restart, and until TikTok restarts it crops and stretches like `Crop and stretch to fill the screen` (#421).
* `Caption spot in Clear display` lets the caption you keep in Clear display sit lower, near the bottom, instead of up where TikTok puts it to clear the description. Clear display hides the description anyway, so the line doesn't have to float over an empty gap. `Caption height in Clear display` lifts it from whichever spot you pick. It's under `Keep captions in Clear display` in Hushfeed settings > Interface (#428).
* `Share the video after a save` opens Android's share sheet with the file as soon as a video is saved, video stories included, so you can send it straight to WhatsApp, Telegram or any other app without digging through your gallery. Photo posts you save as a video count too. Picked videos saved together still get the usual notice. It starts off and sits under `Show download progress` in Hushfeed settings > Downloads (#423).
* `Long-press Profile for Activity center` opens TikTok's Activity center when you hold the Profile tab, so your watch history, comments and time spent are one press away. A tap on Profile works as before, and while `Long-press Profile for Watch history` is on, that one keeps the press. If TikTok hasn't given your account an Activity center, the press opens Settings and privacy instead (#425).
* `Look up a commenter's country` adds Show account country to the menu you get by holding a comment. Tap it and you'll see where TikTok says that account is based. TikTok keeps that to itself for most accounts now, so you'll usually get the country its latest videos were posted from instead. The answer pops up at the bottom, and with `Show where commenters are from` on, that account's comments show it from then on. `Account country on profiles` puts the same lookup on a profile's share sheet as an Account country button. Both start off (#417, #201).
* `Hide the summary on LIVE previews` takes away the AI Summary card TikTok puts at the bottom of a LIVE in the feed, the one that sums up what the stream is about. Some LIVEs get a newer style of that card, and the switch hides that one too. It starts off and sits under `Hide the Service+ row under LIVE previews` in Hushfeed settings > Playback, with `LIVE controls` patched. Pausing Hushfeed shows the card again (#418).
* `Stretch the video to the screen` is a third choice under Playback, next to Fit and Fill. It covers the whole screen without cropping anything by making the video a little taller or wider. Videos far from your screen's shape stay as they are, so a landscape video never gets squashed into a tall one. It starts off, and turning it on turns the other two off (#406).
* `Hide Settings and privacy rows` takes TikTok's own rows you never use off its Settings and privacy page, like Ads or Shake to report. Tick them in the checklist under `Hide the Hushfeed row` in Hushfeed settings > App and they're gone the next time that page opens. A section that loses every row loses its title too, and pausing Hushfeed brings them all back (#244).
* `Show message times` puts the time each message was sent under it in a chat, in small gray text below the bubble. TikTok only shows a time above a message that comes after a gap. It starts off and sits under `Turn off swipe to reply` in Hushfeed settings > Inbox.
* `Glass Stories button on Following` swaps the flat gray Stories button at the top of the Following feed for glass with round ends, and on Android 12 and up the video behind it shows through blurred. It starts off and sits under `Hide the LIVE row on Following` in Hushfeed settings > Feed screen. Turning it off or pausing Hushfeed brings TikTok's own button back (#409).
* `Hide search result tabs` takes tabs you never use off the strip above search results. Tick Shop, LIVE, Places or any other tab TikTok shows you and it's gone from every search, while Top always stays. The checklist sits under `Hide TikTok Shop in search` in Hushfeed settings > Feed filter, and it shows each tab by name in your settings language.
* `Delete watched offline videos` clears the offline videos you've already watched every time TikTok starts, so the next download fills their spots with new ones. A video counts as watched once it's been on screen. It starts off, sits with the offline rows in Hushfeed settings > Downloads, and shows how many unwatched videos you have left.
* `Bottom bar height` makes TikTok's bottom bar shorter or taller, in five steps from Shorter to Taller. Videos and the other tabs make room for it at the new height. It sits under `Bottom bar icons` in Hushfeed settings > Feed tabs and takes hold after a restart.
* `Hide profile tabs` takes tabs off the strip above a profile's videos. Tick Videos, Reposts, Liked videos, Favorites, AI theater, Shop or any of the others and they're gone from every profile you open, yours included, so you can keep just Favorites and Liked if that's all you swipe between. With Videos hidden a profile opens on the first tab left, and at least one tab always stays. The checklist sits under `Hide profile shortcuts` in Hushfeed settings > App and takes hold after a restart (#392, #399).
* `Fix Spotify login` gets Add to Spotify past its sign-in. The Spotify app won't link a patched TikTok, so you now sign in on Spotify's own page inside TikTok and it links your account from there. It's on as soon as you patch it in, with no switch.
* The settings screen now comes in Arabic, shown when TikTok runs in Arabic. It's a first pass, so corrections from Arabic speakers are welcome (D307).
* `Video download codec` picks which codec a saved video comes in when TikTok has the same quality in both. Automatic keeps H.264, which nearly every player opens. HEVC first saves the HEVC copy, which is often sharper since TikTok can send its H.264 at a lower bitrate. H.264 only never saves HEVC, for older players and TVs. It sits under `Video download quality`. Thanks to @Tegar30 (#400).
* `Pick which stories to save` lets you save more than one of someone's stories at once. With it on, saving a story opens a checklist of their stories with the one you're watching already ticked, and a story you held to save waits, paused, until the list closes. Tick the others you want, or Pick all, and they save together with one progress count. TikTok loads a person's stories a few at a time as you watch, so the list says how many are still to come. It starts off and sits under `Save a story from its share sheet` in Hushfeed settings > Downloads (#393).
* `Check for already-saved videos` now covers the photo posts TikTok saves by itself too, on Android 10 and newer. That's live photos, plus still photos while `Download original photos` and `Save photo posts as a video` are both off. Save one twice and you get Open or Save again first, and the post gets its ✓ on profile grids like the rest (#197).
* `See-through status bar` now also works on videos you open from search, a profile or your Liked and Favorites. A new `Shade behind the status bar` puts a soft dark fade behind the clock and icons so they're still easy to read over a bright video. It's off to start with and sits right under `See-through status bar` (#407).
* `See-through bottom bar` runs the video all the way down under the gesture bar now. The feed used to stop just above it, so on phones with gesture navigation the handle sat on a black strip. The tabs, the caption and the buttons stay where they were. With `Fill the screen with the video` on, a video opened from search, a profile or your Liked videos goes under the gesture bar too, and its comment bar stays put (#408).
* `Export comments` now loads every reply under the comments first, so you don't have to open each thread by hand anymore. While it works, the count beside the buttons shows how many replies have come in and the button you tapped turns into Stop. Stopping, or closing the comments, saves what's loaded so far. The message after the export says when some replies didn't load, and a JSON file marks it with `replies_complete`. It stops at 3,000 replies. Every reply now sits right under its comment in the file, even ones you opened after scrolling further down, and if you leave TikTok while replies load, the save screen opens when you come back.
* Favorites grids get their own order. `Sort loaded videos on Favorites grids` starts at `Same as profile grids`, and the sort button on a Favorites grid now changes only that order, so Liked and your profile keep theirs. It sits right under the Liked row (#180).
* Collections you make inside Favorites can be sorted too. `Sort loaded videos in collections` starts at `Same as Favorites grids`, has the same orders, and a collection gets the sort button in its corner, which changes only the collection order. Open a video from a sorted collection and swiping up follows that order. A video pinned on its creator's profile sorts in with the rest there, and the collection's own top rows stay where they are (#180).
* `Show the country and date under the caption`, next to `Show the country as a flag`, puts the creator's country and the post date on a line of their own right below the caption, so the row with the name stays short. The line uses the same small print as the date, exact times and the saved mark included. Photo posts get the line too, and a post with no caption keeps both in the row. Turn it off and both go back where they were (#410).
* `Glass lens on the current tab` works on any bottom bar now, the glass one and every other style. Turn it on with whatever bar style you use, TikTok's own included, and the bubble sits behind your tab. `Slide across the tabs` and `Haptics on the tabs` come along with it. On a white bar the lens turns a soft gray so you can still see it, and TikTok's own bar color stays underneath (#416).
* The small window from `Keep watching in a small window` has previous and next buttons on both sides of play and pause, so you can move through the feed without opening TikTok. An arrow dims when there's no video that way. A tall video's window is too narrow for three buttons, so it shows play and next until you make it bigger. Leave a LIVE with the switch on and it keeps playing in TikTok's own small window, which TikTok hardly ever offered before. It works on tablets and foldables too, and on phones TikTok has mistaken for a tablet, which it used to leave out. When `Record LIVEs you watch` is on, that window gets a Record button next to its play and pause. Tap it again to stop, and the recording saves like one started from the room (#413).
* Feature Gate Lab has a `Visual search on paused videos` preset from Japan's builds. It turns on the search tag TikTok puts on things in a paused video, which opens its visual search. Like the other presets it needs the Lab's overrides switch and a TikTok restart, and TikTok's server still decides which videos get a tag (#98).
* `Day before month` writes the date by the creator's name day first, so 09-29 reads 29.09 and an older video's 2024-03-07 reads 07.03.24. Ages like 2d ago stay as they are. With `Show the time to the second` on, that date goes day first too, like 29.09.26 with `Short date` or 29 Sep 2026 without. It starts off and sits under `Short date` in Hushfeed settings > Interface (#438).
* Hushfeed's buttons on videos can be smaller or bigger now. `Size of the buttons on videos` goes from Smallest to Large, and `Line them up over the right column` stacks them above TikTok's own buttons on the right, starting over the avatar, so they move with that column instead of staying where you dragged them. Both sit right under the buttons in Hushfeed settings > Interface. `Hold TikTok's save button to download` makes a press and hold on TikTok's own save button save the video with your download settings, while a tap still adds it to Favorites. It sits under `Hold speed on Favorites` and needs `Long-press controls` and `Advanced downloads` patched (#433).
* `Settings theme` keeps Hushfeed's own settings and pop-ups dark or light whatever mode TikTok is in. `Match TikTok` is the old way and stays the default, while `Always dark` and `Always light` hold that look. The row is on the first page of Hushfeed settings, under `Pause Hushfeed`, and the page repaints as soon as you pick (#434).
* `Size of the LIVE buttons` makes Hushfeed's Record, Auto tap, Block and eye buttons in a LIVE room smaller, so they stop covering the room's own buttons on a small screen. Pick Small or Smallest in Hushfeed settings > Playback, under `Auto tap speed`. Normal keeps the size they've always had (#359).
* `Hushfeed language` shows Hushfeed's settings and messages in the language you pick, even when TikTok and your phone are set to another one. Each language is listed in its own name, and `Match TikTok` keeps the old way and stays the default. It's on the first page of Hushfeed settings, under `Settings theme` (#431).
* `Fill a tall screen instead`, right under `Fit the video to the screen`, gives a folding phone both looks. The tall front screen gets cropped to fill like `Fill the screen with the video`, while the big screen opened up (or a phone turned sideways) keeps the whole video. It switches as you fold and unfold (#345).
* `Save episodes button in the share sheet` puts Save episodes in the share sheet of a mini drama episode (#444). Tap it and you get that drama's episodes as a list, with the one you're watching already checked, so you can pick the ones you want and save them in one go. An episode you haven't unlocked only saves the short preview TikTok sends, and its row says so. Turn it on in Hushfeed settings > Downloads.
* `Hide LIVEs from accounts you don't follow` clears the LIVE circles TikTok mixes into the Inbox's stories tray from people you don't follow. LIVEs from accounts you follow stay put. `Hide the Widget circle` drops the circle at the end of the tray that pitches TikTok's home screen widget, and the widget itself keeps working. Both start off and sit under `Hide On this day` in Hushfeed settings > Inbox (#449).
* `Hide view counts on profile grids` takes the view count and its little play icon off every video on a profile grid. If you've turned on dates, lengths or the engagement rate for grids, they move up into that spot. It starts off and sits under `Show video length on profile grids` in Hushfeed settings > Feed screen (#449).

### Bug Fixes

* TikTok no longer closes when it asks your screen for a slower refresh rate. `Keep the screen's refresh rate` had caught its own change of the rate along with TikTok's, so the first time TikTok asked, Hushfeed kept handing the request back to itself until TikTok crashed, with the switch on or off. TikTok doesn't ask on every phone, which is how it went unnoticed.
* On TikTok 47, switches that work by changing one of TikTok's own settings reach the copy TikTok reads again. TikTok 47 keeps those settings twice and reads almost all of them from the second copy, which Hushfeed didn't look at. That covers `Keep the Favorites tab`, `Use non-personalized search`, `Show the progress bar thumbnail` and `Stop the blink under the bar`, and lets `Keep the middle unstretched` work there. Feature Gate Lab rules on those settings take hold too (#448).
* `Hide surveys` catches the Not interested and Interested buttons under a video's description again when TikTok draws them from one of its templates, which got past both of the old checks. The diagnostic report also names what type each feed component was (#439).
* With `Open the comments at full height` on, TikTok's faded search icon no longer sits on top of the X that closes the comments. That icon belongs over the small video TikTok shows above the comments, and at full height there's no video up there for it (#435).
* The Advanced downloads description sent you to Downloads for `Show the save button on videos`, but the switch is in Feed screen under Buttons on videos. The description says where it is now, and Downloads has a row that takes you straight to it. Searching settings for "download button" finds it too (#299).
* The "Saving video" message doesn't sit on top of the saved banner anymore. It still did when another message was waiting behind it, like the sound's with `Save the sound as well` on. Where the sound went, and the notes about a watermarked copy or a possible second copy, are lines on the banner now (#299).
* With `Stretch the video to the screen` on, the still picture TikTok shows before a video starts gets stretched the same way as the video. It used to show a different shape and flick when the video took over (#421).
* With Ghost mode on, stories you watched stay watched after you close and reopen TikTok, in the inbox and on profiles. TikTok never heard you watched them, so their rings used to light up again once TikTok forgot the play (#427).
* `Show where a video was posted` no longer shows FAKE-AD on ads. TikTok gives ads a made up country, so only a real two-letter country shows now, and an ad's never gets remembered for that brand's comments (#410).
* With `Lock the hold speed with a pull down` on, pulling down while you hold the side of a video locks the speed again. The feed took that pull as a scroll back to the last video, or as a refresh on For You, and the hold ended before the lock could catch it. `Slide to change the hold speed` keeps its slide the same way, so a long slide no longer scrolls the feed out from under you (#422).
* With `Let other apps play until a video starts` on, backing out of a video you opened from a chat gives your music back as fast as leaving the feed does. It used to stay paused for about two seconds (#283).
* With `Stop video looping` on, the screen turns off on its usual timeout again once a video ends. TikTok keeps the screen lit for as long as the feed is open, so a phone left on a finished video never went dark. It stays on while anything plays (#414).
* Saving a photo post you've already saved now says the photo post is already saved, and a photo story says the story is. The choice to open it or save it again used to call it a video, even when you'd saved it as photos (#197).
* `Turn off haptics` also quiets Hushfeed's own buzzes now. Holding the For You, Home, Inbox or Profile tab and dragging the block button still vibrated with the switch on.
* `Fold long comments` folds comments that TikTok already cuts with its own "... more". Those used to stay at TikTok's six lines. Now our more opens TikTok's cut text, and TikTok's more opens the rest.
* When `Pause before the feed` or the daily hold comes up, TalkBack moves to its title and reads it. Coming back to TikTok from the home screen, TalkBack used to land on the Home tab and never said what was covering the feed. Once you've moved on to a button or a tab, pulling down the notification shade won't send you back to the title.
* `Stop analytics and tracking` now says it lets through the settings TikTok downloads to check its own requests. You'll still see that download in a network capture with the switch on, since TikTok's request checks read from it (#379).
* `Block location` also stops TikTok's own location lookup. Besides the phone's location services, TikTok asks location-v6.tiktokv.us, which works out where you are from your connection, and that request still went out with the switch on. With the switch on it's sent to your phone itself now, so it never leaves it (#379).
* In Simplified Chinese, the Lab's Apply button said 申请, which reads as applying for something. It says 应用 now.
* With a password on `Network proxy`, the small relay TikTok signs in through only connects to the domains TikTok uses. Another app on the phone could reach it while TikTok was open and send its own traffic through your proxy. Now it gets turned away.
* `Hide the Hushfeed row` only takes the row out of Settings and privacy while a hold on For You or Home opens Hushfeed settings. Hiding the feed tab strip or pointing For You at your watch history used to leave no way back in. Now the row stays until a long press works again (#244).
* `Fill the screen with the video` leaves wide and square videos whole. On a tall phone it used to zoom them in until they covered the screen, so you only saw the middle of a landscape video. Tall videos still lose the black strip under them (#394).
* `Foldable split comment view` puts comments beside the video after you unfold with TikTok open. TikTok rebuilt the feed for the wider screen but still reported the folded width, so comments kept opening over the video until a restart. Folding back now drops the side panel too (#398).
* A translated comment could still land in the wrong row when you scrolled fast. TikTok fades a translation in a moment after it arrives, and if the row got reused for another comment in that moment, the old comment's text was written over the new one. The fade is now called off when the row moves on (#383).
* Patching a TikTok APK that was compiled apart from the supported one stops right away with a message naming the file to get. APKMirror added one on November 12, the 47.7.3 APK marked arm64-v8a alone, and eight patches failed on it while others hooked the wrong code (#402).
* Two parts of TikTok reading the same new batch of feed videos at once could both run the feed filter on it and both rewrite it, and the second rewrite could crash TikTok while it was copying that batch. The filter now handles one batch at a time, so the second read finds it already done. Thanks to @Tegar30 for spotting it (#400).
* `Auto tap` in LIVE rooms with guests keeps its taps off the guests' seats. In a grid of guests, a tap on any seat opened that person's card or the gift panel and stopped the tapping, so now it taps the open room just above or below the seats instead (#335).
* `Foldable split comment view` works in a desktop window too, like TikTok on a Googlebook or Chromebook, in DeX or in Android's desktop mode. Those windows count as sharing the screen with other apps, so comments always came up from the bottom there, however wide the window or low the minimum width. Now the window's width decides, and dragging it across the minimum width switches the layout. Split screen still leaves comments to TikTok (#405).
* `Fill the screen with the video` reaches the bottom on videos you open from search, a profile or a grid too. The comment bar under those videos kept a solid black strip, so filling changed nothing there. Now the video runs all the way down behind the comment bar, and the caption and buttons stay above it (#406).
* `Blur the video behind the bar` lets go of a video once the pill isn't over it. Scroll slowly and the pill used to keep a blurred piece of the last video until the next one started playing. Now it goes back to plain glass right away (#408).
* Hushfeed settings and the Lab scroll on under the gesture bar instead of stopping at a solid band above it, and the last row still scrolls clear of the bar (#408).
* With `Dark LIVE panels in dark mode` on, the Blocked, Muted and Moderation lists in a LIVE's settings show their title, back arrow, help icon and Quit button in white. TikTok paints those in a fixed dark gray, so they almost vanished on the dark sheet. With `AMOLED dark theme` on, those lists are black now, like the Settings sheet they open from. They stayed gray unless you'd opened the LIVE from search (#362).
* With `Dark LIVE panels in dark mode` on, the tip that points at the creator's message button keeps its dark text on white. It had gone white on white (#362).
* With `Dark LIVE panels in dark mode` on, a host's pinned comment looks the way it does with the switch off, its Pinned and timer tags included. Those tags came out in other colors over the darkened room (#362).
* With `Dark LIVE panels in dark mode` on, the Rose card that comes up the first time you tap a LIVE's quick gift reads white on its dark card. Its title and text stayed dark, so they almost vanished. The Request to join as a guest sheet goes black too, where its light text sat on a white sheet (#362).
* With a color picked in `AMOLED dark theme` and `Dark LIVE panels in dark mode` on, the box behind the delete key in a LIVE room's emoji picker takes that color too. It was the last spot in the picker still showing TikTok's own dark gray (#329).
* The block button and Hushfeed's other feed buttons go back to their spots after you close the picture-in-picture window and open TikTok again. They used to stay bunched up in the top corner over the feed tabs until you restarted TikTok (#413).
* The next and previous buttons in the picture-in-picture window play the video they move to. It used to sit on its first frame with no sound, and play and pause still went to the video you left. A LIVE in the way gets skipped, since it can't play in that window (#413).
* The Lab's `Scrolling comments on videos` preset now tells you where to look. TikTok only allows them on some wide videos, and those get an Add one-liner button under the video and a one-liner bar in full screen. The old note just said most videos stay the same (#98).
* `Show the time beside the progress bar` counts all the way to the video's length at the end. TikTok reports where a video is a few times a second, and the last report before the end came up to a third of a second short, so a 15 second video read 0:14 / 0:15 as auto scroll moved on and looked cut off a second early (#432).
* `Keep captions in Clear display` keeps the caption on screen after you swipe to the next video with Clear display still on. It only stayed on the first video you cleared, because TikTok clears the next video a moment before it says that video is playing (#428).
* `Floating bottom bar` and its glass look go pale where TikTok turns its tabs black, like on Home's Community grid. The dark pill used to stay put there, so the black icons sat on a gray smear. Now the pill and the glass turn white with a thin dark edge, the lens behind your tab goes gray to match, and they go dark again as soon as you're back on the videos (#436).
* `Stop analytics and tracking` also points TikTok's Orbu telemetry hosts, like proxy.telemetry, back at your phone, so their lookups never leave it. TikTok still looked them up on 47.7.3 with the switch on (#379).

### Build

* The patch tests that don't read the extension run in eight groups now, one per area (feed, playback, player, sharing, messages, look, the rest of the app) plus one for the tests that read the whole source tree. An area's classpath holds only the patch classes its tests reach, and its inputs only the sources they read. Change a patch and Gradle reruns the groups whose tests reach it and the shared one, while the rest stay up to date. An edit to Hide profile tabs took 14 minutes instead of the full run's 39. Settings and navigation code reaches every group, so an edit there still reruns all of them. A full run still runs every group, and a group that finds no tests on a full run fails it.
* The patches are built with Morphe patcher 2.4.0 now, so the next bundle needs Morphe Manager 2.6.0 or newer, or morphe-desktop 2.2.0 from a computer. Older Managers won't load it.

## 0.82.0 (2026-11-12)

### Features

* Hushfeed now supports TikTok 47.7.3, and only that one. 47.7.2 isn't supported anymore. Grab the 47.7.3 bundle or APK from APKMirror and patch it with the same signing key, so your login and settings carry over.
* Hushfeed builds on Morphe patcher 2.3.0 now, so it needs Morphe Manager 2.5.0 or newer, or morphe-desktop 2.1.1 on a computer. Older Managers refuse the bundle.
* `Jump to a date on Liked grids` puts a button in the Liked grid's top corner. Pick a year, then a month or the whole year, and your likes start there, so older ones load without scrolling through everything newer. Newest likes in the same menu goes back. It starts off and lives in Hushfeed settings > Feed screen, under the grid sort rows (#350).
* `Show where commenters are from` also checks the country field on a commenter's account, and uses it only when it holds a two letter code (#201).
* `Long press on Profile opens my watch history` makes holding the Profile tab show the watch history kept on your phone, so the long press on For You can keep opening Hushfeed settings. A tap on Profile works as before. It starts off, sits under `Keep my own watch history` and needs the `Feed tab navigation` patch (#172).
* `Long-press Profile to switch accounts` brings back holding the Profile tab to pick another of your accounts, for accounts where TikTok left that hold out. A tap on Profile works as before, and while `Long-press Profile for Watch history` is on, that one gets the hold. It starts off, lives in Hushfeed settings > Feed tabs and takes a TikTok restart (#388).
* `Discover in the bottom bar` puts Discover where Friends sits in the bottom bar, the layout TikTok gives Indonesia, and your region and feed stay as they are. It starts off, lives in Hushfeed settings > Feed tabs and takes a TikTok restart (#98).
* `Friends in the top tabs` moves Friends up to the tabs along the top of the feed, just left of Following, and Discover takes its spot in the bottom bar, the layout TikTok gives Indonesia. Your region and feed stay as they are (#98).
* The Feature Gate Lab can override experiments TikTok reads as a whole object, like the home tab layout. It couldn't reach those before. An override changes only the fields you give it, and it still applies when TikTok sent your account nothing for that experiment (#98).
* The diagnostic report names the code other patch bundles added to your TikTok, or says there's none. A bundle built from the same template as Hushfeed, with the same package names, no longer counts as Hushfeed's own code. When the last crash happened inside one of them, it says which, even when TikTok's own code passed the error along. When a report runs long, `Copy quick report` now drops only the oldest events and keeps every other part whole, this one included. It also lists the last five times Android closed TikTok and why, where it used to show only the last one (#275).
* The diagnostic export has a Font section. It shows which font TikTok's text went out in, whether an imported font loaded (and if it didn't, why), and the Samsung font style on Galaxy phones (#346).
* Settings an update adds get a small dot after their name in Hushfeed settings, and the closed section they sit in gets one too, so you can spot what's new. A dot goes away after the visit that shows it, and a fresh install starts with none (#349).
* `Startup message` shows a message you write each time TikTok opens, with an optional title. Turn off `Close with Back or a tap outside` and only its OK button closes it. Its `Don't show again` button hides that message until you change its title or text, or install or update TikTok again. Rotating the phone or changing TikTok's theme keeps a message you haven't closed on screen, and doesn't bring back one you have. It starts off and lives in Hushfeed settings > App (#347).
* `Check for Hushfeed updates` tells you in TikTok when a newer Hushfeed is out. Once a day at most, when TikTok opens, it asks GitHub for the latest release, and a newer one gets a card listing the first few things it changes. Update opens Morphe Manager (or the release page if Manager isn't installed) and Dismiss hides the card for that release. The request carries your Hushfeed version and nothing else, and the switch starts off. Find it in Hushfeed settings > App, under the startup message rows (#377).
* With a color picked in `AMOLED dark theme`'s options, Profile, Inbox and TikTok's other full pages take that color too. Before, they stayed black. The light look and the video feed don't change (#348).
* `Block P2P video relay` also takes out the LIVE relay's two leftover libraries, about 1 MB more. The split APK bundle never had them, so nothing changes for those installs (#70).
* `Bend the video at the edges` makes the glass pill's rim bend the blurred video behind it the way the edge of real glass does, and it gives the colors there a small lift. It sits under `Blur the video behind the bar`, starts off and needs Android 13 or newer (#231).
* Three new switches under the ring switches, `Remove rings on the feed`, `Remove rings in comments` and `Remove rings on profiles`, pick where the story and LIVE rings come off. All three start on, so nothing changes until you turn one off (#351).
* `Accent color` has two new options, `Like color` and `Save color`. They paint the heart on a video you liked and the bookmark on one you saved, in the feed and in their tap animations, with a preset or a color code you type. They work in light, dark and AMOLED, and with or without a new accent. Both start on TikTok's own red and yellow, which changes nothing (#369).
* `Hide On this day` takes the On this day memory off the front of the Inbox's stories tray, and the stories after it move up into its place. It starts off and sits under `Hide stories tray` in Hushfeed settings > Inbox (#358).
* `Hide profile pictures in comments` takes the commenter's picture off every comment and reply. The name and the comment move over to the left, so there's no empty space where the picture was. It starts off, sits under `Hide the thumbs down on comments` in Hushfeed settings > Comments and takes a TikTok restart (#352).
* `Custom hold speed` under Playback takes any speed you type, like 1.8 or 2.3, for holding a video and for the pull-down lock under it. It takes the place of `Speed while you hold the video`, and leaving it empty keeps that row's pick (#357).
* `Check for already-saved videos` covers `Save the original sound` too. Save a sound you already have, even from a different video that uses it, and you get Open or Save again instead of a second copy (#356).
* `Phone model for effects` under `Report a newer phone to effects` lets you pick the phone the effects server hears about, since an effect turned down for one phone can open for another. Tap it for a list of recent Galaxy and Pixel phones, or pick `Type another model` at the bottom and enter any model yourself. Left alone it stays the Galaxy S24 Ultra (#176).
* `Keep clear screen in the next LIVE` carries clear screen from one LIVE room to the next one you swipe to, so the chat, gifts and buttons stay hidden until you turn clear screen off. It starts off and sits in Hushfeed settings > Playback, next to `Offer clear screen in every LIVE room` (#354).
* `LIVE feed countries` under Hushfeed settings > Region asks the LIVE feed for rooms from the countries you list, like BR, MX, taking turns page by page. TikTok doesn't say which country a room comes from, so this steers the feed instead of filtering it, and a room from somewhere else can still turn up. Nothing else in TikTok sees the change. It needs the `Region spoof` patch but none of its switches, and it starts empty (#355).
* The diagnostic export has a Captions line. For each For You video it says whether TikTok sent caption tracks, and when it sent none, the reason TikTok gave, like not authorized or language not supported. That way an account whose captions never show can tell whether TikTok sends any at all (#217).
* Two new switches in Hushfeed settings > Comments, `Hide the close button in comments` and `Hide the expand button in comments`, each take one button off the top of the comments, and the buttons beside it move over into its place. Back or a swipe down still closes comments. TikTok only shows the expand button to some accounts. Both start off (#371).
* `Hide the search button on the feed` also hides the magnifying glass TikTok puts over the shrunken video while comments are open (#371).
* `Invisible controls button` puts a small eye at the top left of the main feed. Tap it and the buttons, caption and tabs turn invisible but keep working where they are, which helps against burn-in on OLED screens. Tap the eye again and they're back. Your choice sticks across videos and restarts. The eye stays off other tabs, comments, Clear display and videos you open from a profile or search, and Pause brings everything back. `Keep the caption in sight` under it leaves the creator's name, the caption and the music line showing. Both start off and sit in Hushfeed settings > Feed screen, under `Keep faded controls in Clear display` (#374).
* `Hide Send to new group` takes the gray Send to new group button off the share sheet when you've picked two or more people, so Send separately is the only button left. It starts off and sits under `Hide the Send to row` in Hushfeed settings > Share sheet (#375).
* `AMOLED dark theme` has a switch now. `AMOLED dark mode` in Hushfeed settings > App starts on, and turning it off brings back TikTok's own dark grays after a restart, so you can keep the patch in and still pick plain dark mode. The color you picked in the patch's options stays for when it's on. Pause Hushfeed turns it off too (#372).
* `Make sticker` in a video's share sheet opens TikTok's own sticker editor for that video, so you can trim it, add text and save it as an animated sticker, even on videos where TikTok doesn't show its Create sticker button. If the editor can't open, the video's cover becomes the sticker like before (#214).
* `Automatically record LIVEs you enter` starts recording a LIVE's stream the moment you walk into the room. Swipe on to the next LIVE and that one starts recording too, while the one you left finishes saving in the background. Tap Stop and it stays stopped until you leave and come back. Screen recordings still need your tap and Android's permission. It starts off and sits under `Record LIVEs you watch` in Hushfeed settings > Playback. Thanks to Hiiva for building it (#363).
* `Drag handle and jump buttons on grids` shows a handle at the edge of a long profile, Liked or sound grid while it moves, with Top, Back and End buttons beside it. Back returns to where you were before the last jump. It starts off and lives in Hushfeed settings > Feed screen (#378).
* `Bottom bar icons` in Hushfeed settings > Feed tabs picks one of the icon sets TikTok is testing for the bottom bar, or leaves it to TikTok, which is how it starts. It takes a TikTok restart (#285).
* With `Log diagnostics` on, the report keeps TikTok's answer to every LIVE like, so a like TikTok refused can be told from one that never left the phone (#380).
* The settings screen now comes in Thai. Thanks to @MangaThatsFine (#381).
* `Pin more chats` lets you pin more than 5 chats in the Inbox. TikTok's app stops you at 5 even though its website doesn't, and pins you make there already show up in the app. It starts off, sits under `Show inbox filters` in Hushfeed settings > Inbox and takes a TikTok restart (#385).
* `Hide voice comments` takes voice comments out of a comment thread, replies included, the way `Hide picture comments` does for pictures and stickers. Your own voice comments stay. It starts off and sits under `Hide picture comments` in Hushfeed settings > Comments.
* `Also filter it` follows up a tap on the Not interested button. A short list offers the video's creator, its sound and up to three of its hashtags, and the one you pick goes on the feed filter's own list, so those videos stay gone even after TikTok forgets the feedback. Undo on the banner takes it back off. Cancel just closes the list, and the feedback still goes to TikTok. The sound is offered only while `Hide videos with blocked sounds` is on. It starts off and sits under `Show the Not interested button` in Hushfeed settings > Feed screen.
* A hashtag on a word list now hides only that tag. `#cat` used to hide `#cats` and `#catholic` too, and now it leaves them alone, which is what you'd expect from a tag. Write `cat` without the # to catch every word that has it. Tags written together, like `#fyp#cat`, still count one by one. The Turkish dotted and dotless i and the Greek final sigma now match on word lists and blocked sound names however they're typed, and the keycap emoji no longer counts as a hashtag.
* `Search Liked and Favorites grids` puts a Search button at the top of the Liked and Favorites tabs. Type a word from a caption, a creator's name or a sound and the grid shows only the loaded videos that have it, in any case, with a count of how many match. While a search is on, the grid keeps loading on its own so it looks past the first screen. Clear brings the whole grid back in its sort order. Turning the switch off (or Pause) clears the search too, so turning it back on shows the whole grid with its Search button. It starts off and sits under `Jump to a date on Liked grids` in Hushfeed settings > Feed screen.
* `Fold long comments` cuts a long comment down to its first 4 lines with "more" at the end, and a tap on more opens the rest right in that row. Replies and the creator's comments fold the same way. `Fold after` sets how many lines show, from 1 to 20. It starts off and sits under `Links in comments open` in Hushfeed settings > Comments.
* `Pause before the feed` puts a short countdown in front of For You the first time it opens after TikTok starts or comes back from the background. Continue lights up when the count ends, and Leave TikTok sends the app away instead. Messages, profiles and search open without it, and a trip to messages doesn't start the count over. It's in seconds (0 to 60), starts at 0 (off) and sits under `Don't start the first video` in Hushfeed settings > Screen time. Making it shorter waits a day when `Wait a day to loosen the budget` is on, like the budget's own numbers.

### Bug Fixes

* `Blur the video behind the bar` shows the video in the glass pill again on TikTok 47.7.3. The player now draws a smaller picture than the space it fills on screen, and the blur asked for a part of it that didn't exist, so every read failed and the pill stayed plain glass. LIVE previews in For You are found again too, since the LIVE player now builds its picture layer on its own (#259).
* With `See-through bottom bar` or `See-through status bar` on, a video no longer shrinks for a moment and grows back right after you swipe to it. As each video starts TikTok puts the picture back to its own size, and for a moment lays the player out a little shorter, and Hushfeed now fills the picture again for the player's real size before each frame is shown (#390).
* Saving works again behind a proxy app whose fake-IP mode answers with an IPv6 address from its own private range, like mihomo's `fdfe:dcba:9876::/64`. Hushfeed only knew the narrower fc00::/18 range, so every video and photo save stopped with "Media URL resolves to a non-public address". Any private IPv6 range a fake-IP proxy hands out counts now, and when a save is still turned down for a local address, the message names the range instead of saying nothing (#387).
* A comment row could show the translated text of the comment it held before. TikTok reuses rows as you scroll, and a row it reused for a picture or sticker comment kept listening for the old comment's translation, so a translation landing for that comment afterwards (from `Auto translate comments`, say) showed up in the wrong row until you scrolled. A row now stops listening for its old comment as soon as it gets a new one. With `Auto translate comments` on, a row could also keep the other video's comment when you opened one video's comments right after another's, because the translation request went out while TikTok was still filling the row in. It now waits until the row is done (#383).
* With `Hide unpersonalized For You videos` on, a For You batch that's nothing but fill-in now keeps just its first video instead of all of them, so far fewer unpicked videos slip through while the feed still has somewhere to go. Thanks to @yokkkoso (#391).
* A mouse wheel or touchpad scroll over the daily hold, the tap to start stop, the App lock screen, the Start page cover or the profile grid's sort hold no longer scrolls what's behind it. A hold too tall for the screen scrolls itself instead.
* On the App lock screen TalkBack goes straight to Unlock and reads "TikTok is locked" along with it. It used to stop on the title by itself first.
* With App lock on and `Open TikTok on` set to Inbox, Profile or another tab, TalkBack and Tab reach Unlock right away while TikTok opens. The start screen used to hide the lock screen from them for up to 8 seconds.
* During the daily hold, pressing the right arrow key on the last tab no longer slides TikTok over to a creator's profile, and TalkBack's scroll actions can't page it there either. Arrow keys still move between the tabs and the hold's buttons.
* `Latest first on Following` loads further ahead. TikTok sends only a few posts per read on Following and asked for more just three posts before the end, so a newer post often showed up after you'd already scrolled past older ones. With the switch on, the next read starts while about a dozen posts are still waiting below you, so more of them are sorted before you get there. With it off, Following loads the way TikTok does (#226).
* While App lock is up, a dialog, sheet or popup TikTok opens no longer shows on top of the lock screen or takes a tap. One that was already open when TikTok locked goes behind it too, and after you unlock they're back as they were.
* `Remove LIVE extras` leaves the files LIVE invitations, co-hosting, joining as a guest and battle scores run on alone now. Picking every patch used to empty the guest call library, so friends' invitations never showed up and joining a LIVE failed. The patch is down to the LIVE games script and animated gift effects, so it saves very little space now (#382, #107, #132).
* `Icon picture` in `Custom launcher icon` takes the folder Morphe Manager's picker hands back. It uses the only PNG in that folder, or the one named `icon.png` when there are several, and otherwise stops and names the PNGs it found. The hidden `._` copies a Mac leaves next to each picture on a memory card don't count, and a folder that can't be read says so instead of claiming it holds no PNG. Before, picking a folder stopped patching with "there's no file" until you typed the file name in by hand (Discussion #288).
* With `Check for already-saved videos` on, saving something you already have no longer flashes "Saving" right before Open or Save again comes up. That note now waits until the check finds it's new, for sounds, original photos and photo posts saved as a video (#356).
* A LIVE quality you pick stays picked after TikTok restarts as soon as `Offer LIVE quality in more rooms` is on. `Keep the LIVE quality after TikTok restarts` used to start off as well, so the next launch opened rooms at Auto again. It starts on now, and you can still turn it off (#353).
* With `Hide CAPTCHA popups` off, which is how it starts, a puzzle that shows while you're just browsing (in a LIVE room, say) now gets a short note naming that switch. It shows once a session, and never for a puzzle the switch would show anyway, like a sign-in check (#87).
* Hiding Report from the share sheet doesn't take `Block this creator` with it anymore. Block sits where Report would have been, in the share sheet and in the long-press menu (#367).
* With `Open TikTok on` set to Profile, Inbox, Friends or Discover, For You doesn't flash up for a second before that tab anymore. TikTok always builds Home first, so the start screen now stays up until your tab is showing (#360).
* With `Open TikTok on` set to Profile, Inbox, Friends or Discover, the phone's Back no longer drops you on For You. Back from another tab takes you to the one TikTok opens on, and Back there closes TikTok the way it closes any other app. When `Search instead of Home` or the feed lock has TikTok open on Inbox or Profile instead, Back follows that tab. Picking For You or Following keeps TikTok's own Back (#360).
* With `Let other apps play until a video starts` on, your music comes back about a quarter second after you leave a paused video for the inbox, a chat or a profile. It used to stay quiet for a second or two first (#283).
* A bio handle with a period and a date stuck to it, like @john.doe11/30/24, stays plain text now. In 0.81.0 it linked only the part before the period, which opened a different account (#247).
* With `Long-press Profile for Watch history` on, holding Profile opens Watch history again after you remove your second account. Before, the hold did nothing until TikTok rebuilt its tab bar (#341).
* Hushfeed adds less lag when a video opens from Search or Explore. The part that hides buttons on videos rebuilt its whole lookup list on every screen layout while the page opened, and now builds it once. With `Playback quality` set, each video's addresses get checked once too, instead of again in every place the player asks (#344).
* LIVE Auto tap taps the host's side of the stream now. In a battle or a room with guests it used to tap near the middle, hit the other creator's half and open their profile card, which stopped it after a second. If a tap still opens a card, the next start in that room skips that spot (#335).
* With `LIVE recording source` set to Screen, a recording keeps going after you allow it. Android's permission screen made TikTok think you were leaving the room, so TikTok shrank the LIVE into its own picture-in-picture window and the recording stopped a few seconds in.
* On some phones the screen blinked each time a video slid under the bar with `See-through bottom bar` on. The new `Stop the blink under the bar` switch under it has TikTok draw the video inside its own window instead of on a separate layer, which those phones were dropping for a frame. It starts off and takes a TikTok restart (#232).
* `See-through bottom bar` works on the Following tab too. TikTok keeps a strip the height of the bar at the bottom of that feed and paints it black, so the video there still stopped above the tabs. That strip goes clear with the switch now (#232).
* With `See-through bottom bar` on, the still picture TikTok shows while a video starts lines up with the video when TikTok has moved the video up a little. It used to sit higher than the video, with a dark strip under it (#232).
* An imported font and `Use system font` now reach TikTok's own screens, like its Settings pages, on installs patched from the split APK bundle. TikTok's fonts aren't in the bundle, so TikTok had nothing to swap and fell back to the phone's default font. Bold text stays bold (#346).
* `Hide TikTok Shop` also hides the "Find <product>" button with the shopping bag that sits above the search bar on some videos. 0.81.0 only caught a different Find bar, and the diagnostic export now counts this button on its own line (#271).
* `Remove story rings` and `Remove the LIVE ring` take the rings off on the feed, in comments and on profiles again. TikTok 47.7.2 hands each picture its story status directly and asks a different place whether someone's live, so the old hooks missed most of them. The stories trays at the top of the Inbox, Following and Friends keep their rings, because TikTok takes anyone without one out of the tray (#351).
* `AMOLED dark theme` reaches the popup that says "You'll see fewer posts like this" after Not interested, the comments' sort menu and TikTok's other toasts and small popup menus. They stayed gray before (#368).
* With `AMOLED dark theme` on, the X that closes the comments no longer sits on a gray circle. The circle takes the AMOLED color now, along with other buttons and rows on TikTok's sheets drawn in that same gray. Turning off `AMOLED dark mode` brings the gray back (#371).
* With `Dark LIVE panels in dark mode` on, the names in a LIVE's moderator settings and its muted and blocked lists read white on the dark sheet. They came out dark gray before. The "Support this LIVE" bubble over the gift button keeps its dark text on white too, where it had turned white on white (#362).
* `Remove creation tools` keeps the camera's face model and the effect editor library now, so face effects, Retouch and All effects work with it in. It still takes out the two big effects engine libraries TikTok doesn't load for any of that, about 45 MB, on the APK and on the bundle alike (#285).
* The Suggested accounts heading in the Inbox lines its title and info icon up with `Clear all` again. Hushfeed's taller Clear all button had pushed them up above it (#358).
* With `Compact comment header` on, the translate and close buttons no longer sit on top of the first comment. TikTok 47.7.2 moved them out of the header into their own row, so they stayed behind when the header went away. They're hidden along with the rest of the header now (#358).
* Profiles with their own stickers show the Stickers tab again on TikTok 47.7.3, and tapping it opens their sticker sets and video stickers instead of a "Something went wrong" page (#214).
* With `Dark LIVE panels in dark mode` on, Video quality under a LIVE's Share menu is dark all the way through. Its sheet went dark before, but the list of qualities sat on a white card with dark text, and its close X was nearly black on black (#168).
* The install steps now say to patch TikTok with Hushfeed's patches alone, since another source picked beside it can add to the memory patching needs. They also say what fit in tests with the 1 GB a 32-bit Manager can give the patcher. Simple mode's patches did, and so did every patch at once except with `AMOLED dark theme` and `Region spoof` both on, so turn on only one of them there (#339, #252).
* Patching with Simple mode's patches needs less memory. `Allow screenshots and Circle to Search` no longer rewrites the spots in TikTok that only keep the screen on or go full screen, which is about half the ones it touched. On 47.7.3 that's 1324 classes rebuilt instead of 1460, and patching now finishes with 832 MB where it used to need 896 MB (#339).
* Patching with Simple mode's patches needs less memory again. `Turn off haptics` no longer rewrites the 443 spots where TikTok gives a view a long-press action. It quiets the long-press buzz from TikTok's screens instead, while your finger is down, and text fields keep their selection buzz. On 47.7.3 that's 1057 classes rebuilt instead of 1324, and patching finishes with 768 MB (#339).
* With a color picked in `AMOLED dark theme`, a LIVE room's comment bar, its emoji picker and the boxes behind the picker's send and delete buttons take that color under `Dark LIVE panels in dark mode`. They used to stay TikTok's own dark gray, so a tinted theme showed two shades there. With the default black they look the same as before (#329).
* The build no longer pulls in a Guava or Netty release with known advisories against it. Guava moves to 33.8.0, past CVE-2026-118042, and the Netty that Android's test tools bring along moves to 4.1.139, past a critical netty-handler advisory. None of it reaches the app on your phone.
* The README's install steps name the TikTok version a release was built for once that release is out. 0.80.0 and 0.81.0 went out with the steps still pointing at the TikTok before it.
* `Disable telemetry` also stops TikTok's Orbu log upload and its whoami lookups, which were still going out on 47.7.3 (#379).
* `Hide surveys` takes the interest buttons off a video by their own view as well, for when TikTok builds them some other way. The diagnostic report now names each kind of feed component a video was given (#293).
* Blocking a LIVE host with `Block this creator` and swiping to the next room before the block went through no longer closes the room you moved to.
* TalkBack reads the sort button on a profile, Liked or sound grid as a button and says the order it's on, like "Sort this grid: Original order". It only said "Sort this grid" before. The count that shows while a sorted grid loads reads as "30 videos" now, where it was a bare number.
* On a phone set to Arabic or another right-to-left language, the button rows in What's new, the sticker sheet and the Feature Gate Lab run right to left now. The gaps inside the search box, a recent search, the status card and the notices are mirrored to match. In the Lab, a gate's title no longer runs into its value and `Apply overrides` keeps some space from its switch, whichever way the screen reads.
* On a right-to-left phone, a setting's description now sits under its name on the icon's side, and a section's heading starts on that side too. Hushfeed's text is English, so those lines used to start at the far left, across the row from the name.
* `Hide the LIVE button` now shows the restart button when you flip it, like the search and side menu switches. Turned off, the LIVE button stayed missing with nothing telling you it needed a restart.
* If you left a video cleared with `Keep Clear display across videos` on, the first video after you reopen TikTok clears too, instead of keeping its buttons. Its tabs and buttons also stay hidden while TikTok gets ready to clear it, so they don't flash up first.
* With `Hide CAPTCHA popups` on, tapping hearts in a LIVE no longer hides TikTok's check. It shows, the same as it does for a save or a gift, because a hidden check left the hearts on screen while TikTok counted none of them. When TikTok turns your taps down, Hushfeed says so once, the way it does for a video like (#380).
* The sort button and the jump buttons on profile, Liked and sound grids sit on a darker backdrop, so their words read over a white or busy thumbnail (#378).
* The hold speed bubble follows your phone's font size now, in both the pill and the round dial. With large text on, the speed used to stay small while everything else in Hushfeed grew. The whole bubble grows with it, so the padlock and the dots keep their room.
* With `Open TikTok on` set to Inbox, Profile or another tab, TalkBack can't land on the For You feed hidden under the start screen while TikTok opens.
* Restoring a settings backup, resetting settings or undoing either one now updates the feed's text size and color, the commenter names, a searched Liked or Favorites grid, the buttons on the video, feed mute, the comment search box and kept captions right away, the same as flipping those switches by hand. A grid you'd searched stayed narrowed after a restore turned `Search Liked and Favorites grids` off. If one of those can't redraw, the rest still do.
* A switch your patch options turned on now works from the first launch, including the privacy and speed switches TikTok reads before Hushfeed's settings load. Those early reads treated them as off until you'd flipped them yourself.
* `Included diagnostics` shows the choice a restored backup brought back. A saved choice it doesn't know now includes everything, where it used to export an empty log.
* When `Turn back on` can't save, it says "Couldn't save the change. Try again." instead of acting like Hushfeed came back on.
* Shared diagnostics leave out email addresses, phone numbers, account names and your proxy's address. Phone numbers written with spaces, dashes or brackets go too, and so does a nickname of several words or the name in front of your proxy's or router's address. A name with a smiley, an apostrophe or a comma in it is left out whole, and so is one written after a folder path. A time zone like +1000 next to a log's timestamp stays, since it isn't a phone number. A value that starts on the next line of a logged message goes too, along with any password or token written inside it, and a stack trace under an empty field stays readable. Details logged after a video's id, like its place in the feed, stay readable too. Text inside logged JSON, even JSON quoted inside other JSON, is now read like any other text, so a name or number tucked in there goes the same way. Version numbers like 4.12.0.1 and stack trace lines from Scala code stay readable.
* Opening a video from a sorted or searched Liked grid, or from your sorted private videos, now swipes in the grid's order, and a search plays its matches first. Those two grids have a tap handler of their own, so their video page kept TikTok's order while your posts followed the sort (#180).
* On TikTok 47.7.3 the Favorites tab gets its sort button, position rail and Search button. TikTok tucks that grid inside an extra container there, so none of them showed up, and they now sit just under the Posts and Collections row (#180).
* A background job that fails, like the media cache's start-up cleanup, now shows up in the diagnostics log. Before, nothing recorded it.
* On the light theme, the shine that runs across the Hushfeed settings title no longer washes the letters out. It's softer there now, so the title stays readable while it passes.
* TalkBack doesn't stop on the screen that holds the feed as a whole anymore. It used to read everything on it a second time and offer to activate it, which did nothing. The title, the countdown and both buttons are still read one by one.
* Tab on a keyboard or d-pad can't wander into the feed behind the daily hold anymore. It used to move from the hold into the video and the like and comment buttons underneath. Now it goes between the hold's buttons and the tabs along the bottom, which TalkBack can reach again too.
* With the feed lock on, coming back to TikTok no longer puts the "Tap to start the feed" layer on top of the lock screen. It took the first tap there, which could start a video behind the lock.
* With App lock up, Tab goes straight to Unlock. It used to stop on the black screen first, and TalkBack offered to press that screen, which did nothing. Anything TikTok opens while it's locked stays behind the lock screen too.

## 0.81.0 (2026-11-05)

### Features

* Hushfeed now supports TikTok 47.7.2, and only that one. 47.6.3 isn't supported anymore. Grab the 47.7.2 bundle or APK from APKMirror and patch it with the same signing key, so your login and settings carry over.
* On the 47.7.2 bundle (the `.apkm`), `Remove creation tools` leaves TikTok's files alone. That bundle doesn't ship the effects libraries it takes out, and emptying the face model by itself would break face effects again. `Block P2P video relay` has nothing to remove there either, since the bundle leaves the relay out. Both still work as before on the APK.
* With `Save photo posts as a video` on, a photo story saves as one MP4 with its sound, running about as long as it does in TikTok. Before, its save kept the photos and left the sound out (#327).
* `Keep the next videos in full screen` fixes full screen stopping dead on most pages. TikTok opens it with only the video you were on, so there was nothing to swipe to and it couldn't move on by itself. With the switch on, the videos after it come along. It starts off, and it lives in Hushfeed settings > Playback (#286).
* `Keep my own watch history` lists the videos you watch on this phone with who posted them and their captions, in Hushfeed settings > Feed filter. `My watch history` searches the list and a tap opens the video again. It starts off and stays on your phone (#172).
* `Long press on For You opens my watch history` makes that long press show your watch history over the feed instead of opening Hushfeed settings. The list has an `Open Hushfeed settings` button, and TalkBack's action on For You still opens the settings. It starts off, and it sits under `Keep my own watch history` (#172).
* A new `Time zone` row under Region lets you type a zone like Europe/Belgrade to use in place of the country's. Daylight saving follows by itself, and leaving it empty keeps the country's zone (#198).
* Ghost mode has a switch for each thing it holds back now. `Hide story views`, `Hide profile visits` and `Hide typing` sit under it in Hushfeed settings > Privacy, so you can let one of them through and keep the rest hidden. They all start on, which keeps Ghost mode working the way it did.
* `Hide read receipts` keeps the "seen" mark off the chats you open, so the other person doesn't see that you've read their message. It starts off, and it lives in Hushfeed settings > Inbox. Thanks to @maayan080 (#295).
* The settings screen and What's new now come in Vietnamese. Thanks to @hautv404 (#298, #306).
* `Show inbox filters` in Hushfeed settings > Inbox puts TikTok's Main, Requests, Unread and Starred tabs above your chats on any account. TikTok used to show them to creator accounts only (#331).
* `Rebuild message search` in Hushfeed settings > Inbox clears TikTok's message search and indexes every message saved on your phone again, so older messages show up in results. It keeps going even after you close search (#331).
* The LIVE record button hides along with everything else when you turn on TikTok's LIVE Clear screen, and it comes back when you turn it off. A recording that's running keeps going. Thanks to @Hiiva (#297).
* A LIVE recording keeps going while the same LIVE plays in Android's picture-in-picture window, and when you come back to it. Closing the window, leaving or moving to another LIVE stops and saves the file. A recording of the screen still stops when you leave. Thanks to @Hiiva (#324, #337).
* `Copy bio and IDs` has a `Copy name` button now, so a profile's share sheet copies the display name as well as the username. Buttons that don't fit move down to a second line instead of running off the sheet (#303).
* `Background play in the long-press menu` adds TikTok's own background play row to the long-press menu, so one video can keep playing while the others stop as usual. It starts off, and it's under Playback.
* `Keep LIVEs from these creators` lets the LIVEs of creators you pick stay in the feed while `Hide LIVE videos` is on. Add as many as you like, by handle or user ID. It keeps what TikTok sends you, so it won't bring in a LIVE TikTok didn't serve (#305).
* `Show the save button on videos` puts a save button on the video, so one tap saves it with your save settings. It starts off, you can drag it wherever you like, and it's in Feed screen under Buttons on videos when `Advanced downloads` is patched in.
* With `Slide to change the hold speed` on, the bubble's padlock shows whether the video is locked, and letting go on a new speed while it's locked locks that speed.
* `Hide speed messages` leaves out TikTok's message when you pick a speed from the menu, or lock or unlock one with a hold. It starts off, and it's under Playback.
* `Hide the All button on Following` takes the All button off the end of the story row on Following, and `Hide the Create circle in story rows` takes the Create circle off that row and the Inbox's. The stories stay, and both start off under Feed screen.
* `Hide like counts on comments` takes the number off the heart on each comment, and `Hide the thumbs down on comments` takes the thumbs down off. The heart still works. Both start off, and they're in Hushfeed settings > Comments.
* `Video text color` and `Backdrop behind video text` under Feed screen color the description, the creator's name and the post date on videos, and can put a see-through band behind them.
* `Hide the repost chip` under Feed screen takes out the small bar above the progress bar that says someone you follow reposted the video, or asks you to repost it.
* Hushfeed settings wear TikTok's colors. Its red marks switches and buttons, its cyan marks headings and icons, and every color was checked so text stays easy to read in the dark and the light look. Switches are rounded squares now instead of pills, with the knob sitting inside the track so it stands out from the card in both looks.
* The main settings page opens on Hushfeed's icon, name and version, centered above the rows. The bar at the top names the page only once that header scrolls away, and it says Search settings while you're typing a search.
* The main settings page lists its categories as full-width rows. Open one and its settings sit on a single rounded card, split up by small capital headings. Each row starts with an icon, and an arrow at the end marks the rows that open something. Long names wrap onto another line instead of getting cut off or split in the middle of a word, even with large text.
* Settings dialogs match the settings page now. The panel has rounded corners and a thin outline, and a long title wraps instead of getting cut off. Choices are rounded rows, and the one you picked is tinted. Buttons are outlined and big enough to hit easily. Text boxes get a rounded frame that turns red while you type, and the dialog makes room for the keyboard instead of sliding under it. On the dark theme, the tick in a checked box is easier to see.
* A row under the search switches the main settings page between categories and one long list with every category open, and it keeps your choice for next time. The restart button looks like a button now, with an arrow and an outline, and it lines up with the search and the cards under it.
* When your daily budget runs out, the title on the screen that holds the feed moves through the same cyan and red as the settings and the App lock screen.
* `Long-press Inbox for read receipts` makes a long press on the Inbox tab turn `Hide read receipts` on or off, and a short message says which. A tap on Inbox still opens it. It starts off, and it sits under Feed tab navigation (#333).
* `Compact long-press menu everywhere` keeps TikTok's small share sheet on a long press, For You included, for people who like it better than the full menu. It beats `Full long-press menu on a creator's videos` and `Full long-press menu in search results` if you turn them all on, and it starts off. It needs `Long press` on TikTok default (#334).
* `Hide mini dramas`, `Hide Series` and `Hide inserted cards` now also keep the full-screen "Trending free dramas on PineDrama" card from showing up between drama episodes. TikTok asks its server for that card as it plays a series, and Hushfeed makes it skip the ask, so nothing comes back to hide (#286).
* `Hide TikTok Shop` also takes away the "Find" bar some videos show along the bottom, the shopping search for something in the video. Thanks to @OldManJenkins12 (#271).
* `Hide streak pop-ups` stops the streak alert that slides in over TikTok and the streak message it drops into a chat. `Hide message streaks` still handles the button. It starts off, and it's in Hushfeed settings > Inbox (#331).
* `Search instead of Home` turns the Home tab into a search button. Its icon and name say Search and a tap opens TikTok's search. TikTok then opens on Inbox, or on Profile when Inbox is hidden, so the feed doesn't start playing the moment you open the app. It starts off, and it's in Hushfeed settings > Feed tabs (#338).
* `Show only the search bar on Discover` keeps the search box on the Discover tab and takes away the hashtags, banners and tabs under it (#338).
* `Open TikTok on` has a Discover choice for phones whose bottom bar has a Discover tab. On a bar without one, TikTok opens where it normally would (#338).
* `Sort loaded videos on sound pages` sorts the videos a sound's page has loaded, with the same orders as profile grids. Open a video from there and swiping up follows that order too. It starts off, and other kinds of pages keep TikTok's order (#180).
* `Hold speed bubble style` picks how the speed shows while you slide during a hold: the pill you know, or a small round dial with a ring that fills as the speed goes up. The dial comes from OmerKurdi79's fork (#248).
* `Hold speed slide direction` lets the hold speed slide go up and down. Slide up for faster and down for slower, and a slide to the side locks the speed, so a hold near the edge of the screen still reaches every speed. It starts on Sideways and sits under Playback. The idea comes from OmerKurdi79's dev2 build (#248).
* `Block author button` works inside LIVE rooms too. The button sits under the record button and the Auto tap button, and when the room or the Discover LIVE panel puts something in their spot, all three move down together and never cover each other. A tap blocks the host and closes the room, and the screen you land on offers Unblock for a couple of seconds, like it does in the feed. It hides along with the rest when LIVE Clear screen is on, while you record the room's screen so it isn't in the video, and while the LIVE plays in the picture-in-picture window (#138).
* `Auto tap in LIVE rooms` adds an Auto tap button to LIVE rooms. Tap it and it taps the stream at a steady pace until you tap it again, leave or swipe to another room, leave TikTok or lock the screen. `Auto tap speed` picks 2, 4, 6 or 8 taps a second. The button sits right under the record button, keeps tapping but stays out of sight while you record the room's screen, and it starts off. It's in Hushfeed settings > Playback (#335).
* `Offer Audio only in LIVE quality` adds Audio only to a LIVE room's Video quality list when the room sends its sound on its own. Pick it and the room keeps playing the sound without downloading the picture, so you can record a LIVE without paying for the video twice. Record still saves the full video from the stream. With `LIVE recording source` set to the screen, Record asks you to pick a video quality first, since the screen would only show a still picture. It only lasts for that room, and the next LIVE opens at the last picture quality you picked. It starts off, and it lives in Hushfeed settings > Playback. Thanks to @Ahmed-Razo0r (#265).
* The new `Account cleanup` patch adds `Remove all reposts`, `Remove all likes` and `Clear Favorites` to Hushfeed settings > Privacy. Each one counts down so you can cancel, then takes things off your account one at a time with a short pause between them, and shows how many it removed. `Clear Favorites` also clears the saved videos TikTok shows as unavailable because they were deleted (#332).
* Hushfeed builds on Morphe patcher 2.2.0 now, so it needs Morphe Manager 2.4.0 or newer, or morphe-desktop 2.0.0 on a computer. Older Managers refuse the bundle.

### Bug Fixes

* Turning off `Long-press Profile for Watch history` gives the Profile tab its account switcher back. On some phones holding Profile did nothing at all once the switch was off (#341).
* Screen recordings of a LIVE no longer stop short with "Recording stopped early". When the picture barely moved, a small frame looked damaged to the step that checks the recording before saving it, so the saved video ended at that frame, often a few seconds in (#37).
* The sound in a screen recording of a LIVE no longer cuts out early or drifts away from the picture when the phone is busy. Android throws away sound an app doesn't pick up within about a second, and the recorder ran at background priority, so a busy phone kept it waiting longer than that. Now the sound is picked up on its own thread as it arrives, and the recorder runs at normal priority while it records, which also keeps the picture from skipping (#37).
* For You no longer freezes after a swipe with the first video's sound still playing and the next video stuck on its cover. On some starts TikTok never told the For You page it was on screen, so its videos never started. Now Hushfeed notices a For You feed that's in front but was never shown and shows it to TikTok, the way a tap on Home would. It doesn't depend on `Feed tab navigation`, and a feed that plays normally is left alone.
* `Hide message streaks` takes the streak button off chats, the share panel, Friends and stories, and the streak reminder off your chat list. Before, it hid nothing, since TikTok no longer asks the spot Hushfeed was answering.
* Saves work again after one that was cut off while Hushfeed was writing its first record of files still to be published. That half-written record used to count as damaged, and every save after it failed. Now it's thrown away, since nothing was published under it, and the next save goes through.
* A save that runs TikTok out of memory while it copies the file ends as a failed save. Before, the error got past the save and took TikTok down with it.
* With `Send TikTok through a proxy` set up with a password, the relay that signs in for TikTok turns down a site name with a line break or a space in it instead of passing it to the proxy, and it sends an IPv6 address the way a proxy expects it, in square brackets (#304).
* When Feature Gate Lab can't read TikTok's values, the message on screen no longer carries the error's technical text. That goes to the log, and the screen keeps to what to do next.
* The delete button next to each recent settings search is a full-size tap target now, and a screen reader calls it a button.
* The Clear button on the Inbox search bar dims while there's nothing to clear.
* Deleting the files of a LIVE recording says `Recording files deleted` rather than `Done`.
* The save picker lists a taller copy the video carries on its own when TikTok's gears stop at 720p. Before, it only looked past the gears when they stopped lower than that, so a 1080p copy never made the list (#240).
* `New device identity` says outright that it's off until you tap it and runs once, and it shows when an identity is in use. A new `Use this phone's own IDs` row takes TikTok back to the phone's real IDs. If a step of the wipe keeps failing it gives up after three starts, where before it could've carried on with new IDs at every launch. The diagnostic report lists how many wipes ran, without the IDs.
* What you type in a LIVE room's comment box is readable under `Dark LIVE panels in dark mode` now, on a recommended build too. The fix used to come only with `AMOLED dark theme`, so everyone else typed dark text on a dark bar. With the switch off, the box keeps TikTok's own colors (#323).
* Under `Dark LIVE panels in dark mode`, the heart and emoji buttons on a LIVE room's comment bar are white now. With a custom `AMOLED dark theme` color they came out nearly the same shade as the bar and disappeared. The white panel with the soft glow behind the emoji picker's send and delete buttons takes the dark color of the panel around it too, and colored buttons, photos and emoji keep their look (#329).
* `Auto-advance videos` now moves on from videos you open from a profile or a list, where TikTok has no auto scroll of its own. Before, the first one just looped at its end (#311).
* A sorted profile or Liked grid stays out of sight while its pages load, with a small spinner and a running count, then shows once in its final order. Before, you watched it reshuffle page by page, and a pull to refresh looked like it had dropped the order.
* The Inbox doesn't flicker when it opens with `Hide stories tray` on. The tray used to go a moment too late, so the chats jumped down and back up. The same fix covers every other row the Inbox hides.
* A full name typed after an @ in a bio, like @First Last, is one link now and opens a search for that name. Before, only the first word lit up, and it opened a stranger's profile or nothing. A name like @José no longer links as @Jos.
* A name in a bio with a date stuck to it, like @Hannahraines11/30/24, searches for the whole thing now instead of opening whatever account matches the part before the slash. Mentions picked from TikTok's own list in the bio editor keep TikTok's link, which opens the exact person (#247).
* `Thumbs down blocks the commenter` takes that person's comments out of the list right away now. Before, the comment only dimmed and stayed where it was.
* `Pause the video while comments are open` stops a video opened from a profile or from Activity as soon as the comments open, even when it has no comments yet. It used to wait for the first comment to load there, so a video with none kept playing (#316).
* `Hide the Send to row` and `Hide people and options by name` reach the row of friends in the menu a long press on a comment opens. They only reached the share sheet's row before.
* `AMOLED dark theme` turns the gray cards in the comment menu and the long-press video menu black, along with the panel behind them.
* The "Saving video" message no longer sits under the "Video saved" banner on a quick save. The banner takes its place.
* With `Let other apps play until a video starts` on, music from another app comes back when you leave a video for your messages, a profile or another tab. TikTok used to keep the sound until you closed it. It asks again when the next video plays, and a video you've paused on the feed still holds on to it.
* `Network proxy` works with a proxy that has a user name and password now, for both HTTP and SOCKS5. Before, TikTok's own traffic couldn't sign in, so the app acted like it had no connection.
* `Network proxy` no longer says a working proxy is down because one website behind it failed. It asks the proxy first, and gives a slow proxy a second try. A wrong password gets its own message.
* `Speed menu choices` and the offline video limit no longer ask you to restart TikTok twice in a row when the settings are in another language.
* `Network proxy` with a user name and password keeps working when Android won't give TikTok another thread. The connection that didn't get one is dropped and TikTok tries it again. Before, that could close TikTok outright.
* A Hushfeed dialog that's still open when TikTok closes the screen under it closes along with that screen now. Before, it hung on to the screen after it was gone.
* The hold that covers the feed scrolls when it doesn't fit, like at Android's largest text and display sizes or in split screen, so you can always get to the buttons at the bottom. They used to get squeezed off the bottom with no way to reach them, and now the text fades at an edge when there's more past it.
* Your recent settings searches stay put while Hushfeed is paused. The list used to come up empty, and the next search you sent wiped out the ones before it.
* Comments in your own language get Hushfeed's comment controls again. Since TikTok 47.5.3 only the comments TikTok offered to translate got them, so on most rows `Thumbs down blocks the commenter` left TikTok's thumbs down alone. Now every row's thumbs down blocks, and `Hide like counts on comments` and `Hide the thumbs down on comments` reach every row, replies included.
* The README's install steps point at the TikTok build Hushfeed patches now. After v0.80.0 went out they still sent you to 47.5.3, which v0.80.0 doesn't patch.
* The README's install steps say what to do where Morphe Manager runs as a 32-bit app. There it gives the patcher only 1 GB, which Hushfeed fits in by itself but not with patches from several other sources beside it (#339). The README's patch count also includes `Account cleanup` now.
* `Keep the screen's refresh rate` says up front that TikTok doesn't ask for a rate on every phone. Where it doesn't, the switch has nothing to stop.
* `Keep a streak going` finds a friend you enter by the name your Inbox shows for them, emoji and all, like "Lina 🌸". Until now a name like that was only looked for among group chats, so a one to one streak needed the @username. A group with the same name still wins, and two friends who share a name are left alone (#289).
* `See-through bottom bar` shows the video behind the tabs again. TikTok 47.6.3 started nudging the video up a little, and since the picture grew from its middle, its bottom edge stopped short and a black strip sat under the tabs on every video.
* `Hide TikTok's Auto scroll button` also hides the Auto scroll label at the top of the video. With Auto-advance on, it used to show up anyway (#342).
* The hold speed bubble shows on videos opened from search, a profile or a chat. The speed still changed there, but the bubble was drawn behind the video where you couldn't see it (#248).

### Build

* The release walk keeps its device reserved from the install until Android's code check is done, so another job can't take the phone in between and cost a walk that passed. It cold boots the emulator it starts and waits for a paused video to settle before it reads the screen. A LIVE that never sits still gets swiped past instead of tapped, since a tap opens the LIVE room. It turns off an emulator's system animations for the walk and puts them back after, because a creator's animated avatar ring kept the screen from being read.
* Editing the release scripts no longer makes the saved patch audit results look out of date. They run after the APK is built, so they don't count as audit inputs anymore.
* Running a release again after it stopped partway through its first step finishes that step now. It used to find the half-made edits, decide the release was already prepared and skip the commit. A walk that stops early can't be read through the walk before it anymore, and a failed repo description update stops the run instead of passing without a word.
* What's new keeps a release in English when its translated notes were drafted against a different list than the English one, so no language shows its own, shorter set of changes.
* When a fingerprint stops matching on a new TikTok build, `NearestMethodsReport` lists the three methods closest to it on each supported build, with the parts each one misses. Name the fingerprint in `HUSHFEED_NEAREST`. Pointing `HUSHFEED_NEAREST_FROM` at an older APK it still matches also scores each method by how much it looks like the one the fingerprint took there.
* Nine more TikTok lookups find their method faster while patching: the follow feed, the sticker rows, the photo slide fit and the profile menu. Each one now names a call, a field it reads, a type check or a cast that the patcher keeps an index of. Every one of them used to take 140 to 630 ms on 47.6.3, and now none is slow enough to show up in `--validate`.
* Patching 47.6.3 spends about a second less looking for methods. The read receipts and clear display lookups now name a field they read or write. `Use system font` and `AMOLED dark theme` find the web page callbacks in one pass instead of two, and the tab badge dot is looked up inside its count's class rather than across the whole app.
* Four more lookups find their method faster while patching 47.6.3: the hold gesture's touch listener, the DM sticker preview, the feed's long-press listeners and the Inbox pull refresh. Together they took 550 to 960 ms a run, and none of them is slow enough to show up in `--validate` now. The pull refresh is looked up only in the class that holds the manual refresh.
* The patch audit's check that `Hide read receipts` is switched on could never pass. Its pattern had two backspace characters where the word edges belonged, so it failed even with the switch listed. It looks for the switch's name now.
* The audit's comment hook check asked for records that only appear once a comment row's thumbs down is looked up, but it never turned on anything that looks. So it failed on 47.5.3 and 47.6.3 without ever reaching the code it asks about. It now switches on `Thumbs down blocks the commenter` for the check (nothing gets tapped) and stops asking for the link records, which only show up on a comment that has a web address in it.
* The audit's Settings section check turns list view off before it opens Settings. In list view a section row doesn't fold open or shut, so the tap the check makes on Inbox did nothing there. The phone's own choice comes back after the check.
* `Comment tools` won't patch a TikTok build whose comment rows read a comment kept from an earlier row. It stops with an error instead of giving each row the controls for the comment before it.
* Four audit checks hold up better after the 47.6.3 run. The filtered count pill check waits until something has actually been filtered, and a quiet session comes out inconclusive instead of failing. Checks that open a video from a profile tap the grid's cover, since the first match was a wrapper that opened nothing. The Settings section check scrolls with slow drags, and a diagnostic report that's still arriving gets up to a minute.
* The audit's `Automatic video advance` check swipes to a plain video of 3 to 40 seconds before it starts watching. It used to watch whatever came up after the restart, and a photo post, an ad or a video longer than its 45 second window left it inconclusive.
* The audit's comment keyword filter check waits for a video with more than 100 comments. The 47.6.3 rerun picked one whose only comment was a GIF, so no word on the list had anything to match and the check failed without ever testing the filter.
* An audit check can now name the patch options it needs. The Accent color check asks for a build patched with Blue and runs only on one, with its results in their own file, since on the default color the patch changes nothing a screenshot can judge. A default build lists it as not judged instead of leaving it in review. Custom launcher icon and Change app name got option checks too, and those read the patched APK without a phone. With the Black on white style the icon's background has to come out white and its note black, and with the name Hush the app and its launcher entry can't still say Hushfeed.
* The patch audit has saved results for TikTok 47.6.3 now, from a full run on a Galaxy S22. 366 of its 381 checks pass and none fail. The other 15 wait on a case the run couldn't set up, like a floating promotion TikTok never served or a video with over 10,000 comments. A second build, patched with the Blue accent, the Black on white icon and the name Hush, passed all three of its option checks.
* Changelog entries and release notes don't open with a "TikTok:" label anymore. Hushfeed only patches TikTok, so the label repeated itself on every line, and Morphe Manager 2.3.0 shows a one-app source's whole list without it. The release scripts stopped adding it, and What's new reads the same as before.

## 0.80.0 (2026-11-01)

### Features

* PineDrama moved out to its own repo, [HushPine](https://github.com/SysAdminDoc/HushPine), with its own patches and releases. Hushfeed is TikTok only from here on, and `Allow photo comments` went with PineDrama.
* Hushfeed now supports TikTok 47.6.3, and only that one. 47.5.3 isn't supported anymore. Grab the 47.6.3 bundle or APK from APKMirror and patch it with the same signing key, so your login and settings carry over.
* `Hide the Clear display controls` has a new `Keep the progress bar` switch under it. The exit and pause buttons still go, but the progress bar stays on screen so you can see where you are and drag it (#237).
* `Double tap` has a new `Like or unlike the video` choice. A double tap on a video you've already liked takes the like back off, the same as tapping the heart, and `Confirm before liking` still asks first. TikTok's default double tap still only likes, and it works for each corner with `Double tap by corner` too (#248).
* `Slide to change the hold speed` lets you pick the speed while you hold a video. Slide left or right and it steps through your own `Speed menu choices`, with a bubble near the top showing the speed. Let go and the video goes back to its usual speed, and your next hold starts at the speed you slid to. With `Lock the hold speed with a pull down` on, pulling down locks the speed you slid to, and unlocking plays your default speed when `Use a default playback speed` is on. It's off by default and sits right under `Speed while you hold the video`. The idea comes from OmerKurdi79's fork (#248).
* Liked grids get their own sort. `Sort loaded videos on Liked grids` starts at `Same as profile grids`, so nothing changes until you pick something else, and the sort button on a Liked grid now changes only the Liked order. Posts, Favorites and private videos still follow the profile setting, and other kinds of grids keep TikTok's order (#180).
* Every Hushfeed title (the settings bar, its dialogs, the Feature Gate Lab and the lock screen) now wears TikTok's cyan and red in a slow moving gradient, and it keeps moving even with Android's animations turned off.
* The Calm feed preset is gone from the top of Feed filter. The filters it used to flip are all still there, and whatever you turned on with it stays on.
* `Double tap` and `Long press` can open TikTok's search page now. It works with `Hide feed search button` on too, so you can hide the button and still get to Search (#251).
* `Fold the search into a button` puts a magnifier at the top left of the comments in place of the search box. Tap it to search, and searching (or another tap) folds the box away again. Your search keeps filtering, and the result line stays so you can tell (#254).
* `Hide the Hushfeed row` takes Hushfeed out of TikTok's Settings and privacy. Press and hold For You at the top of the feed to open the settings after that, or Home when `Long-press Home for Hushfeed settings` is on. Pausing Hushfeed brings the row back (#264).
* An @username typed into someone's bio is a link now, like the ones TikTok already links. Tap it and that profile opens. Tapping the rest of the bio still translates it, and a long press still copies it. A name right after "IG:" or "Snap" stays plain, since it belongs to another app. Turn it off with `Tap @names in bios` (#247).
* The main feed's bottom bar can be a floating glass pill now. A lens slides across the tabs as you switch, you can slide along the pill to change tabs, and haptics are optional. Interface has new settings for the blur, the glass opacity, the pill's height and its corners (#259).
* Every patch with settings now has Morphe options that pick its starting values, so a build can ship with the switches you want already on. Saved choices still win, and Reset goes back to the value you picked. Thanks to @XEGARE (#256).
* `Hide the LIVE row on Following` takes away the row of LIVE and story circles at the top of Following, along with the Story pill that opens it. The video starts right under the tabs with no empty band, and it stays that way after a swipe or Clear display. For You and the LIVE tab look the same as before (#262).
* `Skip the Share to sheet after a save` stops the Share to sheet TikTok pops up a few seconds after its own downloader saves a video. The share button works like before and the saved notice still shows.
* `Save details beside the video` covers photo posts now. Saving a post's original photos also writes one file for the whole post with its caption, creator, link and post date, plus which photos you picked and which ones saved. `Save details as JSON` works for it too. A Retry after some photos failed updates that same file instead of adding a second one, and if the file can't be written you're told separately from the photos.
* Search knows the everyday names for a few features now. Try "autoplay", "PiP", "AI" or "save photos". It also finds a choice row by any of its options, whichever one it's set to. Search "save the frame" and `Double tap` comes up, and tapping it opens its list of choices. Titles that match what you typed still come first.
* `Lock the feed at set times` locks the feed by itself during hours you pick, like `Mon-Fri 21:00-07:00; Sat Sun 13:00-15:00`. Leave the days out and it's every day, and a time that ends before it starts runs past midnight. It follows your phone's clock, daylight saving changes included. The lock panel says when it opens again, and the row shows when the next lock starts. Messages, profiles and search still work while it's on. A spent daily budget still wins, and Pause Hushfeed turns it off. Cutting hours waits a day, just like budget changes do, and you can't take hours off a day that's already locked.
* `Save only on Wi-Fi` keeps saves off mobile data. On a metered network, or when the phone can't tell, a save waits for Wi-Fi (or any network that isn't metered) for up to 30 minutes. A waiting save doesn't take one of the `Saves at once` spots, and you can cancel it from the Downloads page. Leave Wi-Fi in the middle of a save and it stops cleanly, with the finished files kept. Saving a frame still works anywhere. It's off by default.
* `Save box for chat stickers` in Downloads turns off the Save media box Hushfeed opens when you tap a sticker someone sent you in a chat. With it off, the tap only does what TikTok does (#274).
* `Let other apps play until a video starts` sits under `Mute feed videos` in Playback. With it on, opening TikTok or going back and forth to your messages doesn't pause music from another app anymore. TikTok takes the sound once a video actually plays. It's off by default (#283).
* New `Keep unsent messages` switch in Inbox. When someone unsends a message to you, it stays in the chat, and `Mark kept messages` can add "(unsent)" after it. Messages you unsend yourself still go away, and `Clear kept messages` turns the kept ones back into TikTok's usual notice. It's off by default. Thanks to @maayan080 (#291).
* `Hide the Service+ row under LIVE previews` sits with the LIVE switches in Playback. A LIVE in the feed can carry a Service+ line under the creator's name, like "Ask me anything", and this keeps it off. The line also stays with its own LIVE now. It used to hang on from the LIVE before whenever the row came back on screen, so a LIVE with no Service+ item showed the last one's. The switch is off by default (#94).
* With `Latest first on Following` on, every Following read after the first asks TikTok for 30 posts instead of its smaller count. A long list takes fewer reads, and fewer newer posts turn up after you've already scrolled past older ones (#226).
* The profile card in a LIVE room works like a profile now. Long press the bio to copy it, the name to copy the name, or the username to copy the user ID. A small copy mark after the username copies the handle with one tap (#268).
* `Hide TikTok Shop` takes the shop buttons out from under captions too, the ones that link to a product or open a shopping search with the bag icon. A plain search tag under a caption still shows (#271).
* `Custom launcher icon` has a `Notification icon` option now. Pick Hushfeed's H and TikTok's notifications show a sharp H in the status bar instead of the note. TikTok ships that note as one small picture that gets stretched on most phones, so it often looks soft. Leave the option alone and nothing changes (Discussion #114).
* `Sound format` has a third choice, MP3. Both sound saves (the one beside a video and the long-press `Save the original sound`) can come out as a plain .mp3 that plays anywhere. A sound TikTok already sent as MP3 is saved untouched, and anything else is converted on the phone at its own sample rate. MP3 works on every Android version, so the row doesn't grey out below Android 10 anymore. If a conversion fails you get the sound the way TikTok sent it (#273).
* `Also on opened videos` (under `Hide the search button on the feed`) has a `Hide the Back button there too` switch now. It also takes away the Back arrow beside that hidden search bar, so a video opened from search or a profile shows nothing at the top. Your phone's back gesture still works (#251).
* With `Block author button` on, a LIVE that shows up in For You gets the block button too. One tap blocks its host, and the feed moves on like it does after a video. The sound, feedback and mute buttons stay off LIVEs, since they don't apply there (Discussion #138).
* New `Create stickers` patch, on by default. A patched app only gets the basic comment sticker panel, which has no way to make a sticker, so its Saved page gets a Create button. Pick a photo and it shows up first in Saved a moment later, ready to send. A video's share sheet gets `Make sticker` after Download too, and that turns the video's picture into one of your saved stickers (#156, #88).
* New `Keep recent stickers` patch. The sticker panel's Recently used row stays filled after a restart or an account switch now, and your four newest show above Saved. Each account keeps its own row, and nothing is kept while you're signed out (#156).
* `Hide surveys` also hides the Not interested and Interested buttons TikTok sometimes lays over a video (#293).
* `Custom launcher icon` has a Material You style. On Android 12 and up the note and its background take colors from your wallpaper and switch with dark mode, even with themed icons off. Older phones get white on black. A new Icon background color option takes any color written like #1E88E5 and puts it behind the note, or behind your own picture, in any style (#280).
* `Leave after no touch` under Screen time is for anyone who falls asleep with the feed playing. Set it to a number of minutes and TikTok stops the video and goes to the background once nobody has touched the screen for that long, with a short message saying why. Any touch starts the wait over (a key press or a mouse wheel counts too), and so does opening a sheet like Share or the comment menu. It's off until you set it (#266).
* `Show when an account was made` puts "Joined Jan 2020" under the @username on someone else's profile, next to the follow label when that's on too. TikTok doesn't send the date, but every account's ID carries the time it was made, so it's read from there. Very old accounts from the musical.ly days have short IDs with no time in them and show nothing. The same date now fills the Joined line in Account facts when TikTok leaves it out. It's off until you turn it on.
* What's new comes in Simplified Chinese now, the way the settings already did. A phone set to Simplified Chinese gets the translated notes instead of English ones, and Traditional Chinese still gets English.
* The Feature Gate Lab has a restart button now. It shows up on the Lab page once a change needs a restart, the same as on the settings pages, and TikTok opens back on the Lab afterwards. Rules saved while overrides are off don't add to the restart count, since TikTok hasn't read them. The messages after forcing, turning off or resetting gates don't tell you to restart anymore. With overrides off there's nothing to restart for, and with them on the button is right there. Turning overrides on or off still says to restart, since that always needs one.
* Hushfeed builds on Morphe patcher 2.1.0 now, so it needs Morphe Manager 2.3.0 or newer, or morphe-desktop 1.20.0 on a computer.
* The patch bundle is signed with Morphe's own bundle signature, and the source lists the matching public key. Manager can use it to tell whether a later download really came from Hushfeed.

### Fixes

* Opening a search result that lives far down a page, like `Double tap` or the Liked grid sort in Feed screen, now lands on that row. It used to open the page at its top, so you had to scroll a long way to find it.
* With `See-through bottom bar` on, the "Swipe up to skip" line on a suggested account card in For You sits above the tabs again instead of behind them (#261).
* The floating tab pill is a little taller now. It reaches just above the bar and the tabs sit in its middle, so the Home icon and its name stay inside the highlight instead of poking out over it. The caption and the video's progress line move up to match, so the line no longer rides on the pill (#259).
* With `Automatic Clear display` on and no delay, opening a second video from Favorites, Likes or a profile no longer flashes TikTok's search bar at the top for a split second before it clears (#84).
* With `AMOLED dark theme` on, the activity center's card is black (or your picked color) instead of TikTok's dark gray. Those history pages are web pages inside TikTok, so the theme never reached them before (#263).
* `Hide unverified content notices` also takes the "Caution · May contain inaccurate information" strip off videos people share with you in messages. That label travels inside the message itself, so the switch didn't reach it before (#258).
* A long press on someone else's bio copies it now. Before, it only got TikTok's translate bubble, because TikTok draws other people's bios with a different part of the app than your own (#247).
* With `Open the comments at full height` on, the sheet stops below the status bar instead of running under the clock and battery icons, and the first video after opening TikTok gets the full height too instead of the usual two thirds (#261).
* Categories open and close right under their rows in the main list. Search shows the matching controls in that same list, and a category you opened stays open after you rotate the phone or restart TikTok.
* The big cards on the settings home page are a compact full-width list now, and Quick setups is gone.
* Country flags and codes stay next to names written right to left (#258).
* With `See-through bottom bar` on, the name and "Tap to watch" line of LIVE previews and mini dramas stay above the tabs (#250).
* The grid sort control has a 48 dp touch target, so it's easier to hit.
* The grid sort control hides while its grid isn't showing and comes back with the grid.
* If a sort change can't be saved, the grid keeps the order it had.
* Choosing Original order keeps the current grid's sort menu available (#180).
* Comments beside the video measures its width the same way when it lays out and when it decides whether to rebuild (#253).
* In Inbox, a reused chat picture now opens the current creator's Story on the first tap when Story-first is on (#233).
* The video stays paused when a link in its comments opens another page. Leaving the tap-to-start cover for another tab keeps its feed paused too (#257).
* Notification reports in Diagnostics count how many notifications were registered and posted, and leave out what the messages said (#126, #222, #86).
* TikTok stays in the app list Android 14 and newer show when you record a single app.
* Hold a settings-search switch to reveal and highlight its control in the main list (#248).
* Startup checks record which player drew the first frame, timed with a clock that never jumps backward (#150).
* Exporting a recovered recording writes in big chunks now, so a large file doesn't take ages to save.
* Recovery Retry keeps the recording's original stop reason instead of saying TikTok closed. Recovery dialogs follow Hushfeed's theme.
* Screen recordings check storage as they run and keep recovery files until the saved copy is verified. Interrupted recordings can be retried, exported or deleted.
* The first frames of a screen recording each keep their own timestamp while the sound is starting.
* Screen recordings keep their first video frames while the sound is still starting up.
* Screen recording releases audio resources when sound can't start. Its save notice now says when the recording has no sound.
* Screen recording now asks Android to capture only the patched app's sound.
* Service+ cleanup checks the first entry in a LIVE preview now, the same one TikTok decides to show (#94).
* The comment pause can tell the first frame is playing before TikTok sends its first progress update (#151).
* `Hide TikTok's Auto scroll button` also hides the round Auto scroll button TikTok shows at the top right of the video on some devices (#234).
* The cover still TikTok flashes between videos grows with the picture under `See-through status bar` and `See-through bottom bar`. Only the video grew before, so every swipe showed TikTok's bands for a frame (#232).
* `Remove feed ads` also refuses the ad microseries ask for in their player. That request went around the feed ad filter, so an episode could still bring one (#286).
* Typing in a LIVE room's comment box reads light on the AMOLED dark theme. The panel went black with the rest of the room, but its text box kept TikTok's dark text and hint, so what you typed was dark on black (#267).
* `Keep a streak going` reaches names with an emoji or a space in them, and group chats. Those entries were cut at the first character a username can't hold, and the field's keyboard wouldn't even let you type them. A group is named the way your Inbox shows it, and one you haven't opened since the last restart is named in the answer so you know to open it (#289).
* Opening TikTok links from Telegram one after another no longer piles a whole For You feed under every profile. Memory stayed high and grew with each link, and Back went from feed to feed instead of out of TikTok. Now each link replaces the pages you'd opened from the last one, and Back from the profile takes you straight back to the chat you came from (#276). That holds when you open a video from the profile, share it and come back to TikTok through Recents. Back used to land on the home screen there.
* `Auto translate comments` works again on accounts TikTok moved to its newer comment list, where nothing got translated. Foreign comments switch to your language as they scroll in, and one you've flipped back with See original stays that way (#282).
* `Hide LIVE videos` catches the LIVEs TikTok slips into a For You page that's already on screen. Those used to get through because Hushfeed leaves TikTok's fresh inserts alone, and the other filters still do (#277).
* The translate icon at the top of the comments shows on while `Auto translate comments` is working, and turning it off now holds. It stays off on every video and every page you scroll to until you tap it back on or flip the switch. Before, it only reset the comments on screen, and TikTok put translation back each time the comments closed (#282).
* `Open the Story when a creator is LIVE` works on a creator's profile picture too. TikTok ranks the LIVE ahead of the Story there, so the tap went into the LIVE (#233).
* Saving a video on Automatic takes the tallest copy other players can open when it's taller than TikTok's own file. TikTok's clean file is often 720p H.264 with a 1080p HEVC listed right beside it, so saves came out smaller than they had to. With the watermark kept you still get TikTok's stamped copy (#240).
* Saving a story on Automatic takes the sharpest copy the story has, the one the player shows. With `Show download progress` or a few other download switches on, it used to save a smaller 720p copy. Thanks to @jutochoppa (#287, #155).
* Recording a LIVE's screen doesn't film the Record button anymore. It hides as the recording starts and comes back once the file is saved. The recording's notification has a Stop button, and leaving the room still stops and saves it (#265).
* `Sign in without a passkey` says what to do when TikTok's 2-step check still asks only for a passkey. That page lists only the ways your account has set up, so add email or text as a way to verify on tiktok.com or another phone first, then sign in (#102).
* `Remove creation tools` never empties the face model on its own anymore, on a build with no editor and effect files, since that left face effects and Beauty unable to find a face (#285). TikTok 47.6.3's split bundle has those files again, so it now works there like it does on the universal APK and the Create tab stops working. Leave it out if you make videos.
* When TikTok turns down a like, Hushfeed tells you. The heart still fills when you tap it, but a like the server refused is gone after a restart, so the first one each session now shows TikTok's reason, or its error code when it gives none. Comment likes count too. With logging on, the diagnostics report says whether each like went through (#269).
* Videos you liked or saved stay on your Liked and Favorites grids now, even when they carry an ad, a paid partnership or a commission mark. `Remove feed ads` and the other feed filters used to take those off the grids too, so a like went through but the video never showed on Liked. The For You and Following feeds still drop them (#269).
* The Chinese message for a refused follow says 关注 now. It used to read "follow" as "the following".
* The floating tab pill blurs a LIVE preview in For You behind it too. Ordinary videos were already blurred there, but a LIVE's stream showed sharp through the glass (#259).
* Around 140 pop-up messages are shorter now, so they fit in the two lines Android 12 and later gives them. The longer ones got cut off partway through, often right where they said what to do next. For some of them the English already fit, and only the translations were trimmed.
* The Feature Gate Lab's pop-up messages fit in two lines now too, and so do the ones you get when a settings change that was cut short gets sorted out on the next launch. An import that brings in nothing new opens the same results dialog as any other import, so you can see what already matched or isn't in this TikTok version. That dialog has no Undo button, since the only thing left to undo would be the Lab change before it. Short hints like "Enter a number" no longer end in a stray full stop, in the Lab or in number fields.
* The Simplified Chinese settings read more evenly. They talk to you the same way throughout and use one word each for an account and a region. Galaxy Store and AppGallery show their real store names, and a few labels that came out wrong, like Own profile counts and Override store region, now say what they do.
* Comment search no longer undoes the keyword filter on translated comments. With both on, a translated comment the filter hid got its space in the list back every time the list drew it again. It now stays hidden whatever the search box holds.
* Picking a download folder that can't be used, like one under Music or on an SD card, opens the folder box again with the folder you picked and the reason under it. It used to be a pop-up message, and the list of allowed folders in it got cut off.

### Build

* Every LIVE preview and drama label that See-through bottom bar moves is checked against the supported TikTok APK.
* The auto-advance audit follows the video player itself instead of per-video labels. A clip that doesn't finish, or playback it can't read, leaves the check inconclusive.
* The whole-app walk checks the installed build and its patch options.
* Patch audits check the installed APK and which patches were picked. Results from another app, or from a patch left out of the build, only count as history.
* A patch audit waits for the full diagnostics report before it calls a switch missing. With no video to look at, the checks that need one stay inconclusive, and the commenter region check reads the current cache trace.
* A patch audit stops counting for a build once the code it ran against changes, and a partial rerun leaves the older checks as history.
* The patch bundle carries Gson 2.15.0, up from 2.14.0. Morphe Manager uses it while patching to read the patch defaults.
* The Licenses page under About and the NOTICE file now credit De-Vanced, where a few of the build files came from. Those files, and the telemetry patch taken from hxreborn's fork, now link the copies they were actually taken from instead of ReVanced pages that never held them.
* Releases don't carry `release-receipt-<version>.json` anymore. The bundle is byte reproducible, so you can build the tag yourself and compare the checksum.

## 0.79.0 (2026-10-24)

### Features and fixes

* On PineDrama, Hushfeed's settings now tell you to restart PineDrama instead of TikTok. That covers the note under each switch, the restart button that shows up once you flip one, the saved message and the Feature Gate Lab, in English and all nine translations. Other mentions of TikTok, like its servers or the TikTok Sans font, stay as they are (#156).
* New `Hide spam comments` switch in Hushfeed settings > Comments, off by default (#187). It hides bot comments that send you to their profile or a "link in bio", spell out a website, hand out a Telegram or WhatsApp contact, or offer free followers. It knows the common phrasings in English and the languages Hushfeed's settings come in, plus French. Your own comments stay, and so do the creator's and any they pinned or liked, so a "part 2 in my bio" from the creator still shows.
* `Hide videos you have already seen` takes watched videos out of For You again (#172). TikTok reads each new page once before handing it to the feed. The switch sits that first read out, as it does on lists you open yourself, but everything the read kept was then remembered as allowed and never checked again. Now the page gets checked against what you've watched once TikTok hands it over, and your watch record starts loading during that first read so it's ready in time.
* With AMOLED dark theme, the `Add comment...` bar under a photo post you open from search, a profile or a link is black now (#171). TikTok leaves that bar see-through, and a photo runs on underneath it, so the photo showed through where a video post shows black.
* `Use an imported font` now works on PineDrama (#243). PineDrama doesn't carry TikTok's own fonts, so its text fell back to your phone's font and the imported one never got used. It now draws in your font at the weight the app asked for, so bold text stays bold.
* Feature Gate Lab's `Scrolling comments on videos` preset tells you before you apply it that comments only scroll on videos TikTok has turned them on for. Each video carries its own flag from TikTok's server, so most videos look the same with the preset on (#98).
* New `Allow photo comments` patch for PineDrama, with its switch off by default (#156). PineDrama hides the gallery tab in the comment box for everyone, even though TikTok's server allows photo comments. Turn the switch on in Hushfeed settings > Comments and restart, and the comment box asks the server like TikTok does.
* PineDrama moves to 47.5.3 and 47.4.3 is dropped, so grab the new PineDrama from APKMirror before you patch it again. Six more patches run on it now: `Advanced downloads`, `Automatic video advance`, `Hide inbox items`, `Hide profile shortcuts`, `Open the comments at full height` and `Show the progress bar`. PineDrama 47.5.3 has no stories, HD upload choice or foldable comment panel, so `Story controls`, `Always upload in HD` and `Foldable split comment view` are TikTok only now. That makes 95 patches Morphe Manager offers for PineDrama. The rest lean on TikTok's LIVE rooms, feed buttons or resources that PineDrama doesn't have (#156).
* New `Report a newer phone to effects` switch, off by default (#176). Effects ask TikTok's server whether your phone can run them, and on some older phones the answer is "This effect doesn't work on this device". With the switch on, the effects server is told you have a Galaxy S24 Ultra. Sign-in and everything else still see your real phone. An effect your phone really can't run may still fail or look wrong.
* New `Load all saved stickers` patch, with no switch. PineDrama's sticker panel loaded only the first 100 stickers you saved and never asked for more, so the rest were missing from Saved. It now asks for all of them in one go. TikTok gets the same first request, and it still loads more by itself past that (#214).
* New `LIVE recording source` choice under `Record LIVEs you watch`. `Stream only` saves the room's own video like before. `Screen` records what your phone shows while you watch. Android asks to allow screen recording each time, and Stop saves it. The app's sound comes along when TikTok has the microphone permission, otherwise the recording is video only (#37).
* New `Blur the video behind the bar` switch under `Liquid glass look`. It frosts the glass pill with a soft blur of the video behind it, off by default, on Android 12 and up (#231).
* With `Dark LIVE panels in dark mode` on, the light pieces left in a LIVE room go dark too. The navigation bar under the menu a long press in a room opens stays dark now, even when TikTok turns it light again. The tiles in the host's profile card and the fan club's tab strip and card turn dark, and the text and icons on them turn light so they stay readable (#159).
* `Tag saved videos with their details` now tags the videos TikTok actually sends. Their files carry a short list of TikTok's own fields where the tags go, and the switch left those files alone, so every save came out with no title, creator, date or link. The tags go in now, and TikTok's fields stay in the file beside them.
* `Hide TikTok's Auto scroll button` also hides the Auto scroll switch that tablets and unfolded foldables show beside the avatar on each video, and it works with `Auto-advance videos` off now. Before, that switch stayed, and the hide only worked while Auto-advance was on (#234).
* The README's install steps now say which 47.5.3 file to get. Morphe Manager on a phone should patch the bundle (`.apkm`), because on a device with 3 GB Manager ran out of memory on the APK and patched the bundle in about a minute. A computer should patch the APK. The out of memory tip under Patching stalls partway points to the bundle too, and step 6 says to uninstall the Google Play TikTok first, which logs you out.
* With `Keep Clear display across videos` off, the tabs, the caption and the buttons now come back as your swipe lets go, so the next video arrives with them. Before, it settled full screen first and then jumped when they showed up again. A Clear display you turn on from TikTok's long-press menu also stays on now instead of switching itself off as the menu closes (#232).
* With `See-through bottom bar` on, the caption, the buttons and the search bar don't drop down over the tabs for a moment after each swipe anymore (#232).
* Long press set to `Save the frame on screen as a photo` works again on 47.5.3. TikTok's player now draws each video into a layer of its own under the feed, so the save only found an empty view and said the frame couldn't be read. It reads the player's layer now, and the photo comes out at the video's own size with no caption or buttons, on the feed and on videos opened from a profile.
* `Remove feed ads` also takes out the smaller Lemon8 card in For You, the one titled "Your daily dose of inspiration" with a Lemon8 post and Open Lemon8 under it. It's built differently from the full-screen Lemon8 card the switch already removed, so it slipped through on 47.5.3.
* The `Show how many were filtered` label and the `Show what is left of the budget` label stay off the Shop tab and the Nearby tab now. Both showed there because the Home tab stays selected on those tabs, and the filtered count sat right over their search boxes. They still show on For You and Following.
* With `Dark LIVE panels in dark mode` on, a room's viewer ranking opens dark again. A shop room's Top customers ranking still keeps TikTok's light look, because its tab titles came out dark on dark (#159).
* The README says how much memory morphe-desktop needs on a computer. With every patch picked on 47.5.3 it runs out at 1 GB, Java's default on a 4 GB machine, and finishes at 1.5 GB, so start it with `java -Xmx2g` (#220).
* With `Double tap` set to `Do nothing`, or every corner of `Double tap by corner` set to it, a tap on a video pauses or plays the moment your finger lifts. TikTok used to hold each tap for a beat in case a second one followed, and two quick taps counted as a double tap that did nothing. Now each one counts (#239).
* The build uses Gradle 9.8.2, up from 9.7.1. The build files now name the Guava advisory by its CVE number, CVE-2026-102554, because GitHub's global advisory database doesn't list its GHSA id.
* The README now lists the parts of Hushfeed's settings that an add-on bundle patched in beside it can count on, and a test fails if one of them changes. Anything else in the settings code can still move between releases.
* What's new now carries only the newest releases' notes, and its Full changelog button has the rest. Every release since 0.60.0 used to be built in, in all nine languages, and those notes alone were about 14% of the extension's size.
* `Glass lens on the current tab` slides to the next tab even after you've sat on one tab for a while, or when TikTok takes a moment to open a tab for the first time. Before, it only slid when you tapped quickly, and in both of those cases it jumped instead (#231).
* With `Automatic Clear display` on, a search result you open again from TikTok's own search clears again, even when you brought its buttons back by hand the last time you watched it. Before, it remembered that and stayed uncleared (#84).
* `LIVE recording quality` also offers the presets from a LIVE room's own quality menu: Original, 1080p, 720p, 540p and 360p. If the room doesn't have the one you picked, the recording takes the closest one below it, or the closest above when nothing lower is there. A room's 60 fps streams count as the quality they're in, so 1080p in a 1080p60 room records the 60 fps stream instead of falling back to 720p (#203).
* When the Download quality list stops below 720p, it now also offers the video's own H.264 or HEVC version if that one is taller. The diagnostic report has a new section for the last video you opened the list on, with each quality it offered and why any others were left out (#240).
* `Show where commenters are from` finds a country more often. It remembers someone's country from their earlier comments and from videos of theirs you scrolled past, and it reads one more of the country fields TikTok sends with an account (#201).
* `Latest first` on the Following tab now keeps everything below the video you're watching in date order as more posts load. A newer post that shows up late moves up right after your video, and nothing you've already scrolled past moves. It also asks TikTok for twice as many posts on the first load, so a newer post is less likely to turn up after the first video is already playing. When TikTok opens fresh, it no longer starts the Following tab on the post it saved from last time, which was usually older than everything loading under it. The first video now comes from the new, sorted list (#226).
* Sorting a profile or Liked grid now has Least viewed first and Least liked first. While an order is on, the grid keeps loading by itself (up to 300 videos) so the order covers more than the first screen, and a button in the grid's corner changes the order right there. When you open a video from a sorted grid, swiping up goes on in the grid's order too, where it used to follow TikTok's. On the Liked tab the button sits under TikTok's note about who can see your liked videos instead of covering it (#180).
* New switch under `Remove avatar rings`: `Open the Story when a creator is LIVE`. When someone who's LIVE also has a Story, tapping their picture on their profile or on your chat with them in the Inbox opens the Story, and tapping it again joins the LIVE. It starts off (#233).
* With `Record LIVEs you watch` on, a LIVE room's Share sheet has a `LIVE recording quality` row. Tap it to pick the quality the next recording uses without going to Hushfeed settings (#203).
* With `Offer LIVE quality in more rooms` on, Share > Video quality also shows in gaming and football LIVE rooms. TikTok left it out of LIVE Studio rooms and rooms that support low latency (#37).
* In dark mode, the newer Video quality picker in a LIVE room's menu is readable again. Its rows sit on a white card, and Original, 1080p and the rest came out light on it, so they were hard to make out. They turn dark on the card now (#57).
* With `Dark LIVE panels in dark mode` on, a LIVE room stays dark when your phone switches between light and dark while the room is open. Before, its Share sheet opened white until you left and came back (#159).
* New switch under Share sheet: `Allow Add to Story anyway`. When a creator turned off content reuse, it brings back Add to Story in the share sheet (the button in the row of actions and your story's bubble at the start of Send to) and on their stories, like `Allow Duet and Stitch` does for those two. TikTok may still refuse the post (#88).
* With Region spoof's `Match locale and timezone` on, chat date headers follow the preset's time zone now instead of the phone's clock (#184, #198).
* New `Turn on Thoughts` switch in Hushfeed settings > App. It shows Thoughts on profiles and in your inbox, plus the prompt to share one, for accounts TikTok left out. It starts off, and TikTok's servers can still refuse a post (#186).
* `Keep photos as TikTok sent them` now also covers stickers that don't move, and `Download original photos` keeps TikTok's own file when it's on (#229).
* `Keep the screen's brightness in the camera` now also covers the front flash and the fill light, which used to push the screen to full brightness on their own. The flash still turns the screen white, just at your own brightness (#200).

## 0.78.0 (2026-10-22)

### Features and fixes

* Hushfeed now supports TikTok 47.5.3 and drops 47.4.3. Grab the 47.5.3 APK from APKMirror and patch it with the same signing key, and your login and settings carry over. PineDrama stays on 47.4.3.
* `Remove unused language packs` now patches PineDrama 47.4.3 too. Its language files list the same 25 languages as TikTok's but word the list differently, and the patch stopped at that instead of trimming them.
* `Search loaded activity` puts its search bar back on the Inbox's Activity page. Since 0.77.0 the bar never showed up, because Hushfeed was still looking for TikTok's list under the names an older TikTok gave it.
* New `Double tap by corner` switch under `Double tap` in Hushfeed settings > Feed screen. Turn it on and each quarter of the video gets its own double tap choice, so the top left can open the comments while the bottom right keeps TikTok's like. Off, `Double tap` works like before. The idea and first version came from @OmerKurdi79 (#232).
* Settings search remembers what you looked for. With the box empty it lists your last ten searches, newest first. Tap one to run it again, tap the bin to forget it, or clear the list at the bottom. A search is kept once you press search on the keyboard, open one of its results or flip a switch it found, and the list stays out of backups (#232).
* New `Keep Clear display across videos` switch in the Clear display part of Hushfeed settings > Feed screen. It's on by default, which is how Clear display has carried over until now. Turn it off and a Clear display you turn on by hand lasts for that video only, so the next one starts with its buttons showing (#232).
* Patching is faster. Many patches used to search every class in TikTok for the code they change, and now they look it up by a string, a number or a name the patcher already keeps an index of. With every patch on 47.4.3, a desktop run went from 89 to 60 seconds and the patching step itself from 54 to 26. The APK that comes out is the same.
* `Sort loaded videos on profile grids` sorts the videos a profile or Liked grid has loaded. You can put the newest or oldest first, the longest or shortest, or the most viewed or most liked. Pinned videos stay first, videos with no value for that order go last, and new pages are sorted in as you scroll. `Original order` is TikTok's own. It only changes videos the grid has already loaded, not the ones it hasn't fetched yet (#180).
* `Fit the video to the screen` now shows photo slideshows whole on a squarer screen too. Each slide sits centered with black above and below instead of losing the top and bottom, and swiping, the dots, the caption and the music line work as before. On a normal tall phone nothing changes (#188).
* New `Keep captions available` switch under Hushfeed settings > Feed screen > Captions. TikTok hides the Captions switch in its accessibility settings, and the caption controls that go with it, for some accounts and regions. Turn this on and they come back. Captions still only show on videos that carry them. It's off by default and takes a TikTok restart to apply (#217).
* `Match locale and timezone to country` now makes that country's time zone TikTok's own from the moment it starts, daylight saving included. Before, only the zone TikTok reports changed. Hushfeed's own clocks (the daily limit's reset, the sleep timer and Auto streak's send time) stay on your phone's time (#184, #198).
* New `Seek bar on sound previews` switch under Hushfeed settings > Playback, part of `Show the progress bar`. When you play a sound's preview on its page, a line along the bottom of the cover shows how far in you are and how long the preview runs. Tap or drag it to jump around in the preview. The line goes away when the preview stops, and a sound that can't be skipped through keeps TikTok's own controls. It's off by default (#185).
* `Keep faded controls in Clear display` keeps the like, comment, save and share buttons on screen again. Newer TikTok builds hide the whole button column at once in Clear display instead of each button, so the buttons stayed away even with the switch on (#209).
* The diagnostic report no longer calls the video controls broken for accounts without the Following stories button. TikTok only shows that button to some accounts, and every Clear display without it got counted as a missing part (#209).
* The diagnostic report can now say which LIVE room a comment went to. Turn on `Log diagnostics`, and each LIVE comment line carries a short code for its room and for the room you entered last, so two comments can be compared without showing any room id (#110).
* Hushfeed now needs Morphe Manager 2.0.0 or newer. Update Manager before you patch. It's built on Morphe's 2.0 patcher, which only unpacks the parts of TikTok a patch asks for, so patching takes less time and memory. With every patch on, a desktop run took about half as long. From a computer, use morphe-desktop 1.19.0 or newer. Manager 2.0 no longer has the `Process runtime` memory setting, so the install steps now say to leave `Use embedded VM` on under Manager's Settings > Patcher.
* New `Hide Balance in the profile menu` switch under Hushfeed settings > App. It takes Balance out of the menu your profile's top right button opens. Your coins and gifts don't change. It's off by default (#194).
* New `Keep photos as TikTok sent them` switch under Hushfeed settings > Downloads > Photos and stickers. Photos, covers and story photos you save stay the HEIF or WebP file TikTok sent instead of turning into a JPEG, for editing apps that read those. Some galleries and computers can't open them, so it's off by default (#229).
* New `Glass lens on the current tab` switch under `Liquid glass look`. A smaller piece of glass sits behind the tab you're on and slides over when you pick another one. With animations turned off in your phone's settings it just moves. The tabs and their tap areas don't change (#231, #124).
* New `Hide the TikTok Minis icons in the profile menu` switch under Hushfeed settings > App. It keeps the TikTok Minis entry in the menu your profile's top right button opens and hides the row of app icons under it, so the menu is shorter. It's off by default (#230).
* New `Turn off the swipe to the side menu` switch under Hushfeed settings > Feed screen. With it on, swiping right on For You doesn't open TikTok's side menu with Your orders and TikTok Minis, so the swipe goes to the next tab instead. It's off by default (#213).
* New `Don't auto translate videos` switch under Hushfeed settings > Comments. With TikTok's Always translate on, it translates video descriptions and captions by itself in For You, Following and Search. Turn this on and videos stay in the language they were made in. Comments follow their own switch, and tapping See translation still works on any video. It's off by default and takes a TikTok restart to apply (#194).
* With `Accent color` on, the unread count on the Inbox tab and the small unread dots now take your color too. The LIVE bubble over the Inbox tab already did, so the bubble and the count under it didn't match. Warnings still stay red (#192).
* New `Open the comments at full height` switch under Hushfeed settings > Comments. TikTok opens the comment sheet part way up the screen, and with the switch on it opens all the way to the top. Dragging it down still closes it. It's off by default (#191).
* New `Keep the screen's brightness in the camera` switch under Hushfeed settings > App > System. TikTok turns your screen brighter when you open its camera, and keeps it that way through editing and posting. With the switch on, the screen stays at the brightness you set. It's off by default (#200).
* New `Long-press Profile for Watch history` switch under Feed tab navigation. Holding the Profile tab opens TikTok's Watch history right away instead of four menus deep, and a tap still opens your profile. It's off by default. On accounts where holding Profile switches accounts, the switch takes over that press while it's on (the name at the top of your profile still switches) and hands it back when you turn it off (#199).
* In Simplified Chinese, "Profile" in Hushfeed's settings (the bottom tab lists, `Open TikTok on` and the Profile section heading) read "company profile". It now says 个人主页.
* New `LIVE recording quality` choice under `Record LIVEs you watch`. `Same as the room` keeps recording what you're watching, like before. `Highest` records the best stream the room has even while you watch it lower, and `Lowest` keeps the file small (#203).
* Turning on `See-through bottom bar` while TikTok is open now keeps the video running behind the tabs as you swipe. Before, the first swipe brought the black strip under the video back, and it stayed until TikTok was restarted. Hushfeed measured the next video while it was still sliding into place and took it for a caption pushed under the tabs (#145).
* New `Hide the AI Cast button` switch under Hushfeed settings > App > Posting. It takes TikTok's AI Cast button off the camera's side toolbar, the same way TikTok already leaves it out of duets, stories and the DM camera. It starts off.
* New `Latest first on Following` switch under Feed filter. Each batch of posts the Following feed loads now plays newest first. TikTok still decides what goes in each batch, so a post from the next batch can be newer than the ones before it, and ads and LIVEs stay where TikTok put them. Restart TikTok after turning it on (#226).
* On a Galaxy, a font picked in Settings > Display > Font size and style now shows on Watch history, Activity center and TikTok's other web pages too while `Use system font` is on. Those pages kept Android's standard font before, even though the rest of TikTok followed your pick (#7).
* With `See-through bottom bar` on by itself, a portrait video now reaches the bottom of the screen behind the tabs. TikTok kept centering the picture in the taller space, so it stopped short and the bottom of the bar sat over a black band. The picture grows just enough to cover it, the same way `See-through status bar` fills the top (#145, #218).
* New `Where the time goes` choice under `Show the time beside the progress bar` in Playback. Pick `Above the bar` and, in the main feed, the caption and the buttons on the right (the music disc too) move up a little so the time fits over the right end of the bar. If something else still sits on that spot, the time stays beside the bar. Picking `Beside the bar` again or turning the time off puts everything back where TikTok had it, and so does pausing Hushfeed (#173).
* With `Accent color` on, the "You may like" words on the search page and the dot before each one now take your color too, whether it's a preset or the wallpaper's. TikTok sends those words with a red of their own instead of using the app's colors, so they stayed red before (#163).
* Two new rows under Hushfeed settings > Downloads. `Saves right now` lists the saves under way, oldest first, and says what each one is doing or how many saves it's waiting on. Its Cancel takes a save out of line, or stops a save of several files after the one it's on. Under them, the last five saves that finished stay listed, each with what it said when it was done (like "Saved 27 videos") or a note that it was cancelled or stopped on an error. `Saves at once` sets how many saves run together, from 1 to 3, and the rest wait their turn (#27).

## 0.77.0 (2026-10-20)

### Supported apps

* PineDrama moves to 47.4.3, the build APKMirror got on 2026-10-19, and 47.1.4 is dropped. The same 90 patches apply to it (#156).

### Features and fixes

* A TikTok link tapped in Telegram now opens TikTok as its own app instead of inside Telegram. The two used to share one card in Recents, so going back or swiping TikTok away closed Telegram too. Other apps that open links the same way get the same fix, and links from your browser open as they always did (#227).
* `Fade the video controls` reaches the avatar, like, comment, save and share buttons on TikTok 47.4.3 again, and Clear display with a fade level keeps them in sight at that level. On 47.4.3 Hushfeed looked for that column under the name of a thin strip at the top of the video, so the buttons stayed at full strength and a faded Clear display let TikTok take them all away. `Hide the right column` and `Burn-in guard`'s dimming reach the column again too (#209).
* The Inbox switches work on TikTok 47.4.3 again, and the back arrow no longer shows on top of the add people icon. Hushfeed took the Inbox header for the list on 47.4.3, so it treated the header's icons as rows and showed the arrow TikTok keeps hidden there, while `Hide archive`, `Hide conversations` and the other row switches never reached a row. Turning off `Hide the add people icon`, `Hide the Inbox search button` or `Hide activity status` now only brings back what it hid, and leaves alone a header icon TikTok hides on its own (#221).
* Patching needs far less memory at `Turn off haptics`, `Allow screenshots and Circle to Search` and the privacy patches. Finding TikTok's haptic calls used to make a record for every method that touched a view, about 700 MB of allocations on 47.4.3, and patching ran out of memory there with a smaller heap. The calls are now looked up by name, which takes about 20 MB (#220).
* With `Hide the comment bar on opened videos` on, a video or photo you open from a sound's page keeps its spot above TikTok's red `Use sound` bar. The post used to stretch down under that bar, so the bar covered the end of the caption, See translation, the progress bar and the time (#153).
* New `Liquid glass look` switch under `Floating bottom bar` draws the floating tab pill as glass. It's lighter and more see-through than the plain dark pill, brightens toward the top, and has a bright rim along its top edge where the light catches it. The tabs stay exactly where they were (#218, #124).
* New `Remove voice tools` patch, off unless you pick it, removes TikTok's speech recognition files and saves about 16 MB. With it in, voice search, naming a song by listening, talking to TikTok's AI assistant and TikTok's music check on videos you post all stop working (#213).
* A new Region switch, `Keep the For You feed on your real SIM`, keeps the SIM you set in `Override SIM details` for sticker search, PineDrama's episodes and the rest of TikTok, while each For You request goes out with your phone's own SIM country, operator code and carrier. With `Match locale and timezone` on, For You also gets your phone's real locale country and time zone back. TikTok reads the SIM once as it starts and uses that one answer for its feature checks and its feed alike, so the For You request is where the two can be told apart. The row needs the Region spoof patch in your bundle next to SIM spoof (#214, #215).
* `Filter the LIVE feed` leaves the LIVE row in your Inbox and the Following tab's LIVE row alone, apart from blocked creators. TikTok fills those rows through the same page handler as the LIVE feed, so the viewers, followers, gaming and category rules were thinning out the creators you follow too (#212).
* A copy made with `Run beside the store app` gets its bottom navigation, share sheet and video control tweaks back. The renamed copy didn't count as TikTok, so every view name written for 47.4.3 came up missing in it (#209).
* `Remove content credential and card scanner assets` no longer crashes TikTok when you tap the gallery icon while replying to a comment. The photo picker started TikTok's content credential service, which loaded the emptied library and took the app down into safe mode. The service now stays unstarted, and a photo you pick carries no content credential (#211).
* `Show the progress bar` also shows the bar on videos that open behind a sensitive content warning. TikTok kept treating them as covered after you tapped through, so the bar stayed off on those videos even with the switch on (#208).
* `Use system font` and `Use an imported font` now reach Activity center, Watch history, Comment history and TikTok's other web pages. Those screens are web pages inside the app, so they kept TikTok's font. Websites you open in TikTok's browser keep their own fonts. An imported font over 2 MB shows up there as your phone's font instead (#7).
* Hushfeed's downloads work again behind a proxy app running in fake-IP mode, the way Clash, mihomo, sing-box and Xray often run. Those apps answer TikTok's video and photo servers with stand-in addresses from 198.18.0.0/15 or fc00::/18, and Hushfeed turned every save down as a local address, while TikTok's own save still worked (#145).
* Holding a verified account's profile picture saves it again. TikTok 47.4.3 puts the blue check inside the @handle's text, so Hushfeed read the handle as somebody else's and asked you to open the profile again every time.
* `Hide suggested accounts` also takes away the "Suggested accounts" title on Profile > Find people. The suggestions under it were already hidden, so the title sat over an empty list.
* New `Dark LIVE panels in dark mode` switch under Hushfeed settings > Playback opens a LIVE room's panels dark while TikTok is in dark mode. TikTok kept the share menu, the fan club sheet and a host's profile card white even in a dark app, so they lit up over the stream. The daily ranking and TikTok's web sheets, like viewer rankings and a shop's Top customers, keep TikTok's own look, and light mode doesn't change (#159).
* `Hide the side menu button` takes the button away on accounts where TikTok builds the top bar from its own server rules. TikTok never asked whether the button should show there, so it stayed next to LIVE with the switch on (#128).
* `Hide comment box buttons` also takes the photo, @ and gift buttons out of the row over the keyboard. On 47.4.3 that row is built apart from the "Add comment..." bar, so they came back as soon as you started typing, and the photo button's empty spot stayed even after it went. The gift tile in that row's "+" panel goes too, and "+" itself goes when nothing's left in it.
* Turning `Hide comment box buttons` off brings the photo and @ buttons back right away. TikTok keeps the comment box around between videos, so they stayed hidden on every video until you restarted the app.
* Account facts shows an account's language again on TikTok 47.4.3. TikTok stopped sending the join date, region and language with the profile itself, so every line said Not sent. The language now comes from the account's own videos on the profile, and the join date and region do too whenever TikTok sends them there.
* `Copy the full link for short links` stops waiting as soon as you share to another app. When you picked More and then used Copy in Android's own share sheet, Hushfeed read that link once TikTok was back in front and swapped it, and Android showed its "Hushfeed pasted from your clipboard" notice. TikTok's own Copy link still gets the full link.
* With `Show the time zone` on, a language that has no short name for your zone writes it as "GMT-4" instead of "GMT-04:00". The longer form pushed the creator's name off the row in Italian on a narrow phone and cut the time short.
* Hushfeed settings search results show a setting's new value when you change it from a result and come back. They used to keep the old one, so `Caption background` still read Dark after you'd picked TikTok default.
* The Likes field in `Own profile counts` is translated now. It was the only English word in that editor on a phone set to another language.
* `Undo last restore or reset` in Hushfeed settings also gives the Feature Gate Lab its own Undo back. A restore that carried Lab rules threw that away, so after undoing the restore you couldn't take back the Lab change you'd made just before it.
* Tests now run a whole `Save videos without sound` save of a DASH video against a stand-in server. The saved file has to be TikTok's picture stream exactly as it arrived, with no sound track, the same rotation and length, and nothing left behind in the cache.
* New `Hide subscriber-only videos` switch under Feed filter. It hides the posts only a creator's subscribers can watch, the ones with a lock on them, from the feed, search and profile grids. A creator on your exceptions list keeps theirs, and your own posts always stay (#219).
* Three new `Caption height` rows under Captions lift spoken captions higher, up to 300 dp: one while the phone is upright, one while it's sideways, and one for the line `Keep captions in Clear display` leaves on screen. Each only moves its own caption, and 0 puts it back exactly where TikTok had it. `Caption boldness` replaces the `Normal-weight captions` switch with seven choices from Light to Extra bold, and reaches the kept Clear display line too. If you had the old switch on, it comes back as Normal, from a settings backup as well. Thanks to OmerKurdi79, whose branch these come from (#206).
* Double tap and Long press have a new choice, `Turn Clear display on or off`. It hides the buttons over the video the way TikTok's own Clear display does, and the same gesture brings them back without a like. It needs the `Remember clear display` patch, which keeps it on as you swipe, the same as after TikTok's own button (#136).
* `Hide the Tako bubble` also takes TikTok's AI answer card out of search results. That's the "TikTok Tako · AI summary from" card that answers a search typed as a question, above the videos. The rest of the results move up where it was.

## 0.76.0 (2026-10-18)

### Supported apps

* Hushfeed now supports TikTok 47.4.3, and only that one. 47.1.4 isn't supported anymore, so grab the 47.4.3 APK from APKMirror and patch that. PineDrama stays on 47.1.4.

### Features and fixes

* `Show only mutual friends on the Friends tab` goes by who reposted a repost again, not by whoever posted the video. 47.4.3 moved reposts into the ordinary Friends cards, so a friend's repost of a stranger's video was being hidden. The feed filters also reach the Reposts list on the Friends tab now.
* New `Show video length on profile grids` switch, beside `Show dates on profile grids`. It puts each video's length under its view count, on the same line as the date when that's on too. Photo posts and videos TikTok sent no length for get nothing added (#181).
* `Comments beside the video` now really opens the comments next to the video on a wide window, in PineDrama as well. TikTok's server tells phones they aren't tablets, and the feed then skipped the side panel even with the switch on, so comments still slid up over the video (#26).
* With `Caption background` on Dark or Black, the strip's corners are TikTok's small rounded ones again. The last fix copied TikTok's shape, and on some phones that copy came out much rounder than TikTok's own captions (#158).
* With Accent color's Follow the wallpaper option, the follow plus under a creator's avatar takes the wallpaper color too. It's a picture with the red drawn in, so it used to stay red. Now the patch splits it into a white plus and a circle the phone colors (#163).
* `Hide the comment bar on opened videos` also hides the Message bar that shows up in that spot on a mutual friend's video. It used to stay behind and sit over the caption (#153).
* When the music disc is the last button on the right side, it no longer sits on top of the progress bar and the time after the comment bar is hidden. The buttons now move up far enough to clear the disc too (#153).
* `Hide search suggestions` also stops the trending search that rotates in the grey text inside the search box. The box keeps its plain "Search" placeholder, and tapping search on an empty box doesn't run TikTok's pick anymore. PineDrama's search box gets the same treatment.
* `Hide the Tako bubble` also takes the "People also ask Tako" block out of search results. That's the list of questions with the Tako icon that sits between the videos, where each question opens Tako. The videos close up where it was.
* `Remove feed ads` also hides the hotel deals block in search results, the one with a cashback banner over hotels priced by booking sites. A landmark's place card and the Must Eat lists stay, and so do videos tagged with a hotel.
* With `Show the time to the second` on, a story's header shows when it was posted to the minute, like "3:04 PM", with the day in front when the story is from yesterday. Stories used to get the feed's long text with seconds and the time zone, which crowded the creator's name off the line.
* `Hide CAPTCHA popups` works in the first seconds after TikTok opens. TikTok checks in with its account servers by itself at every start, and the switch took that for you changing your sign-in, so a puzzle in those first seconds always showed. Real sign-in changes still let their puzzle through. With `Log diagnostics` on, the log also names the address of the first action that let a puzzle through (#111, #87).
* New `New device identity` row on the Privacy page, under `Hide root`, and PineDrama has it too. Tap it and restart, and the app wipes its data and comes back with a new Android ID and advertising ID, so TikTok's servers hand it a new device ID instead of the old one. Clearing the app's data in Android isn't enough for that, since the servers give the old device ID back when they see the same two IDs again. You'll be signed out, and your drafts and the offline videos saved inside TikTok go with the rest of its data. Hushfeed's settings, save records and seen history stay, and tapping the row again before the restart cancels it.
* Stopping a backup or an export while the file app had it no longer counts as a Hushfeed error, in PineDrama either. With the error toast debug option on, a toast used to pop up over the row's own answer once the file app finally let go, and the diagnostics log filed the stop under errors.
* Feature Gate Lab's Import loaded values takes a real export again. Since September it turned down every one, the Lab's own included, as "isn't a loaded-values export, or it's larger than the Lab accepts", because a full export holds about 15,000 values and the import stopped at 1,024. A file that's been unpacked from its .gz imports too. When the values that differ would take the Lab past its 1,024 overrides, it now says how many there would have been and changes nothing.
* When Feature Gate Lab turns something down and says why, like a change past its 1,024 overrides or a loaded-values file from another TikTok version, that's no longer logged as a Hushfeed error. With the error toast debug option on, a toast used to cover the Lab's own answer. A file the Lab can't read at all still counts as an error.
* `Remove unused language packs` no longer stops the whole patch run when its list names a language TikTok doesn't have, like `sr` (TikTok has no Serbian pack). That code is skipped and the patch log says so. A code that isn't a language at all still stops it, and the message now lists the codes this TikTok carries (#196).
* `Report a problem` leaves the bug form's What went wrong box empty, with What happened and What I expected shown as a hint. When the link filled them in, the box came back untouched on every report, and two people said it wouldn't take their text (#197, #201).
* Photo posts Hushfeed saves itself now count for `Check for already-saved videos` and get the ✓ from `Mark saved videos`. That covers photos saved with `Download original photos` on, posts saved with `Save photo posts as a video` on and anything picked on a profile grid. Saving one again offers Open or Save again, like a video does. Before, only videos were remembered (#197).
* Photo posts picked on a profile grid are saved as one video when `Save photo posts as a video` is on, the same as Download does on a single post. The picker used to save their photos every time (#197).
* Hiding Like in `Hide buttons in the right column` closes the column up like the other buttons do. Its row stayed behind as an empty space between the avatar and the comments (#190).
* New `Hide reply previews` switch on the Comments page. TikTok opens one reply under some comments before you tap View replies, often the creator's. With the switch on, those comments show just View replies, and tapping it still loads every reply, that one included (#193).
* `SIM country preset` now lists Serbia, Croatia, Bosnia and Herzegovina, Slovenia, Montenegro, North Macedonia, Albania and Bulgaria too. Each one fills in a real carrier from that country, and with `Match locale and timezone to country` on, TikTok gets that country's time zone (#198).

### Verification

* The native alignment checker now catches RELRO ranges that would make writable data read-only on 16 KB devices. Safely isolated RELRO segments remain accepted.
* The patch audit now checks saved results against their definitions, tested APK and build receipt, including the actual evidence files. Older or incomplete runs stay marked historical. Screenshot verdicts can't be applied to a different run.
* Device builds and audits now require an exclusive lease before accessing a test device. An expired or lost lease stops device commands. Local builds still work without one. The probe tools (strip-hunt, record-markers and every probe action) and the injected-register check take the same lease now, and they won't start while another task holds the phone.
* With `Log diagnostics` on, each card in the search results also logs its type codes (origin and token type, whether it's shopping, its popup type) and the names of the keys in its data. Of what those keys hold, only one-word type codes get logged, so the search and the card's text stay out of the log. That's what it takes to tell a hotel price card or a leaked search ad apart from a normal place card.
* `scripts/phone.sh` checks the device lease itself now, before every adb call. Run on its own without the lease file and token, or with someone else's or an expired one, it refuses and sends nothing to the phone. strip-hunt and record-markers hand it theirs.
* The injected-register check compares against the 47.4.3 APK. It still expected 47.1.4 and refused every current build.

## 0.75.0 (2026-10-16)

### Features and fixes

* With `Hide the comment bar on opened videos` on and Like the lowest button left on the right, the like count no longer sits on the progress bar and the time beside it. The buttons already moved up to clear the bar, but they stopped at the heart and left its count under it (#145).
* `Show translation options in Language settings` is now `Bring back TikTok's translation`, and it brings back See translation under video descriptions and in captions as well. TikTok takes translation away from some accounts with one setting on its side, which hid the button on videos along with the Language page rows. Turning it on asks for a restart now, since TikTok checks that setting once when it starts (#143).
* With `Log diagnostics` on, an exported report now notes each LIVE room TikTok enters and whether a LIVE comment went to that same room. It's for comments that show for you but never reach the room (#110). Room ids and what you typed stay out of it.
* A long video on a slow connection saves now instead of stopping with "The video couldn't be saved". Every save had two minutes, and a big file was cut off while it was still coming in. A download that keeps moving gets up to 20 minutes, and one that goes 30 seconds without any data still stops (#179).
* Hide the rewards shortcut shows a restart button now when you flip it. Hushfeed hides the gift box as TikTok draws the profile, so a profile that was already open kept it until TikTok restarted.
* Copy bio and IDs puts Copy username and Copy user ID on the Share profile sheet in Settings and privacy too. That sheet only has Send to and the apps row, so the buttons never showed up there. They now sit under the apps.
* Turn off screen transitions works again. TikTok asks for its own slide after the screen has opened, later than Hushfeed used to ask for none, so pages kept sliding in with the switch on. Hushfeed asks again after TikTok now, and pages like Hushfeed's settings open with a plain cut.
* Hide suggested accounts shows a restart button now when you flip it. The Friends tab and profiles keep the suggestion cards they've already drawn until TikTok restarts, so turning it on while TikTok was open seemed to do nothing there. The Inbox still changes right away.
* Copy the full link for short links now works with Clean up shared links off. TikTok shortens a link that still has its tracking on its own servers, after Hushfeed has already seen it, so the short link reached the clipboard untouched. It also takes the tiktok.com/t/ short form now, not only vt.tiktok.com and vm.tiktok.com.
* Turning Default speed off now counts from the very next video. Before, the video after it still played at the old default, since TikTok hands each video the last one's speed when you swipe and Hushfeed took that for a speed you'd picked. Speeds you pick yourself work as before.
* Remove content credential and card scanner assets and Remove creation tools no longer leave parts of TikTok in English on a phone set to another language. Both emptied small code packages that TikTok loads every time it starts, and when one was empty, buttons and other text of TikTok's own came up in English. Those packages now stay. Remove content credential and card scanner assets no longer takes out TikTok's on-device AI files either (Stop on-device AI profiling still keeps that AI from starting), so it now saves about 11 MB, and Remove creation tools about 38 MB. Patch again to get your language back (#125).
* The Video quality list in a LIVE room's Share menu no longer shows its qualities white on white in dark mode. Text in that list that can't be read against what's behind it now turns white on a dark row and dark on a light one. Light mode doesn't change (#57).
* With Automatic Clear Display on and no delay, a video opened from search starts cleared. Before, it showed its buttons, its caption, the comment box and the "find related content" bar along the top for about a second before they went, every time a result was opened. TikTok now opens those videos inside its main screen rather than a page of their own, so the hold that keeps the controls away until the clear lands never started there (#84).
* With Hide the Tako bubble on, a caption that already fits no longer shows a "more" on videos with Tako content. That "more" led into the search sheet, so with the sheet skipped it looked like a button that did nothing. These captions now behave like the ones on any other video: "more" only when the text is cut off, and a tap expands the caption in place. Turn the switch off, or pause Hushfeed, and TikTok's own captions come back (#162).
* Accent color has a new patch option, Follow the wallpaper. On Android 12 and up, TikTok's buttons and red text take the color of your wallpaper theme and change on their own when you change the wallpaper, with no new patch needed. Android 11 and older keep TikTok's red, and the color you pick above isn't used while the option is on (#163).
* A new Full-width progress bar switch sits under Show the time beside the progress bar in Playback. It takes away the gap TikTok leaves at each end, so the bar runs from one screen edge to the other and dragging still seeks. Turning it off or pausing Hushfeed puts the bar back as TikTok built it (#173).
* With Hide the Tako bubble on, tapping a caption (or its "more") no longer opens a sheet with "Discover more with Tako" and an "Ask Tako" box on some videos. The caption expands in place instead, the way it already did on videos without Tako content. Turn the switch off, or pause Hushfeed, and TikTok's sheet comes back (#162).
* A new switch, Only on the sides of the video, sits right under Long press in the Gestures section of Feed screen. Pick any Long press choice other than TikTok default, turn it on, and the choice runs only on the left and right thirds of the video. A press in the middle opens TikTok's own menu again, with Download, Not interested, Speed and the rest. It's off by default (#136).
* With Hide the comment bar on opened videos on, Share and its label no longer sit over the end of the progress bar and the time beside it. On a video with no music disc, Share is the lowest button on the right, and only the disc used to move up out of the bar's way. Now the whole row of buttons goes up when it needs to (#153).
* The LIVE chat auto-translate preset in Feature Gate Lab now says what else it needs. Its Translate comments button only shows up with a Japanese SIM too, so the preview asks you to turn on Override SIM details and pick Japan, NTT DOCOMO before you restart TikTok (#98).
* A recorded screen layout now lists a popup's own views even when the screen behind it is very busy, and it no longer spends its space on the next video waiting under the For You feed. Before, the export could run out of room before it reached a card on screen (#162).
* Hushfeed settings can now follow TikTok in Simplified Chinese. The complete first translation covers the settings pages, dialogs and runtime messages. Traditional Chinese stays in English until it has its own translation, and corrections to this first pass are welcome.
* Allow screenshots and Circle to Search now covers popups that TikTok builds outside an Activity window. A controlled Android 15 check of TikTok's own Compose popup showed black with the switch off, visible content with it on, and black again while Hushfeed was paused. Naturally served popups still depend on what TikTok enables for an account.
* Starting with the next release, Morphe Manager shows that release's whole change list even while it is the newest one. Before, Manager showed only the short bundle summary for the release on a phone, then showed its full list after another release came out. The published 0.74.0 index stays unchanged.
* The current TikTok 47.1.4 build passed strict Android 17 16 KB-page runtime checks. It cold-started twice and played more than one feed video with compatibility mode disabled on the 16 KB emulator. The target-37 audit also covers the reflection used by Block this commenter. Static alignment results remain separate and don't claim that every bundled 32-bit file is compatible.
* The Profile tab opens again on phones where it crashed or came up blank since 0.72.0. Two of Show follow status's hooks left a value typed two ways where their paths met, and some phones' Android refused the whole profile name class for it (#165, #140).
* A Dark or Black caption background keeps the rounded corners TikTok gives the caption. Hushfeed used to put a plain color in place of TikTok's rounded shape, so the corners came out square. The color now fills TikTok's own shape (#158).
* Save a profile picture on a long press works again. On TikTok 47.1.4 every hold on a profile picture said "Open the profile again and try once more", because Hushfeed looked for the profile under a name an older TikTok gave it. It now finds the profile the picture belongs to however TikTok names it, and still checks it against the @name on screen before saving (#160).
* With Hide search suggestions above comments on, comments no longer open with an empty white band above the comment count on some videos. On some accounts TikTok saves the banner's spot before it builds the banner, so hiding only the banner left its spot behind. The switch now answers TikTok's own "any suggestion here?" check, so no spot is saved, and the newer style of that banner goes too (#161).
* A comment's menu can now block the person who wrote it. Press and hold a comment and pick Block this commenter, and their comments leave the list right away, the way they do after a block from their profile. A banner names who you blocked and offers Undo. Turn on Block from a comment's menu in Hushfeed settings > Comments, under Blocking (#169).
* With See-through status bar on, every feed video now reaches up under the clock, not only the first one after TikTok starts. TikTok plays that first video in a surface it makes at launch, and later videos can play in another kind of player with no surface inside it, so they kept a black band above and below. That player grows now too. With Fit the video to the screen also on, Fit wins and the whole picture stays in view instead of being grown back over its sides. Fill the screen with the video already covers the screen, so it and See-through status bar don't undo each other (#164).
* Hide the unread badges on the bottom tabs also keeps down the bubble TikTok floats over Inbox when it opens, the one counting new likes, followers, comments and who's LIVE. It used to take only the red counts and dots off the tabs, so that bubble still came up every time (#170).
* Saving a big pick from a profile grid no longer gives up a few videos in with "the rest ran out of time". The whole save had two minutes for all its videos, so a pick of 50 always ran out. Each video now gets its own two minutes, and one that really stalls still stops the save (#27).
* Hide suggestions on the search page also hides the "You may like" list on accounts where TikTok 47.1.4 draws that list itself. On those accounts the list and its Refresh button stayed on the search page with the switch on, because none of the switch's hooks reached it. Your search history still shows, and turning the switch off brings the list back.

## 0.74.0 (2026-10-14)

* LIVE controls can keep the LIVE quality you picked after TikTok restarts. TikTok forgets the pick whenever it closes, so the first rooms after a restart went back to its own choice. Turn on Keep the LIVE quality after TikTok restarts, under Offer LIVE quality in more rooms in Hushfeed settings > Playback. A room whose stream doesn't have that quality still opens at TikTok's choice. A pick from the Video quality list in a room's Share menu now carries on to the next room too (#57).

* With Hide the comment bar on opened videos on, a video from someone you follow who follows you back no longer has TikTok's Message bar sitting over the bottom of the caption, the progress bar and the buttons on the right. TikTok shows that bar there instead of Add comment, and the patch gave the video the bar's room without taking the bar away. It goes with the comment bar now (#153).

* Accent color now reaches the plus under the creator's avatar on the feed rail too. That plus is a picture with TikTok's red drawn into it, so it stayed red while the buttons and text took your color. Its red and the soft edge around the white cross now follow your color, and the cross stays white (#84).

* With Hide the comment bar on opened videos on, the music disc at the bottom right no longer sits on the end of the progress bar or on the time beside it. A short caption used to leave it there. It now stays above the bar, the way it does with the comment bar showing (#153).

* AMOLED dark theme now reaches the cards on the Settings and privacy list itself. That list takes its colors from a palette in TikTok's code instead of its resources, so with TikTok's Display set to Dark its cards stayed gray after 0.73.0. They take the AMOLED color now. Light mode, TikTok's high contrast palette and the profile menu's cards keep their own colors (#152).

* A new Show translation options in Language settings switch, under Translate button in comments, brings back the translation rows (Always translate, Translate into, Don't translate) on TikTok's own Language page under Settings and privacy. TikTok hides that whole group for some accounts through two of its experiments, which is why it showed while logged out and went away after login. The switch answers those two on that page only, so the feed keeps TikTok's own translation behavior (#143).

* Hushfeed can patch PineDrama 47.1.4 now, TikTok's app for drama series (`com.ss.android.ttmd.video`). It's built from TikTok's own code, so 90 of the 134 patches work on it and Morphe Manager offers just those. The other 44 rely on parts PineDrama changed or doesn't have, like LIVE, the inbox rows and some of the feed buttons. On PineDrama, the Look like the store app patch answers with PineDrama's own signature rather than TikTok's (#156).

* The LIVE Record button no longer covers the avatars of the Discover panel when that opens over a room. It moves down below them and goes back once the panel closes (#37).

* A new Floating bottom bar switch, under See-through bottom bar, puts the tabs on a rounded, see-through dark pill that floats over the video, a little in from the sides and bottom. The tabs stay exactly where they were and work as before (#124).

* A new See-through status bar switch on the Feed screen page lets the main feed's video reach the top edge, with the clock and status icons over it instead of a black band. A tall video grows a little to fill the screen top to bottom, so a sliver comes off each side. Wide videos keep their bars. The tabs at the top stay where they are, and videos you open from a profile or search are left as they were (#145).

* With Show a LIVE under the status bar on, the black strip under the clock no longer flashes for a moment as a LIVE room opens or as you swipe to the next room. The same goes for Hide the status bar in LIVE (#137).

* Two new switches under Profile, Hide profile views and Hide Add friends, take those buttons off the top of your Profile tab. The menu button keeps its place, and another person's profile is left as it is (#158).

* A LIVE recording that TikTok closed on (swiped out of recents, or stopped by the phone) is saved at the next start, with the same "TikTok closed" message a recording cut short gets. It used to sit in the cache, unsaved, until the day-old cleanup threw it away (#37).

* A new Also on opened videos switch, under Hide the search button on the feed, hides the search bar at the top of videos you open from search, from a profile's posts, Favorites or Likes, or from your watch history. The Back button stays where it is (#158).

* A new Normal-weight captions switch, under Caption text size, draws TikTok's spoken captions at regular weight instead of bold. It keeps TikTok's own font and works with any caption size (#158).

* A new Full long-press menu in search results switch, under Full long-press menu on a creator's videos, does the same for search. A long press on a video you opened from search opens the full For You menu instead of the small share sheet. Like the creator one, it needs Long press on TikTok default (#120).

* A new Show the country as a flag switch, under Show where a video was posted, shows the country's flag in place of its two letters. It changes both places Hushfeed shows a country: by the creator's name, and after a commenter's time (#157).

* Don't start the first video stops that video at its first frame and keeps it stopped until you tap. It used to play for a second or two before the pause caught up with it, since TikTok's first report that it's playing comes that late, and on a cold start TikTok started it once more a moment after the pause (#83).

* A new Accent color patch swaps the red of TikTok's main buttons and red text for blue, green, purple, orange or teal, or for a color code you type. You pick it in the patch's options when you patch. TikTok's lighter and darker reds follow your color, so text stays readable in dark and light mode, and warnings stay red. Like AMOLED dark theme it's built into the app, so only patching again without it takes it back (#84).

## 0.73.0 (2026-10-14)

* A profile background saved with the Profile background switch on no longer disappears after TikTok restarts. TikTok asks its servers for profiles with a value that left the background out, and the switch now sends the one that brings it back, the same one Feature Gate Lab's Profile banner preset sets. Flipping the switch now offers a restart (#80).

* Feed filter has a Minimum video length beside the maximum, under Limits. Videos shorter than it are hidden, while photo posts and videos TikTok sent no length for stay. Like the maximum, when a whole batch would go, the video closest to your limit is kept (#154).

* Saving a story on Automatic quality now gets its tallest version that other players can open, not the smaller one TikTok's player happened to be streaming. A story whose own clean file is already that tall keeps it, and one with nothing better saves the way it did before (#155).

* Turning a commenter switch on or off under Hushfeed settings > Comments now changes the comments of a video you'd already opened. Before, reopening those comments showed the names and countries they were first drawn with until you moved to another video or restarted TikTok. A verified badge after a name stays where it is.

* A new Color commenter names switch under Hushfeed settings > Comments gives each commenter's name a color of its own. An account gets the same one every time it shows up, a darker shade on TikTok's light comment panel and a lighter one on its dark panel, so a long thread is easier to follow. It starts off.

* Hide videos you have already seen works on the Following tab too. On TikTok 47.1.4 that tab only meets the feed rules where TikTok reads its list, and the switch was left off there. A video you watch on the tab stays put while more load under it, and one you saw earlier is taken out when it turns up.

* A video you're watching on For You or Following stays put when TikTok reads the list again. It used to vanish from under you once it got older than your Maximum post age, once Hide videos you have already seen counted it as watched, or when its counts moved past a range or views per like limit you set. Videos that come in after it still go through every rule. Turning a rule on or changing one checks them all again, though Hide videos you have already seen still leaves alone the ones you watched in that list.

* Show the time to the second has two options under it. Show the time zone (on, so the row reads as before) can drop the zone, and Short date writes the date the short way your language does, like 10/7/25. Each works without the other, the seconds always stay, and both use your language's own formats and your phone's 12 or 24 hour clock (#147).

* Pick videos to save from profile grids works inside a Favorites collection folder too. Its videos get the same circle, in the top left corner there since TikTok's own Select posts box takes the top right. Pick all reads the folder's list, so a whole collection saves in runs of 50 like a Liked or Favorites list (#27).

* When some of the original photos you save don't come through, the result now has Retry beside Open. It tries again only the photos that failed, in the post's order and under the same file names, so the ones that landed aren't saved a second time. Photos you cancelled or didn't pick are left out, and Retry keeps showing up as long as some still fail. A Retry made under another account than the one you're on now says so instead of saving. Tap Retry while that post is still saving and it says so, and it stays there to tap again once the save is done.

* Quick setups can be hidden from the settings home with a long press on its card, and its help line now says so. The **Quick setups on the home page** row on Backup and restore brings it back. Settings backups and the Quick setups choices leave it alone.

* LIVE rooms can show a Record button, off by default and found in Playback settings. It saves what you watch from the moment you tap it until you tap Stop or leave the room. Nothing from before the tap is saved. If the LIVE ends, the connection drops or the phone runs low on room, you get what was recorded so far and a message that says so (#37).

* With Hide the comment bar on opened videos on, the progress bar no longer runs across the last line of the caption on a video you open from a profile, your likes or search. The caption and the music disc beside it move up just enough for the bar, which runs along the caption's bottom edge the way it does with the comment bar showing (#153).

* The diagnostic report no longer says the overlay is missing something just because Hide the comment bar on opened videos is on while you're on the main feed, which never has that bar (#153).

* The diagnostic report's storage section no longer shows part of your account ID as a folder name. TikTok names its offline videos folder after the account (#70).

* With Hide the comment bar on opened videos on, photo posts in an opened grid no longer end above a black band at the bottom. A grid that starts on photos, or runs through several, has no comment bar until a video comes along, and the room kept for it came back as that band. Swiping to the next post in the grid no longer brings the band back either, and a video you open from search results now reaches the bottom too (#153).

* With Show a LIVE under the status bar on, the panels above the first room of the LIVE feed (the one the LIVE button at the top left opens, scrolled up past the first room) now start below the clock. Their top row sat under the status bar, where it was hard to tap. The rooms themselves still reach up under the clock (#137).

* A LIVE in the For You feed no longer carries over the Service+ row (the "Service+ | Ask me anything!" line under the name) from a LIVE you scrolled past. When the next LIVE has no Service+ row of its own, the leftover one is hidden. It's part of the LIVE controls patch and needs no switch (#94).

* LIVE controls can add clear screen to every LIVE room's menu. Clear screen hides a room's chat, gifts and buttons so only the stream shows, and TikTok offered it in only some rooms. Turn on Offer clear screen in every LIVE room in Hushfeed settings > Playback (#57).

* With Show where a video was posted or Show the handle instead of the name on, a creator's display name that comes back on screen is no longer left cut short beside an empty row. Putting the name back now lets the row measure it again (#127).

* AMOLED dark theme now turns the cards on TikTok's own settings pages black as well, on the pages under Settings and privacy, like Display. TikTok's dark mode already paints those pages and search black, so the cards were the gray left over. The search field, the filter chips and the profile menu's cards keep their dark gray, so you can still see where to tap (#152).

* Feature Gate Lab has two presets from TikTok's regional builds. Scrolling comments on videos turns on Korea's one-line comments that run across a video, landscape videos included. Several photos in one comment turns on Japan's photo picker that adds more than one photo to a comment. Both need the Lab's overrides switch and a TikTok restart, and Undo puts back the values you had. TikTok's servers still decide which videos carry scrolling comments and whether a comment with several photos posts (#98).

* A new switch on the Feed screen page, See-through bottom bar, lets the video reach the bottom of the screen and takes the background off the tab bar so the tabs sit over the picture. It starts off (#145).

* Feature Gate Lab has a new preset from Japan's builds, LIVE chat auto-translate. It turns on the Translate comments option under Share in a LIVE room. It needs the Lab's overrides switch and a TikTok restart, and Undo puts back the value you had (#98).

* Advanced downloads can save several posts from a profile grid in one run. Turn on Pick videos to save from profile grids in Hushfeed settings > Downloads and every video in a profile, Liked or Favorites grid gets a circle. Tap the circles of up to 50 posts, then tap Save on the bar at the bottom. They're saved one after another with a running count and Cancel. A post that fails is skipped and the next one still saves, a photo post saves its photos at full size, and with Check for already-saved videos on a video saved before is counted and left alone. Stories and ads get no circle, and TikTok's own tap and long press on a cell work as before until something is picked (#27).

* Pick videos to save from profile grids has a Pick all button on its bar. It picks every post the list has loaded, in the list's order and up to 50 at a time, leaving out stories, ads and, with Check for already-saved videos on, videos saved before. With that check on, a whole profile, Liked or Favorites list saves in runs: save these, tap Pick all again, and the next run starts where the last one stopped, even when TikTok closed partway through one. Only posts TikTok has already loaded are picked, so scroll to the end of a long list first (#27).

* With Hide videos you have already seen on and a full record of 10,000 videos, each video you watch no longer goes through the whole record to find the oldest one to drop. One pass now lines up the 256 oldest, so it happens once every 256 videos, and a record loading at start trims once at the end instead of after every row. Which videos are kept doesn't change (#84).

## 0.72.0 (2026-10-13)

* The diagnostic report has a new Changed settings section. It names every Hushfeed setting you've moved off its default, so a report shows which switches are on without anyone having to ask. Switches say on or off and numbers show their value. A setting you typed text into, like blocked words or a proxy address, is only named, never quoted (#149).

* Added an Android 17 emulator setup note for SDK tools that misread minor API versions.

* Every Hushfeed settings page now sits right on the main settings page, under short headings: Your feed, Conversations, Saving and sharing, Privacy and app, and Hushfeed. Nothing is tucked inside another menu any more, so any page is one tap away. The "changed" counts the group pages showed went with them. Pause Hushfeed, the full status card and Diagnostics are near the end under the Hushfeed heading, and tapping the status next to the title scrolls you there.

* Skip content warnings has a new switch under Feed screen > Popups, Hide Check your sources warnings, off until you turn it on. It takes away the "Check your sources before sharing" banner TikTok lays across the top of some videos, and the prompt TikTok shows when you go to share one, so the share just goes through. It's its own switch because TikTok drives this banner from different data than the Check sources banner that Hide unverified content notices covers.

* Settings search now lets you flip a switch right in the results, so you don't have to open its page first. Switches that do more than turn on or off, like Ghost mode or the screen time ones, still take you to their page.

* Quick setups sits right under the search field on the main settings page. Quiet turns on the Calm feed switches (ads, Shop, LIVE and the rest), Privacy turns on Ghost mode and the tracking blocks that cost you nothing, and Back to defaults puts every switch back the way Hushfeed ships. Each one tells you how many settings it changed and offers Undo, and the Restart row shows up when a change needs it. Your screen time rules still apply: on a locked day Back to defaults leaves the budget switches alone, and with Wait a day to loosen on, turning them off waits until the day starts over. Undo takes that back too.

* The main Hushfeed settings page ends with two new rows. Report a problem opens a GitHub bug report with your Hushfeed and TikTok versions, your phone and the switches you have on already filled in, so you only add what happened. With a long list of switches on, the report lists as many as GitHub takes in one link and says how many more there are. Support Hushfeed opens the Ko-fi page if you'd like to buy me a coffee.

* Restarting TikTok from the Restart row or the banner now brings you back to the Hushfeed settings page you were on, scrolled to where you were, so you can keep going where you left off. Back still takes you to the main settings page.

* Hushfeed settings has a new look throughout. The home page has pink icons and a clearer search field. Pages share rounded panels, quieter section headings and pill switches. Feature Gate Lab and the creator editor follow the same style, with large text and light mode kept readable.

* Restored the profile-menu coverage check, the high-register hook fixture and the signing test project. The signing fixture also accepts D8 options in any order.

* Press and hold For You at the top of the feed to open Hushfeed settings. TikTok's feed has no logo to hold, so For You is the shortcut. A quick tap on For You still does what it always did, and the long press works while Hushfeed is paused.

* Downloads has a new switch under Video download quality, Ask for the quality on each save. With it on, Download lists the qualities the video comes in, with the size TikTok gives for each, and saves the one you pick. Automatic, TikTok's own file, is always first. The quality you set stays as it is for the next save.

* A new switch next to Long press, Full long-press menu on a creator's videos, makes a long press on a video you opened from someone's profile open the same full menu as on For You instead of the small share sheet (#120).

* A new switch on the Share sheet page, Copy the link with one press on Share, makes a press on Share under a video copy that video's link, cleaned the way a shared link is. A second press right after opens the share sheet as usual.

* Silence the feed while comments are open is now called Pause the video while comments are open, which says what it does.

* With Automatic Clear display set to no delay, a video you open from search, a profile, a hashtag or a sound now starts with its controls already hidden, also after you brought them back on the feed to get to search. Before, its buttons and the search bar at the top showed for about half a second (#84).

* Block this creator and Save cover now sit in the same gray circle as TikTok's own buttons in the share sheet, with an icon the size and color of theirs in light and dark mode. They also get their icon in the panel that opens when you press and hold a feed video, where it was missing.

* Double tap has a new choice, Speed up this video, double tap again to undo. The video on screen plays at your Speed while you hold the video (2x unless you picked another), a second double tap puts back the speed it had, and the next video plays at its usual speed (#136).

* Downloads has a new switch, Save cover button in the share sheet. With it on, a video's share sheet shows Save cover right after Download, so you save the cover only when you want it, and Download saves just the video. While it's off, Save the cover as well works as before (#146).

* Search loaded activity also steps aside when it runs into a problem while TikTok loads more of the list: the search closes and TikTok's request goes ahead instead of the app closing.

* AMOLED dark theme now also turns black the panel that opens when you press and hold a feed video, and Inbox's Activity and New followers pages. They had kept TikTok's dark gray. The cards inside the panel stay gray so they still stand out.

* Network proxy now says which connections skip it. Hushfeed's saves and the short-link lookup behind Copy link connect directly, after their own address checks, and the exported diagnostic report lists every route under Network routes.

* On Android 6 through 8.1, screen readers now announce the page titles, section titles and recovery screen titles in Hushfeed settings as headings, the same as on newer Android.

* Release publishing works under Windows PowerShell 5.1 as well as PowerShell 7. The duplicate-tag check now reads each release on a page under 5.1, where it used to take the whole page for one release, and the publication and script checks pass in both shells.

* Pause the video while comments are open now pauses the video as the comments open, also the first time after TikTok starts and on a video with no comments. Before, that first sheet kept playing until its comments had loaded. It also works now with Block author button left out of the patch selection.

* Swipe for brightness and volume leaves the comment sheet alone: a drag near the edge while the comments are open scrolls them and doesn't change the brightness or volume.

* Show commenter handle and region falls back to the country the feed showed for a commenter's account when the comment itself doesn't carry one, which TikTok often leaves out. It needs one of their videos to have passed through your feed.

* If Search loaded activity runs into a problem inside one of TikTok's list updates, the search closes and TikTok's own list stays on screen instead of the app closing.

* Release publishing now uploads and downloads assets through the exact release it checked instead of looking the release up by tag again, and stops when two releases share a tag. Rebuilding a tag that's already published is refused, and the index step compares the receipt with the hosted copy's checksum before copying it in.

* New Show commenter handle and region patch: comments can show each commenter's @username instead of their display name, and the country their account is set to after the comment's time. Each has its own switch in Hushfeed settings > Comments, and both start off. Ported from na-x-ril's onlynazril patches.

* Use system font can also show TikTok's text in a .ttf or .otf file you import. Turn on Use an imported font in App, pick the file and restart TikTok. If the file is removed or can't be read, the text goes back to what Use system font shows. Ported from na-x-ril's onlynazril patches.

* New Profile background patch: a switch under Profile in App opens TikTok's own profile background editor in Edit profile and shows the backgrounds other profiles have set. TikTok's servers may still refuse to save one for an account TikTok hasn't offered it to. It starts off. Ported from na-x-ril's onlynazril patches.

* Hide CAPTCHA popups is a switch again, in Hushfeed settings > Feed screen, and starts off. It skips the puzzle TikTok raises while you're just browsing. A puzzle right after you like, follow, comment or repost still shows, and so do sign-in, SMS and two-step checks. With Hide the risk control CAPTCHA patched in, that check's browsing puzzles are skipped too. The rule comes from na-x-ril's onlynazril patches.

* With Block contact list access on, a contacts read that asks for every column now gets back an empty list that still has the contacts columns, so a TikTok screen that looks up a contact card's name doesn't trip over a missing column.

* Prefer H.264 video and Play SDR instead of HDR now keep a video's other versions when none of the preferred ones has an address to play from, so Playback quality still picks among versions that play.

* In Clear display, the bottom tabs stay hidden after you swipe over to a creator's profile and back (#84).

* Numbers typed into Own profile counts stay in their fields when the screen rotates or the theme changes while the editor is open.

* If the loaded Activity search fails on a TikTok build, its bar goes away and TikTok's own list stays on screen instead of the app closing. The search stays off until TikTok restarts.

* A new switch under Fade the video controls, Keep faded controls in Clear display, is on by default. Turn it off and Clear display hides the buttons and caption again while the fade still works everywhere else (#84).

* With Seek bar on video stories on, a story viewer you've closed doesn't stay in memory anymore while you keep using TikTok.

* A creator's name on the author line no longer stays cut short after a quick scroll, or after a photo post's badge shrinks to an icon (#127).

* Your profile can show a verified badge or hide its account warning on this phone. Other people see your real status.

* Media checks now exercise the installed muxer with generated clips and verify playable output. Test files are removed after verification.

* Switching Activity categories after a search no longer crashes the app. Search can start from the list already on screen.

* Device checks now recognize popup menus through their app ownership. Other apps and unmatched windows still refuse input.

* Your own profile can show counts you choose on this phone. Blank fields keep TikTok's counts. Other people see the real values.

* Added optional search for loaded Activity notifications. Search pauses loading more, and clearing the query restores the current list and position.

* Photo posts keep their X usable when the controls are faded in Clear display. Other faded controls still pass taps through to the video (#84).

* Verified caption styling and empty feed handling on Android 6 in the small ART helper.

* Verified brightness and volume drags over the faded comment rail. Device checks restore brightness, audio and temporary settings after each drag.

* Gesture checks now refuse input when a muted stream hides its volume and reject gestures that finish after the deadline.

* Device checks now support real two-finger gestures. Both finger positions on the rail were verified to exit Clear display (#84).

* A hidden Clear display seekbar stays transparent after TikTok changes its opacity or replaces the row. Turning the hide setting off restores TikTok's latest opacity (#84).

* Automatic Clear display tries again when you reopen the same video in a new viewer. A manual exit still lasts while you return from comments or another brief focus loss (#84).

* Verified that releasing or expiring a session hold keeps video paused until another app returns audio focus.

* Local development index previews check the bundle's actual version and Manager's main/dev ordering. They leave the stable index untouched and don't publish anything.

* Hide root keeps root status and root-tool details out of TikTok's device checks. It starts off. Restart TikTok after changing it.

* Block this creator under Share sheet adds a Block action beside Report. It starts off and offers Undo after TikTok confirms. An older Undo waits for a pending block of the same creator.

* Received DM stickers open a preview with Save media. Saving uses the chosen sticker format and checks encrypted files before writing them. Opening the preview sends no message.

* Release uploads now stay in a draft until the bundle, receipt and checksums have been downloaded and verified. Interrupted uploads resume only after existing assets match. An optional immutable check requires GitHub's repository setting and verifies the published attestation.

* Verified that TalkBack announces a settings notice's action as Double tap to close.

* Clear all is visible beside Suggested accounts in the Inbox again. TikTok's full-width title wrapper now leaves room for a button with a full-size touch target.

* What's new now shows a concise summary of each change in the settings language. Full changelog opens the complete release history. Later and Got it keep their existing behavior, and the actions wrap on narrow screens or with larger text.

* Feature Gate Lab has a New comment emoji preset. It enables the native comment emoji experiment while keeping TikTok's catalog availability and fallback checks. Restart TikTok after applying it. Assets and server eligibility still determine what appears.

* Feature Gate Lab has a More hashtags per post preset. It turns off the client hashtag cap without changing the maximum or unrelated caption checks. Restart TikTok after applying it. TikTok may still enforce a server limit.

* A new APK inspector checks native library load alignment and stored ZIP offsets for 16 KB pages. It reports failures per library without extracting files. Android runtime compatibility still needs a separate device check.

* Settings tables can be exported as XML, translated and imported before regeneration. The exchange preserves plural forms and format placeholders, and rejects changed keys or incomplete translations before replacing a table.

* Fixture checks no longer print duplicate job-removal errors when patching finishes during output collection. Failed applications still reject the push.

* A sticker preview gets its Save action when TikTok adds the native actions late, replaces their row or removes the Save button. Reusing the preview still saves the sticker currently shown.

* Turning off Hide suggested accounts restores a suggestion cell's original spacing, including negative margins.

* The original reporter confirmed that the post date follows Author text size (#66).

* A restored backup with a filename pattern full of dots, or a download folder full of slashes, no longer stalls the settings page. Trimming them took longer the longer the text got, and at a million characters that meant over a minute of a frozen screen.

* The Back arrow on a settings page opened from a feed filter notice's Show the switch now leaves settings. It used to do nothing there, so only the phone's own Back got you out.

* Hide a VPN connection now says what it really does. Android stops reporting the VPN to TikTok and its tunnel is left off the network list, but TikTok can still see the VPN's IP address, so the old "TikTok can't tell" promised too much. Block the advertising ID now compares the blank ID to deleting yours, which is what Android does, not resetting it.

* Forget saved videos, its Undo and Add apps to Share via no longer get stuck when TikTok's background queue is full. The row stayed greyed out, or the app list kept saying Looking for apps, until TikTok restarted. Now they tell you and you can try again. The app list also says when it couldn't look, instead of saying no app takes shared text.

* verify-all-patches.ps1 checks the -KeepIn folder before it empties it. A mistyped path used to be deleted whole, whatever it named. Now it refuses a drive root, your profile, the repository, any folder that holds an input, a path through a junction, and a folder with files an earlier run didn't leave there.

* TalkBack can reach Hushfeed settings from For You now. TalkBack turns a press into a tap the shortcut never sees, so For You lists an Open Hushfeed settings action in TalkBack's actions instead. TikTok's own tap and what TalkBack reads for the tab are unchanged.

* Importing a new font no longer loses the one you had when the save fails or TikTok closes halfway through. The earlier font waits under another name until the new one is in place, and comes back if it never gets there.

* With Hide seen videos on, switching accounts while a video plays can no longer hide that video for the account you switched to. The watch stays with the account that watched it, and the next account still marks the same video when it plays it.

* Rotating the phone, resizing the window or switching dark mode while an editor is open no longer throws away what you picked or typed in it. The share action lists, Add apps to Share via, Hide profile shortcuts, the popup list, Locally hidden creators and the count ranges keep your unsaved choices, and Cancel still changes nothing.

* Icon picture now checks the picture's pixel data too, not just its header and checksums. A PNG whose image data is cut short or damaged, or whose palette breaks the PNG rules, stops patching with the reason before anything in TikTok changes, instead of being copied into the app as it is.

* With Show a LIVE under the status bar on, every room you scroll to reaches up under the clock with the shade behind it. Some rooms kept a black band there, and after the first few LIVEs the strip could go light again (#137).

* With Show a LIVE under the status bar on, Clear display in a LIVE no longer leaves a dark strip under the clock, and the top row of the side panel you open by swiping left stays below the clock (#137).

* Hide the Tako bubble now also hides the Tako bubble in the bottom right corner of feed videos, which some accounts get instead of the one above the profile button (#115).

* The Feature Gate Lab has a new Profile banner preset. It turns on Add background in TikTok's Edit profile without switching the rest of the profile to the new layout (#80).

* The collections popup you get by holding the Favorites button is dark now when TikTok is in dark mode, instead of white. Dark Favorites popup in Hushfeed settings > App turns it off (#142).

## 0.71.2 (2026-10-11)

* Hide the status bar in LIVE rooms and Show a LIVE under the status bar now work on a LIVE opened from the preview under a creator's card in search too. TikTok opens that LIVE inside the page it uses for opened videos, which the switches didn't reach (#137).

## 0.71.1 (2026-10-11)

* With Keep captions in Clear display on, the caption in Clear display now sits where TikTok showed it before the controls went away, instead of dropping to the bottom edge (#141). Before any caption has shown, it keeps the old spot.

* With Show a LIVE under the status bar on, the strip under the clock is shaded like the rest of the room's top again. On phones where TikTok keeps a black strip for the bar, it showed lighter than the stream below it (#137).

## 0.71.0 (2026-10-11)

* With Double tap set to one of Hushfeed's actions and Long-press controls patched in, a second tap your finger stays on a moment too long no longer brings up TikTok's long press menu as well, so the share panel stops opening on top of the comments. (#63)

* LIVE controls has a third switch, Offer LIVE quality in more rooms, under Hushfeed settings > Playback. TikTok offers Video quality in a LIVE's menu only when the stream asks for it or TikTok turns its newer quality picker on for your account, so in some rooms there was no way to pick one. With the switch on, most rooms without it get the newer picker (audio-only rooms still don't), and the next room opens at the quality you picked last until TikTok closes. It's off by default. (#57)

* Show dates on profile grids and Show engagement rate work on TikTok 47.1.4's grids now, on a profile's videos and on Favorites and liked videos too. That version sets each cell's view count in a place the patch didn't reach, so neither the date nor the rate showed up there.

* Blocked creators, blocked words, the view and like ranges and switches like Hide LIVE videos and Hide stories now work on the Following tab too. On TikTok 47.1.4 that tab only lost its ads and place-tagged videos, so a creator you'd blocked could still turn up there.

* A word that isn't a language code in Don't auto translate these languages now gets a plain "isn't a language code" message. It used to warn that no video would ever match, which is the caption language filter's warning and doesn't fit a list that only keeps text untranslated (#121).

* Build details now also names the patches that only change TikTok's resources, like Change app name, Custom launcher icon and Trust user certificates. It lists the patch, never the name or picture you picked in its options.

* With Log diagnostics on, the log now says once per video how many progress bar preview pictures TikTok sent with it. If the preview doesn't show while you drag the bar, a diagnostics export tells whether the video came with any (#140).

* Build details and the full log export now list every patch that changed TikTok's code in your build, by a short name, including the ones with no switch like Comment send fix and Network request report.

* Clear display, remembered or automatic, now also clears a video you open from search. TikTok hands that video to the opened page already playing, and Clear display waited for a start that never came there, so the buttons and TikTok's search bar stayed up (#84).

* Hide video overlays and Feed text sizes now also work when a link starts TikTok straight into search or a video, with no For You feed behind it. Before, the videos opened that way kept every overlay and TikTok's own text size (#84).

* Protect external pages in TikTok's browser now counts the puzzle CAPTCHA that LIVEs and the Shop open as one of TikTok's own pages, so the puzzle keeps its link back to TikTok (#87). It loads from TikTok's own servers, just not from an address the switch knew.

* A quick second tap on Build details, Hook status, Licenses or What's new no longer opens the same window twice, one on top of the other.

* Like the video, as a Double tap or Long press action, now stays with the video you're on in every kind of feed. Where that video has no heart to press, it tells you instead of liking the one next to it.

* A Double tap set to one of Hushfeed's actions now runs it once per tap, even if TikTok passes the same tap to two of its handlers.

* Patching a TikTok version Hushfeed doesn't list is safer. The extras of Show the progress bar and the comment translate button are now left out on their own when they don't fit that version, so they can't stop the patch or go in halfway.

* The Keep captions in Clear display and Automatic Clear display rows now spell Clear display the way TikTok does.

* With Hide the comment bar on opened videos on, the progress bar on a long video you open from search or a profile now sits under the caption again. Before, it drew across the creator's name (#50).

* Fade the video controls now also fades the progress bar on a paused video, the Following tab's stories pill, and on a video opened from search its top search bar, Full screen button and Add comment bar. Before, those stayed at full strength (#84).

* A story can now be saved from its share sheet. Turn on Save a story from its share sheet under Downloads and a save button shows up there. It saves the copy without the watermark when TikTok has one, and tells you when only the watermarked copy is there (#93).

* Show the progress bar has a new switch under Playback, Seek bar on video stories, which starts off. It puts a thin line along the bottom of a video story that you can drag to go back or skip ahead, with the time shown while you drag. Tapping still moves between stories (#72).

* Keep playing in the background can now start a video over when it ends, so you don't have to press Play in the notification each time. Turn on Replay in the background under Playback. A call or another app's sound still pauses it (#99).

* The music disc can spin again. TikTok 47.1.4 keeps it still out of the box, so Feed screen now has Spin the music disc, and Keep the music disc still if you'd rather it never turns. Both need a restart (#68).

* Show the progress bar has two new switches under Playback, both off at first. Show the time beside the progress bar adds the time played and the video's length at the end of the bar, and Bigger progress bar handle draws a larger handle on a slightly thicker line (#90).

* With Hide the Clear display controls on, TikTok's loading line, the thin bar that grows from the middle along the bottom of a video while it buffers, now goes too while the screen is cleared (#84).

* A new Translate button in comments switch under Comments shows TikTok's own translate button next to the comment count. One tap translates every comment and reply, and another brings the originals back (#85). It starts off.

* Clear display no longer leaves a thin line across the bottom of each new video for a few seconds (#84). It was the hairline along the top of the tab bar, which stayed behind when the tabs went away.

* Hide the status bar in LIVE rooms keeps the black strip at the top away for the whole LIVE (#137). It used to give up after TikTok put the strip back a few times, like when panels open and close over the stream. A new Show a LIVE under the status bar switch lets a LIVE reach the top edge with the clock and icons over it, if you'd rather keep the bar. It starts off.

* Double tap can now do anything Long press does, like copying the link or saving the frame, and Long press has a new Like the video choice (#136). A like from a long press works like TikTok's own and never takes a like away.

* A collection or another grid you open a video from keeps every post in it, so Hide photo posts, blocked words and the other feed filters no longer make it play the wrong video (#135). Only ads are taken out of a list you opened.

* Hide the Send to row no longer takes Report, Download and the rest of the actions row with it on the small share sheet a long press opens (#120). On that sheet TikTok puts both rows in one frame, and the whole frame was being hidden.

* Show the progress bar shows the bar on the For You feed again, short videos included (#134). On 47.1.4 it was switching on the wrong TikTok check, one that decides whether a video is an ad, so the bar never came back while a video played.

* The diagnostic report has a new Storage section listing the biggest folders in TikTok's storage, so a report can show what's filling it up (#70). It names folders only, never files, and hides account numbers.

* Pressing back on a cleared video, or opening the share panel from it, no longer counts as turning Clear display off. Opening the same video again clears it like any other, and a remembered Clear display stays on (#84).

* Remove LIVE extras now says it takes out the files for joining someone's LIVE as a guest, so joining by voice or video may stop working with it in (#132). Leave it out if you join LIVEs.

* When Clear display is remembered, or Automatic Clear display has no delay, TikTok no longer shows the tabs under its loading spinner and the first video's buttons for about a second after a cold start. A video opened from Favorites or a profile starts cleared the same way (#84).

* With Show where a video was posted on, the creator's name no longer gets cut short to fit the country when the row has room for both, so "Rn D… · TR" reads in full again (#127). A name that's really too long is still shortened so the country stays whole.

* Hide already seen videos no longer takes videos out of a collection you open, so tapping a saved video plays that video again instead of the wrong one or nothing (#135). It still hides seen videos in For You, Following and Friends.

* A new patch, Keep the app language, adds a Keep the language picked in TikTok switch under System in App (#61). When TikTok starts and decides the phone's language changed, it drops the language you picked in its own settings and follows the phone. With the switch on, your pick stays. It starts off.

* A new Write the username and caption on the video switch in Downloads draws the @username and the first line of the caption in the bottom left corner of videos Hushfeed saves. The phone encodes the video again for it, so those saves take longer and show their progress with a Cancel button. It starts off.

* Remove creation tools now warns that opening a creation tool, like effect search on the camera, can close TikTok (#133). Leave it out if you make videos.

* Drop the animated image cache no longer swaps TikTok's frame cache for one that holds a single frame, which could leave animated stickers in comments stuck on their first frame (#130). Its switch is now called Don't decode animated frames ahead, and turning it on only stops TikTok from decoding frames before they're shown.

* The Following stories bubble at the top of the feed comes back when Clear display ends. TikTok hides it as Clear display starts and used to leave it gone until the feed reloaded. It only comes back if it was showing before and still has someone in it.

* A new Translate into row in Comments takes one language code, like en or es. Comments and captions TikTok translates come out in that language instead of the app's, so you can keep TikTok in one language and read translations in another. Leave it empty to keep TikTok's choice.

* A new Burn-in guard choice under Clear display dims the buttons, caption and tabs over the video to a quarter after 5 seconds without a touch, and your next touch brings them back. With Dim when idle and shift, everything on the feed also moves a few pixels every 2 minutes, so an OLED screen doesn't wear in under controls that never move.

* Hide the comment bar on opened videos now also takes the bar off a photo post you open from search. Before, the Add comment bar stayed on those.

* A new Sound format choice in Downloads lets Save the sound as well and the Save the original sound long press make Opus files (.ogg). They're smaller than TikTok's M4A, and your phone encodes the sound again to make them. It needs Android 10 or later. As TikTok sent it stays the default, so those saves come out the same as before.

* Fade the video controls now works with Clear display. Set between 1 and 99, Clear display keeps the buttons and caption on screen at the level you picked instead of taking them away, and a tap on them goes to the video, so nothing opens by accident. Press and hold or pinch still takes you out of Clear display, and outside it faded controls take taps as before (#84).

* Mute feed videos keeps the feed quiet after you switch TikTok between light and dark. Before, the next videos could play with sound until you left the feed and came back.

* Show how many were filtered and the switches that hide parts of the Inbox keep working after you switch TikTok between light and dark. Before, they could stop until TikTok was restarted.

* Long-press Home for Hushfeed settings keeps working after you switch TikTok between light and dark. Before, it stopped until TikTok was restarted.

* Restoring a backup no longer turns on the Network proxy or replaces the proxy address you already have, so a backup someone else made can't send your TikTok traffic through their server. On a phone with no proxy set up yet, the address comes along with the switch off, and a note after the restore says so.

* Don't auto translate these languages now keeps Traditional Chinese as it was written when you type zh-Hant, zh-TW, zh-HK or zh-MO, while zh-Hans-TW still means Simplified. Before, those entries protected Simplified Chinese instead (#121).

* Hide feed LIVE button still patches on a TikTok build where the side menu button can't be found. It skips that part, and the Hide the side menu button row only shows when the button was found (#128).

* Settings search now finds Build details and What's new. A few results, like Feature Gate Lab and Licenses, now name the group they're in, and a search made only of punctuation says No matching settings.

* The notice that shows at the bottom of Hushfeed settings now closes when you tap it, and the tap no longer lands on the setting under it. TalkBack reads its action as Close.

* Pause now says in plain words what stays while it's on. Your settings stay saved, and so do changes made when you patched, like the app's name or icon. TikTok's Auto scroll is also written the same way on every row now.

* The language lists in Feed filter and Comments now accept an extra comma, like en,,es. They used to refuse the list with a blank name in the message.

* If copying the build details fails, the message now tells you to use Save build details instead.

* What's new no longer shows stray backticks around setting names.

* The time picker for When to send in Keep a streak going now opens dark or light to match Hushfeed settings.

* Skip the splash ad, Skip update checks, Limit background traffic, Drop the animated image cache, Stop on-device AI profiling and Enable voice comments now each have a switch in Hushfeed settings, so Pause turns them off too and Morphe Manager's simple mode now picks them. Each of those switches starts off. If you patched with any of these before, turn its switch on after you update to keep it working. Skip the splash ad, Skip update checks, Limit background traffic and Don't decode animated frames ahead are under Performance in App. Stop on-device AI profiling is in Privacy and Allow voice comments is in Comments.

* New patch, Skip passkey sign-in, in Morphe Manager's simple mode with its switch off (#102). Password managers won't hand a passkey to a patched app, so an account with a passkey could get stuck at TikTok's passkey step. Turn on Sign in without a passkey in Hushfeed settings > App and TikTok treats your phone as one without passkeys, so it offers its other ways to sign in, like your password or a code by email or text. If you're signed out, long-press Home to open Hushfeed settings.

## 0.70.0 (2026-10-09)

* Author text size now sizes the post date next to the creator's name too, so the two stay the same size (#66).

* Comments settings has a new row, Don't auto translate these languages. It's empty until you fill it in (#121). Type language codes like `es, de`, and when TikTok translates for you, captions and comments in those languages stay as they were written. See translation still works when you tap it, and TikTok's own Don't translate list isn't changed.

* Keep offline videos until you delete them now covers two more ways TikTok cleared your list. With the switch on, TikTok's Auto adjust no longer lowers your offline videos limit or trims the list when TikTok starts, and the clean-up TikTok runs when its test of turning offline videos on by default ends is skipped (#123). Restart TikTok after you change the switch.

* Restoring a settings backup made on an older TikTok build now brings back the Feature Gate Lab overrides that still fit this build. The ones that don't are kept but turned off.

* Feed screen has a new switch, Hide the side menu button, off until you turn it on. It takes away the button at the top left of the feed, next to LIVE, that opens TikTok's side menu with Your orders, TikTok Minis and more. Restart TikTok after you change it (#128).

* Every patch description in Morphe Manager is rewritten in plain English. Each one now says what the patch changes, why you might want it, and whether its switch starts on or off and where to find it in Hushfeed settings. A few patch options read more clearly too, and Skip push setup is now called Skip notification setup.

* The rows in Hushfeed settings are reworded in plain English. Privacy, Comments, Downloads, Feed filter, Screen time, Region and other pages now say what each switch does and what you'll notice, without technical terms. A few titles changed too, like Stop TikTok's speed tests and Clean up shared links.

* A handful of messages and status lines are plainer too, like the Ghost mode status, the Hook status explanation, the proxy password notice and the file name preview.

* The Dark background color option in Morphe Manager now says "color code" instead of "hex code", and explains that black turns those pixels off completely on OLED screens.

* The Hushfeed settings home now shows a compact status and search above seven groups. Related pages sit together, with backups, diagnostics and the Feature Gate Lab under App & advanced. About Hushfeed keeps build details and licenses in one place. Search still takes you straight to a setting, and your saved choices carry over. Pause now explains that saved settings and changes built into the APK remain.

* Hushfeed now supports TikTok 47.1.4 only. If you're on 47.0.3 or 47.1.3, download the 47.1.4 APK from APKMirror and patch it in Morphe Manager with the same signing key, so your login and settings carry over. Feature Gate Lab keeps each override whose switch 47.1.4 still has and turns the rest off with its usual notice.

* Custom offline videos limit has a new switch in Hushfeed settings > Downloads, Keep offline videos until you delete them. It's off until you turn it on (#123). TikTok throws out the videos it saved for offline viewing after a set time, sometimes only two days, and a list saved in one go disappears in one go, watched or not. With the switch on they stay until you delete them in TikTok's Offline videos settings, which is also how you get a fresh set. TikTok can still clear ones you've already watched when your phone runs low on space, and picking a lower limit still trims the list. Keep an eye on the storage line under the offline videos limit. The switch takes effect the next time TikTok starts.

* Hide profile shortcuts has a new switch under App, Hide Thoughts on profiles, off until you turn it on (#122). It hides the Thoughts bubble TikTok puts above a profile picture, and on your own profile the prompt to share one. Restart TikTok after you change it.

* Allow screenshots and Circle to Search now also takes the secure flag off popups and floating windows that set it in their own window settings, such as TikTok's Compose popups. They reach the screen without the window calls the patch already changed, so they could still show up black in screenshots and screen recordings. The idea comes from icysymmetra's TikTok patches.

* Diagnostics has a new row, Capture the feed, for a feed problem that's easier to show than to describe. Tap it, scroll until the problem shows up, then come back and tap it again, and Hushfeed saves a text file to Download/Hushfeed. It has a line for every batch of videos the feed filters handled while it ran, with each video's verdict and the rule that hid it. Videos and creators appear only as short codes made fresh for each capture, and the file has no captions, names, handles or web addresses. Read it before you share it anyway. Nothing is recorded until you start a capture. The idea comes from icysymmetra's TikTok patches.

* The Hide the Clear display controls description now mentions pinching the screen as another way to leave Clear display (#84).

* A handful of switches now start off, like the rest of Hushfeed's switches, because their patches join the default selection. If you picked one of these patches before and want it to keep working, turn its switch back on after you update. Under Privacy that's Block contact list access, Block installed app scanning, Block location, Block clipboard reads, Block motion sensors, Don't save new searches and Show when the camera or microphone is in use. Under Comments it's Thumbs down blocks the commenter, Links in comments open and Hide comment popup ads, and under App it's Turn off haptics and Turn off screen transitions.

* Morphe Manager's simple mode now picks 107 of Hushfeed's 130 patches, up from 55, so most of them no longer need Expert mode. Every switch the newly picked patches add starts off, and TikTok looks and works the way it ships until you turn something on in Hushfeed settings. Expert mode is still how you get the other 23, and the README's Patches section lists them with the reason each one stays out. Each patch's description now says where its switch is and that it starts off.

* Morphe Manager has a new Interface group for the patches that change how TikTok looks. AMOLED dark theme, Use system font and Turn off screen transitions move there from Performance, Change app name, Custom launcher icon and Hide the launcher shortcuts from Settings, and Feed text sizes from Interaction.

## 0.69.0 (2026-10-08)

* A TikTok video link you open now shows its video even when a feed filter would hide it, like Hide videos you have already seen for one you watched before (#117). TikTok loads a linked video as a feed page of its own, so filtering it out left TikTok's error screen there. Only that one video gets past the filters, and only for a minute after the link. Links to photo posts and the mobile site's older `m.tiktok.com/v/<id>.html` links count as one post too, here and for `Lock the feed`.

* Leaving a LIVE room no longer closes TikTok when Remove LIVE extras is in your bundle (#119). The patch skipped a start-up step of the gift-effect widget that TikTok needs again when the room closes. It keeps that step now and still skips the widget's own setup, so animated gifts stay off.

* Remove content credential and card scanner assets now empties Pitaya's Python runtime too, the five Python and NumPy libraries the Pitaya models ran on. Nothing else in TikTok loads them once the Pitaya feature is gone, which this patch already empties. The APK gets about 6.7 MB smaller than before, about 19 MB in all, and split bundles still match, since they carry the same files for arm64.

* Skip content warnings has a second switch under Feed screen, Hide unverified content notices, off until you turn it on. It takes away the Check sources banner TikTok puts on a video it marks as unverified, and the warnings TikTok shows when you go to share one. Skipping the tap-through overlay still has its own switch.

* New patch, Skip first-launch setup, off in the default selection. Pick it and a fresh install opens on the feed without TikTok's interest picker, the language and gender questions, the creators to follow, the swipe up tutorial or its own notification page. Consent, age and sign-in screens still show, and so does Android's own notification prompt. The switch, Skip TikTok's setup screens in Hushfeed settings > App, starts on, since the setup runs before you could reach it.

* Block popups has a new switch under Feed screen, Hide TikTok's wind-down screens, off until you turn it on. It stops the bedtime wind-down, the breathing exercise and the daily limit screen TikTok puts over the feed. It only acts on an account TikTok's own settings say is an adult's. A teen's account keeps every one of them, and so does an account Family Pairing links to a parent. With Leave when TikTok says time is up on, the daily limit screen still comes up so that switch can act on it, and pausing Hushfeed brings them all back.

* Hide video overlays has a new Hide Footnotes switch under Feed screen, and Hide inbox items has two more under Inbox, Hide Bulletin board and Hide the group chat prompt. They're all off until you turn them on. Hide Footnotes keeps TikTok's banner off videos that carry a note, Hide Bulletin board takes its rows out of your Inbox, and Hide the group chat prompt stops the banner at the top of the Inbox that invites you to start one.

* Swipe for brightness and volume has two new rows under Feed screen > Gestures, Left edge strip and Right edge strip. Each one can be Brightness, Volume or Speed, and Speed is there when the Playback speed patch is in your bundle. Set to Speed, a drag along that edge speeds the video up or slows it down in steps of a quarter, from 0.5x to 3x, with the speed shown on screen as you go. The change is for that video only. The next video starts at your saved default, and nothing you've saved changes. The left edge is still brightness and the right is still volume until you change them, and a drag from anywhere else still scrolls the feed.

* Feed tab navigation can now change the words under the bottom tab icons, from Hushfeed settings > Feed tabs. Hide the bottom tab names takes them away and leaves the icons. A name row for Home, Friends, Inbox, Profile and Shop puts a word of your own under that tab, and an empty row keeps TikTok's. Both apply right away, and clearing a name brings TikTok's back.

* Hide inbox items has two more switches under Inbox > In a chat, both off until you turn them on. Turn off double tap to react stops a double tap on a message from putting a heart on it, and Turn off swipe to reply stops a sideways swipe from starting a reply. A single tap and a long press on a message work the same either way.

* Run beside the store app now points a renamed copy's leftover uses of TikTok's package name at the copy. Its settings shared between TikTok's processes and the data it hands the live wallpaper service go to the copy itself, named however Clone app named it, instead of to the store app installed beside it. TikTok's checks for app-settings and Play links that name its own package now accept the copy's name as well as TikTok's. A copy that kept the store name, and a paused Hushfeed, behave as before.

* Region spoof's Match region fields in requests now leaves sign-in requests alone. Signing in, signing up, account checks, token refreshes and logging out go out with your real region, including the system region and time zone TikTok saved as it started. The rest of TikTok's requests keep the preset. The switch's description in Hushfeed settings says so too.

* Network proxy checks the proxy again when TikTok comes back to the screen, at most every five minutes, so a proxy that stops answering partway through a session gets one notice instead of none. Emptying the host or port field now saves, which leaves the proxy off, and Reset settings clears the proxy's user name and password as well. They never go into a file, so Undo leaves them empty.

* New patch, Trust user certificates, left out unless you pick it. It lets TikTok trust certificate authorities you install in Android's settings as well as the system's, for looking at the app's traffic through a proxy like mitmproxy. Anyone who gets a certificate onto that phone could read TikTok's traffic too, so it's meant for a phone you test with.

* Sanitize sharing links has a new switch in Hushfeed settings > Privacy, Copy the full link for short links, off by default. When Copy link gives you a short vt.tiktok.com or vm.tiktok.com link, Hushfeed opens it once in the background, reads where it leads and puts the full video link on your clipboard instead, with your other link settings applied. TikTok sees that open, just as it would when anyone taps the link. A link you send straight to another app goes out the way TikTok made it.

* Copy bio and IDs has a new switch in Hushfeed settings > App, Account facts on profiles, off by default. A profile's share sheet then gets an Account facts button next to the copy buttons. It lists when the account joined, its region and language and when its username and display name last changed, and says so when the account is private or shows its liked videos, all from what TikTok already sent for the profile. Nothing extra is fetched, and a date, region or language the server left out says Not sent. Copy puts the whole list on the clipboard.

* Feed filter has a new switch under Advanced, Show how many were filtered, off by default. It puts a small label under TikTok's top tabs that counts the posts the feed filter has taken out since TikTok started, ads and the rest alike. Tags and banners it hides inside a post don't add to it, and neither does a video TikTok tries again from its cache. It only shows on the Home feed once something's been taken out, and taps go through it to the video.

* Feed filter has a new switch under Words, countries and languages, Match text stickers too, off by default. With it on, Blocked caption words also reads the text stickers on a video, the words a creator types over it in TikTok's editor, and hides the video when one matches, the same way a caption match does. Text that's part of the picture itself isn't there to read. If your filters ever hide everything TikTok just sent, the notice names these as Text sticker words.

* Advanced downloads has a new switch under Video, Fall back to the watermarked copy, off by default. When the video without the watermark can't be fetched, Hushfeed saves TikTok's own watermarked copy instead of nothing and says so when it's done. That copy is the size TikTok's own save uses, so it can be smaller than the quality you picked. A cancel, or running out of space or time, still stops the save as before.

* Advanced downloads has a new switch under Video, Mark saved videos, off by default. It puts a ✓ before the view count of every grid video Hushfeed has saved on this phone, so you can tell what you already have without opening it. A saved video in the feed gets the same mark before the time on its creator row, wherever Always show publish date shows that time. It goes by the record Check for already-saved videos keeps, so it works only while that switch is on, and photo posts never get the mark. A video you've deleted since keeps it until you use Forget saved videos. Pause Hushfeed turns it off.

* Video covers can be saved. Advanced downloads has a new switch under Video, Save the cover as well, off by default. With it on, a Download also saves the video's cover at the largest size TikTok sends. It doesn't when Download hands the link to another app, or when you open a video you'd already saved instead of saving it again. Long press controls has a matching choice, Save the video's cover. Covers go to your photo folder, named after the video, and a HEIF or WebP cover comes out as a JPEG when Android can convert it.

* Custom launcher icon has a new option, Icon picture. Give it the path of a square PNG from 432 to 1024 pixels a side and it puts your picture where TikTok's note was, on Android 8 and up. The icon style still picks the color behind it, and with a picture there's no themed version. If the file can't be used, patching stops and says why before anything in TikTok changes.

* Advanced downloads has two new switches under Video, both off by default. Tag saved videos with their details writes the caption, creator, publication date and link into the saved MP4, where media players and ffprobe read them as the title, artist, date, comment and description. Save details as JSON makes the details file beside the video a JSON file instead of plain text. A video whose layout the tags can't be written into is still saved, just without them.

* Always show publish date has two new switches under Feed screen > Video info, both off by default. Show the time to the second swaps TikTok's short date by the creator's name for the full date and time, seconds and your time zone included, on a 12 or 24 hour clock as your phone is set. Show dates on profile grids puts the day each video was posted under its view count, like Oct 7, with the year added for posts from another year. With Show engagement rate on too, the date sits on its own line under the count and the rate. A grid video TikTok sent without its time still gets a date, read from its ID, which carries the posting time.

* Comment tools has another new switch, Hide comment box buttons, off by default. It takes the photo, @ and gift buttons out of the box where you write a comment. The emoji button stays, and typing and sending don't change. It's under Hushfeed settings > Comments, and Pause Hushfeed turns it off.

* Comment tools has a new switch, Hide comment surveys, off by default. TikTok sometimes puts a question card in a comment list to ask what you think, and with the switch on the list is built the way it is for an account TikTok sends no survey to. It sits under Hushfeed settings > Comments, below Hide comment polls, and Pause Hushfeed turns it off.

* Notification controls has a new switch under Inbox, Turn off push notifications, off by default. With it on, TikTok's push service isn't set up when the app starts, and nothing TikTok posts reaches the notification shade unless it's ongoing, like media controls. TikTok's wake locks are skipped as well, apart from the ones for a LIVE you're hosting and for background work that shows its own notification. You won't hear about new messages until you open TikTok, and a notification dropped while it's on doesn't come back. It takes effect after a restart, and turning it off or pausing Hushfeed sets push up again the next time TikTok starts. Unlike Limit background traffic's Skip push setup option, it doesn't need a repatch to undo.

* Screen time has a new switch, Open shared videos alone, off by default. A link to one video, like one a friend sends you in another app, opens just that video, and the feed won't swipe past it, so there's no next video to fall into. It swipes again once another video plays, like after a refresh or a tap on Following, or when you come back to TikTok after 10 minutes or more away. Neither Auto-advance nor TikTok's own auto scroll moves on from it, and the other feed tabs, like Following or Friends, still swipe as usual. The row needs the Block author button and Feed tab navigation patches, and Pause Hushfeed turns it off.

* Automatic video advance has a new switch under Playback, Auto-advance in search results, off by default. It answers yes to TikTok's own search auto scroll flag, which search results read instead of the For You one, so videos opened from search can move on at the end too. If you leave a search while it's scrolling, TikTok picks the scroll back up in your next search, and that one still stops at your Auto-advance limit and for Screen time like any other. Restart TikTok after turning it on.

* Block popups' checklist now also lists the sheets and floating cards TikTok's server sends as campaigns, under the campaign's own name, so ticking one stops it before it's built. They never reached the checklist before. A new switch under Feed screen > Popups, Hide the LIVE bubble, off by default, stops the bubble TikTok floats at the top of the feed to point you to a LIVE.

* Use system font has a second switch, Use system emoji, that draws every emoji with your device's own emoji font. TikTok's fonts don't carry emoji, so most already come from your device, but TikTok fills in the newest ones your device doesn't have with Google's emoji. With the switch on it doesn't, and those may show as a box or in pieces instead. It's off by default and needs a restart. Switch: Hushfeed settings > App.

* Two new patches, Turn off haptics and Turn off screen transitions. The first stops the short vibrations TikTok plays on its own taps and gestures, the long press buzz included, and your keyboard and your phone's own haptics stay. The second opens and closes TikTok's screens without their slide, while swipes inside a screen still follow your finger. Neither is in the default selection, and each switch starts on once you pick its patch, under Hushfeed settings > App > Appearance.

* Long press has a new choice, Save the frame on screen as a photo. The press saves the picture the video is showing as a JPEG in the Photo destination folder, DCIM/TikTok unless you've changed it. It's read from the video itself, so the caption and the buttons drawn over it aren't in it. Pause first to pick an exact frame. The file takes the video's name plus where the frame came from, like `_frame_1m05s`.

* Custom offline videos limit now goes up to 10,000 videos (it stopped at 1,000), and the limit's row says about how much storage that many videos take. How many TikTok actually sends is still up to its servers.

* Feed filter > Advanced has a new switch, Keep offline videos out of the feed, off by default. TikTok slips the videos it saved for offline viewing back into For You when it can't load enough new ones, and with the switch on they're all taken out, the whole offline fallback list included. Your offline list stays as it is, and Filter TikTok's offline videos greys out while the new switch is on.

* Long press has a new choice, Set a sleep timer that closes TikTok. The press opens a picker of 15, 30, 45, 60 or 90 minutes, and a toast says when TikTok will close. When the time runs out the video stops and TikTok closes the way a swipe away from Recents closes it, background play included. Pressing again while a timer runs offers to turn it off. If the phone slept through the end with nothing playing, TikTok stays open rather than closing on you the next morning.

* New patch, Stop recording watch history, with a Privacy switch that stays off until you turn it on. It holds back the view report TikTok sends for each video you watch, which is how videos get into Activity center > Watch history. Your views stop adding to view counts and For You has less to learn from, and TikTok still sees likes, follows, searches and its own usage logs. Videos already in Watch history stay.

* Hushfeed settings > Feed filter > Seen videos has two new rows, Save seen history to a file and Restore seen history from a file. Save writes the signed-in account's seen videos, and when each was seen, to a JSON file that doesn't name the account or carry any settings, and the row says plainly that the file is viewing history. Restore checks the whole file first, then adds it to the account that chose it. A video in both keeps the newer date, and the banner counts what was added and what was already there, too old, dated ahead of the phone's clock or past the 10,000-video limit. Switching accounts or stopping a slow file app before the merge changes nothing, and a save the file app already has is reported once it answers. TikTok's own data export still goes through Import watch history.

* The Blocked caption words and Hidden LIVE categories editors in Hushfeed settings > Feed filter have a sample box now. Type a caption or a category under your rules and the editor says which rule matches it, that nothing matches, or what's wrong with a rule, before you save anything. It runs the same matching the feed uses, and it only covers these word rules, not every filter. Nothing is saved, counted or sent while you try it.

* Screen time has a new switch, Don't start the first video, off by default (#83). When you open TikTok from its icon the first video in the feed waits for one tap, the same catcher Don't start the feed on returning uses, with the tab bar still free. Opening TikTok from a link, a notification (including the ones TikTok sends as an icon tap) or a shortcut isn't held, and neither is a reopen from Recents. The catcher now also leaves room for a tab bar drawn after it went up.

* The Video, Photo and Comment media filename editors in Hushfeed settings > Downloads now preview the template as you type it. You see the folder and file name a made-up post would get from Hushfeed's downloader and from TikTok's own, plus the sound, details and subtitle files you have on, and anything in braces that isn't a token is named so a typo doesn't go unnoticed until the next save. {original} and {media_id} get their own note under Hushfeed's downloader, which keeps them as typed.

* New patch, Run beside the store app, for a second TikTok next to the one from the store. Morphe's Clone app patch already gives the patched app a new package name so Android installs both, but the renamed copy registered your phone under that new name, TikTok's servers didn't give it a device ID, and logging in failed. Select this patch with Clone app and the copy registers under TikTok's own name, while each app keeps its own data and login. A build that keeps TikTok's package name isn't touched, and pausing Hushfeed puts the copy's own name back. Google and Facebook sign-in can't work in a renamed copy, so log in there with your email or phone number. It isn't selected by default.

* Diagnostics has a new row, Log diagnostics for 15 minutes. Tap it before you reproduce a bug and everything is logged for a quarter hour, then logging stops by itself. The row shows when it ends and a second tap stops it early. Restarting TikTok keeps the same end, setting the phone's clock back can't stretch it, and a phone restart ends it. It never moves the Log diagnostics switch, so logging you left on stays on, and backups leave it out. The Log diagnostics switch now says plainly that it stays on until you turn it off.

* Block the advertising id in Device privacy guard now covers every place TikTok reads it. Two ad SDKs inside the app ask Google's ad service for the id on their own instead of going through Play Services, and they still got the real one. With the switch on they get the blank id too, and every check of whether you've opted out of ads personalization says you have, which is what Android tells apps once you delete your advertising id. Pause Hushfeed still hands TikTok the real answers.

* New patch, Network proxy. Set an HTTP or SOCKS5 proxy in Hushfeed settings > Region, restart TikTok, and its own network stack sends the feed, search, comments and the rest of its API through it. Plain Java connections go through it too. Videos and LIVE streams stay direct, because TikTok's player opens its own connections. TikTok's network stack can't sign in to a proxy, so a user name and password only reach the Java side, and the password never goes into a settings backup. If the proxy doesn't answer when TikTok starts, a message says so. Other apps aren't affected, and it's off by default.

* New patch, Picture-in-picture. Turn on Keep watching in a small window in Hushfeed settings > Playback, and when you leave TikTok while a video plays it keeps going over your other apps with just the video showing, no buttons or caption. The window has a play and pause button and takes the video's own shape. It works in the feed and on videos you open from a profile, search or a sound, and needs Android 8 or later. It's off by default.

* New patch, Always upload in HD. Turn it on in Hushfeed settings > App, under Posting, and every video you post goes through TikTok's own HD upload, just as if you'd switched HD on yourself on the post page. A clip TikTok doesn't count as high quality posts the way it always did. While it's on, turning HD off on the post page won't stick. It's off by default.

* New patch, Keep pulled sounds. When a sound gets pulled for copyright or in your region, TikTok mutes every video that uses it. Turn on Play sounds TikTok pulled in Hushfeed settings > Playback and those videos play with their audio again, in the feed and in search. TikTok may still show the sound as unavailable. It's off by default.

* Region spoof has a new switch, Match region fields in requests, in Hushfeed settings > Region. Every request TikTok sends carries the region its servers last saved on your phone and your network's country code, and neither one followed the preset before. With the switch on, both do. The other region fields in a request already follow Match locale and timezone to country. It's off by default.

* LIVE controls has a second switch, Show exact LIVE viewer counts, under Hushfeed settings > Playback. A LIVE room's viewer count at the top right shows the real number, like 1,234, instead of TikTok's rounded 1.2K, and so does the count in a programmed LIVE, collapsed, expanded or in landscape. It's off by default.

* New patch, LIVE controls. A LIVE that shows up in your feed can count down and drop you into the room without a tap. Turn on Stop LIVE previews opening by themselves in Hushfeed settings > Playback and it stays a preview until you tap it. It's off by default.

* Device privacy guard picks up two more switches under Privacy, both off until you turn them on. Hide a VPN connection keeps TikTok from telling you're on a VPN, and only the VPN reads as off to it, so your other connections stay as they are. Block the advertising id hands TikTok the blank id Android gives after you reset yours, so this device can't be matched across apps by it. Both take effect without a restart, and Pause Hushfeed gives TikTok your real VPN state and id back.

* New patch, Stop search autoplay. Turn on Stop search results playing on their own in Hushfeed settings > App and the videos in your search results stay on their cover until you open one. The feed plays as usual.

* Ghost mode has a new Hide online status switch under it in Hushfeed settings > Privacy. With both on, TikTok stops sending the activity report that shows your friends a green dot or Active now while you're in the app. That same report brings back your friends' status, so theirs may stop updating for you while it's on. It's off by default.

* Look like the store app can now name a different store as TikTok's installer. Pick Play Store (still the default), Galaxy Store, AppGallery or Amazon Appstore under the switch in Hushfeed settings > App, then restart TikTok.

* Swipe for brightness and volume, a new switch under Feed screen > Gestures, lets you drag up or down along the left edge of a video to change the screen brightness, or along the right edge to change the volume, with a small level shown on screen. It works on the feed and on a video opened from a profile. A drag that starts anywhere else still scrolls the feed, and a tap does what it always did. Edge strip width sets how wide the edges are, from 5 to 30 percent of the screen. It's off until you turn it on, and the brightness goes back to your phone's setting when you leave the video.

* Hide inbox items now reaches inside a chat too. Under Inbox > In a chat there are three new switches, all off until you turn them on: Hide call buttons takes the voice and video call buttons off the top of a chat, Hide sticker suggestions drops the sticker banner, and Hide suggested replies stops TikTok's reply suggestions and the banner that introduces them. The chat details button and everything you send are left as they were.

* Fade the video controls, a new number under Clear display, dims the buttons, caption, music disc, search bar and tabs over the video to the level you pick instead of hiding them, which helps against screen burn-in while you can still see where everything is. 100 leaves TikTok as it is, and faded controls still take taps. At 0 the buttons and caption are hidden the way Clear display hides them, and the tabs stay at 10 so you can still find your way around.

* Lock the feed, a new switch under Screen time, keeps For You, Following and the other feed tabs behind a calm panel, and the feed won't swipe. Inbox, profiles and search work as usual, a link to one video still opens that video, and the app opens on Inbox instead of a feed you've shut. The Friends tab's feed is covered too, and clearing the controls doesn't lift the panel. Only a link to a single video gets through, not a profile or a search link. With Wait a day to loosen the budget on, turning Lock the feed off waits until the day starts over, the same as a longer budget does. It's off until you turn it on, and Pause Hushfeed turns it off with everything else.

* New patch, Block popups. Its checklist under Feed screen > Popups lists each popup TikTok has tried to show on your phone, like the follow-your-friends card, and stops the ones you tick the next time they come up. Nothing is blocked until you tick something. CAPTCHA, verification, sign-in, age, ban and legal consent screens never show up in the list and are never blocked.

* New patch, Story controls. Two switches under Playback, both off until you turn them on. Loop a story replays a story from the start when it ends instead of moving to the next one, and Hold a photo story keeps a photo on screen until you tap or swipe. Tap or swipe still moves on either way.

* Export comments, a new switch under Comments, adds Export CSV and Export JSON under the comment search box. Each one saves the comments and replies the video has loaded to a file you pick, with the author, text, time, likes, reply count, pinned, creator liked, picture count and language for every row, and a count beside the buttons that matches the rows in the file. Open the reply threads you want first, since TikTok only loads a thread's replies when you do. If your file app stalls, the app offers Stop waiting. It's off until you turn it on, and it needs Search within comments.

* Remove feed ads now also keeps the "Find fresh ideas on Lemon8" card out of For You. It's an install promo TikTok slots between videos, so no ad flag marks it. Hushfeed stops TikTok asking for it and drops it from the feed if one arrives anyway, and it shows up in the feed filter report under Ads.

* New patch, App lock. Turn on Lock TikTok under Privacy and TikTok asks for your fingerprint, face or screen lock PIN when it starts, and again when you come back after the delay you pick (right away, or after 1, 5 or 15 minutes). Nothing shows and the video stays stopped until you verify with your screen lock. A link you open from another app still lands on its video once you're in, and TikTok's preview in recent apps is blank while the lock is on. Android 9 and up use the system authentication prompt, and older phones get the screen lock check. A phone with no screen lock opens TikTok as before and says why. Pause Hushfeed leaves the lock on, so pausing isn't a way past it.

* Advanced downloads can save a photo post as one MP4 with its sound. Turn on Save photo posts as a video under Downloads. TikTok's Download video on a one-photo post then makes a clean video with no logo, handle or end card, and a post with several photos asks whether you want the photos you picked or a video of them. Each photo shows for 3 seconds by default (Seconds per photo goes from 1 to 10), the sound is cut or repeated to fit, and if it can't be fetched the video saves silent and the notice tells you.

* New patch, Prefer H.264 playback. Turn on Prefer H.264 video under Playback and a video TikTok also offers in H.264 plays that version instead of HEVC or ByteVC2, which can help a phone that stutters or runs hot. A video without one plays as before. With Play SDR instead of HDR or Playback quality on too, they pick among the H.264 versions.

* New patch, Show engagement rate. Its switch under Feed screen > Video info works out a video's likes, comments, shares and saves as a percentage of its views, from the counts TikTok already sent with it, so nothing extra is downloaded. The rate shows after the creator's name on the video you're watching and after the view count on profile grids, like 12.3K · 4.2%. A video without a view count shows nothing.

* New Show exact counts switch in Feed screen > Right column. It shows likes, comments, shares and other counts as the full number, like 1,234,567 instead of 1.2M, using your phone's digit grouping.

* New patch, Custom launcher icon. It gives TikTok's icon a themed layer, so with themed icons on in Android 13 and up the note takes your wallpaper's color. Its Icon style option also swaps in a black background, or a plain white-on-black or black-on-white note, on Android 8 and up.

* New patch, Lift text length limits. Its switch under Comments > Writing lets a comment, a repost note or your bio run past the length TikTok's app stops typing at, instead of cutting you off at the counter. TikTok's servers still decide how long a text they'll take.

* New patch, Remove avatar rings. Two switches under Feed screen > Right column take the story ring and the pulsing LIVE ring off profile pictures on the feed and in comments, and the story ring off profiles too. With them on, tapping the picture opens the creator's profile instead of their story or their LIVE.

* New patch, Play SDR instead of HDR. Turn it on under Playback and videos that also come in HDR play their standard version, so the screen doesn't jump to full brightness when one starts. A video TikTok only offers in HDR still plays. With Playback quality on too, it picks among the standard versions.

* New patch, Copy bio and IDs. Long-press a profile's bio to copy it. The share sheet a profile's menu opens gets Copy username and Copy user ID buttons, and a video's share sheet gets Copy video ID. Each copy says what it copied in a toast. Switch: Hushfeed settings > App > Copy bio and IDs.

* New patch, Show follow status. Open a profile that follows you and "Follows you" shows under its @username. If you follow it and it doesn't follow you back, it says that instead. Your follower and following lists mark the accounts you follow that don't follow you back. It uses the follow status TikTok already sends, so nothing extra is fetched. Switch: Hushfeed settings > App > Show follow status.

* Feed filter has a new Show only mutual friends on the Friends tab switch. With it on, the Friends tab drops posts, reposts and LIVEs from accounts you follow that don't follow you back, and from strangers and suggested accounts. A friend's repost stays even when the video is someone else's, and your own posts and reposts always stay.

* Hide AI-generated videos catches a lot more now. Besides TikTok's visible AI label, it reads the AI marks TikTok keeps on a post without always showing them: the creator's AI disclosure, TikTok's own moderation verdict, AI sources in the content credentials (C2PA), posts made with TikTok's AI effects like AI Alive, AI remix and AI portrait, and tags like #ai or #aigenerated. The filter report counts each one under AiSignals by the mark that caught it. Feed filter also covers the newer version of the Friends tab feed, so its rules apply there too.

* Show where a video was posted now works on videos where TikTok hides the post time, which is most of For You unless Always show publish date is on. It also shows on videos you open from search, a creator's profile or a shared link, and it switches to the right country as soon as an opened video starts instead of keeping the one from the feed. A long name gets shortened a little so the country isn't cut off along with it.

* In Feature Gate Lab, turning overrides on from a gate's own page now makes its Forced result switch available right away. Before, it stayed greyed out until you left the page and came back.

* Remove LIVE extras now says in its description that it can take away the red and blue battle score bar and the co-host guests' names in LIVE. It's off unless you pick it, so leave it unticked if you watch battles.

* Drop the animated image cache works differently now (#100). The old version threw away cached frames, so animated stickers and GIFs stuttered and memory use didn't go down. Now TikTok keeps only the frame on screen for each animation and stops decoding frames ahead of time, and each next frame is drawn from the one before it.

* Hide the Clear display controls moved to Feed screen > Clear display, right under Automatic clear display, instead of the end of Around the video.

* Clear display now keeps the bottom tabs (Home, Friends, Inbox, Profile) away on the main feed until it ends. With Automatic clear display on, they could stay over the first video after TikTok was opened fresh. Other pages, like Inbox opened from a notification, keep their tabs.

* With Automatic clear display on and no delay, the next video stays cleared while you swipe to it, instead of showing its buttons, caption, progress bar and tabs for a moment (#84). Tapping Restore display still brings everything back.

* In Clear display, the search, place or product link under the caption can't be tapped by accident anymore, and neither can the wide search bar newer TikTok versions put at the bottom. TikTok only faded it out, so a tap near the bottom of a video could open a search you couldn't see (#84).

* Clear display now also takes the Add comment bar off photos and videos you open from search or a profile, and Restore display brings it back (#84). Before, it stayed at the bottom unless Hide the comment bar on opened videos was on.

* With Hide the Clear display controls on, the progress bar is still there to drag, just invisible, so you can move through a video along the bottom edge without leaving Clear display (#84).

* Feature Gate Lab has 13 new reviewed presets for features other TikTok mods enable by flag. There's repost with a comment, the profile banner with the new profile layout, live photo, camera and audio comments, comments saved to Favorites, comment sort and dislike styles, message bubble colors with the Inbox archive and sharing to more chats at once, Manage topics, visual search, AI Self, the long-press menu on every post, TikTok's own hold to speed up, its background play and auto-scroll, and post dates in the feed. Every preset was checked against 47.0.3, 47.1.3 and 47.1.4. Show See translation was 47.1.3 only and now covers all three. The list shows just the presets for the TikTok you have installed. Some of these features also depend on what TikTok's servers allow for your account.

* Remove ads now also catches creator posts TikTok runs as ads. They don't carry TikTok's ad flag, so they were getting through, but TikTok marks them in the post's commerce details and Hushfeed reads the same mark TikTok does. The filter report counts them under AdSignals. Skip the splash ad also stops the startup tasks that preload TopView takeover ads and ask the server for a real-time splash.

* Feed filter has a new Hide unpersonalized For You videos switch. It hides the fill-in videos TikTok pads For You with when it hasn't picked anything for you, the ones it sends from its for_you_page_999 pool with no reason attached. If a whole batch is fill-in, the batch stays, so the feed never stalls on it. The filter report counts each For You batch by the pool TikTok says it came from, next to how many the switch took out. Creator exceptions get through it the same way they get through the other preference filters.

* Searching Hushfeed's settings puts a setting whose name matches above one that only mentions those words in its description, so "original photos" now lists Download original photos first and Photo filename after it. Searching "debug", "debugging", "logs" or "logging" finds Log diagnostics, and each translation has its own words for it too.

* A photo TikTok only sends as HEIF now has a second way to become a JPEG. Samsung's image decoder turns TikTok's HEIF down, so Hushfeed reads it the way the phone's media scanner does instead, and keeps the file TikTok sent only when neither one can read it.

* What's new can show a release in the phone's language now (#91). The 0.68.0 and 0.67.1 notes are translated into all eight languages Hushfeed's settings come in, and older releases stay in English with a short line saying so.

* With debug logging on, the diagnostic file now lists each share sheet item Hushfeed hides, which row it sat in and what kind of view it was (#120). People in the Send to row are listed without their names. It's there to pin down why TikTok's smaller share sheet loses its rows when something is hidden.

* The FAQ on Hushfeed's GitHub page explains the pure black Profile and Inbox some people see without AMOLED dark theme. It comes from TikTok 47.1.4's own dark mode, and a build without that patch shows the same colors with Hushfeed paused (#69).

* The troubleshooting guide on Hushfeed's GitHub page now answers whether Feature Gate Lab can hide CAPTCHA popups (it can't), and walks through trying one of the Lab's reviewed presets (#111).

## 0.68.0 (2026-10-06)

* Download original photos saves every photo as a JPEG (#105). TikTok lists each photo as a HEIF copy first, so they were landing as .heif files that a lot of gallery apps and computers can't open, and some phones, Samsungs included, can't decode TikTok's HEIF at all. Hushfeed now takes the WebP copy TikTok lists beside each HEIF and saves it again as a full-size JPEG on Android 9 and newer. When TikTok lists a JPEG copy, that one is saved byte for byte instead. A photo that can't be converted keeps the file TikTok sent, and so does one with see-through parts. The setting's description says JPEG now too, and story photos work the same way.

* Hiding the status bar now also removes the black strip TikTok keeps above videos for it, and on Android 14 and older the video draws behind the camera cutout instead of below it (#97). A new Hide the Clear display controls switch takes the close button, progress bar and pause and speed buttons off the screen while Clear display is on, along with the close button photo posts show in the corner. They're back the moment you leave Clear display.

* Clear Display now hides the stories button above Following when TikTok leaves it up, and puts it back as soon as you leave Clear Display (#84). Pause leaves both the stories button and the top tabs to TikTok. Automatic Clear Display also waits until TikTok has really cleared the screen before it counts a try, so a first video TikTok wasn't ready for still gets cleared.

* Automatic Clear Display retries on the current video after focus returns, including the first video after startup (#84). A canceled or failed attempt no longer prevents another try. Manual exit remains respected, and callbacks from an earlier video cannot cancel the next video's timer.

* Back up, Restore and Import watch history don't get stuck behind a slow file app anymore. If the file app hasn't answered after a few seconds, the row offers to stop waiting, and stopping before anything was read or written leaves your settings and history as they were. A backup the file app already has is the one exception: the row says the file app hasn't said yet whether it saved it, and you get the real answer once it does. A file app that never lets go of a file holds only that row, which says so, instead of piling more work up behind it. Turning the phone mid-restore keeps the restore going.

* Feature Gate Lab's Export loaded values and Import loaded values don't get stuck behind a slow file app anymore. If the file app hasn't answered after a few seconds, the Lab offers to stop waiting, and stopping before anything was read or written changes nothing, not even a file you picked to replace. Tapping either one again while a file is still out says so, where it used to queue another to run whenever the first one ended. Exporting over an older, bigger export no longer leaves the end of the old file behind, which made the new one unreadable.

* Picking an existing backup file to replace no longer risks losing it. If the backup stops, or fails before anything goes into the file (a feed rule list too long for a backup, say), the file you picked keeps your older backup instead of being deleted. An empty file the picker made for the backup is still cleaned up.

* Settings search lists the rows where your search is a whole word first. Searching "counts" used to put Hide verified accounts and Blocked creators, where it only turns up inside "accounts", above the rows that are about counts. Rows that match only inside a longer word still follow, in page order, and translated settings sort by the same rule.

* Settings search now finds every box in a checklist, ticked or not, so searching "counts" finds Counts under the buttons in the right column list. Opening a box's result opens the list scrolled to that box without changing it. A list that's open when the screen rotates comes back with your unsaved ticks.

* Switch rows in Hushfeed's settings change shape when the screen is narrow and the text is large. The switch moves under the text, at the end of the row, and the title and description get the whole width. A German title at twice the text size on a small phone no longer breaks mid-word into four short lines. Wider screens keep the usual layout, and a row scrolled from one shape into the other changes back.

* What's new now tells you the notes are in English when the rest of the settings are in your language. The notes are also marked as English text for screen readers.

* Undo clearing seen videos now restores history in the background and reports how many cleared records still fit the history limits. It no longer says videos were restored when newer watches leave no room for them. A failed save keeps Undo available.

* Undo now commits watches recorded during restoration before counting them. Older queued writes also preserve newer watch times that Undo has already saved.

* Media saves now honor the server's full retry delay, including HTTP dates, before following a redirect or trying another mirror or subtitle track. A delay beyond the save's time limit stops the job with a clear message and keeps files already saved. Cancel also interrupts a retry wait.

* Saving a diagnostic report or a feature gate report runs on a thread of its own, so a slow media store can't hold up the threads the rest of Hushfeed shares. Tapping Save again while a report is still saving says so instead of starting a second one.

* Hushfeed now builds on Morphe patcher 1.15.1, so it needs Morphe Manager 1.34.0 or newer. Manager 1.33.0 asks for an update before it loads the bundle. ARSCLib follows the patcher to 9b742c412d, with its hashes checked against the downloaded files, and the release checks patch with desktop CLI 1.18.1.

* Every Guava request in the build now resolves to 33.7.2, the release outside GHSA-xxph-c9ww-hj94, across the settings, plugin and project graphs rather than only where the catalog's pin reached. Its checksums were verified against Maven Central before the strict dependency check accepted them. Guava stays on the build and patching side: the patch bundle and the extension carry none of it. The check that patch sources don't import Guava directly used to pass without reading a file. It reads them now.

* An edit to the Java extension alone no longer reruns the fingerprint checks against the APK fixtures, since those never read it. Full test commands and release checks still cover every test, and a change to a patch, a test, a dependency or a fixture still reruns them.

* Documentation edits no longer rerun unchanged APK fixture tests. Full test commands and release checks still cover every test, and source-reading checks now track their external inputs. Replacing an APK invalidates test results even when its size and timestamp match.

* Local storage scanner checks now keep Java diagnostics visible without treating successful runs as failures in Windows PowerShell.

* Local APK signing now accepts harmless Java startup diagnostics from heap and CPU limits. Invalid certificates and failed signing checks still stop installation.

## 0.67.1 (2026-10-03)

* Settings are easier to find. All five buttons Hushfeed draws on videos sit together under Feed screen > Buttons on videos. Playback now holds every player switch, including the progress bar and its thumbnail, stop looping and resume after scrolling, which were on App. Screenshots and the status bar moved to App > System along with Look like the store app. Allow Duet and Stitch is on Share sheet now. Your saved choices stay as they were.

* Every button Hushfeed draws on videos now starts off: block, hide, block sound, Not interested and mute. A fresh install shows none of them until you turn one on under Feed screen > Buttons on videos. If you used the mute button, turn on Show the mute button on videos again.

* Remove unused language packs no longer stops the whole patch run when Languages to keep is left at all and the APK carries a language set that hasn't been checked, like a split bundle merged with a single language. Nothing is removed then, and the patch log says why (#96).

* The streak line under Keep a streak going says "Sent to 15/15 chats" once TikTok has taken every message. It calls delivery unconfirmed only for a chat whose hand-off hit an error or never finished (#92).

* Show the hide button and Show the block sound button now draw their own feed controls even when Show the block button is off. Both work through Feed filter, so they're listed only when that patch is in. New installs start those two helper switches off, so choosing Block author button doesn't add extra chips until you ask for them (#95).

* Pause keeps the saved Home long-press shortcut available, so guests can reopen settings and resume Hushfeed after closing the screen. A disabled shortcut stays disabled, ordinary Home taps still work, and TikTok's own long-press action is preserved (#89).

* Settings on Android 6 use the shipped languages' plural forms, including Russian one, few and many. Missing quantity translations fall back to English with the right singular form. Newer Android versions keep their own ICU rules.

* What's new keeps its full release history as the text grows. Large notes and international text no longer exceed Java's single-string build limit.

* Morphe Manager 1.33.0 shows all 106 patches in their ten categories, with nothing left uncategorized. The checks run before each build now cover single-ABI inputs on every supported TikTok version and reject altered native libraries or an empty patch result. Published bundles can be checked against GitHub release attestations or a pinned signing key.

* Limit background traffic keeps push setup intact by default, including when All is selected. Its optional Skip push setup choice starts off and can stop message and other notifications when enabled. Existing APKs need repatching from TikTok's original APK to restore push setup. Pause can't reverse this patch-time change (#86).

* Restoring settings now reports keys the current build can't restore, separately from settings missing from an older backup. Portable settings still migrate across TikTok versions, local device state stays intact, and Feature Gate Lab compatibility and Undo keep their existing behavior.

* Feed filter's Seen videos section can import the reviewed TikTok JSON watch-history export. Watch dates and the chosen account stay attached to the import, the existing age limit applies, and a banner reports added and skipped entries. Repeating an import adds nothing. Invalid or unsupported files and failed writes leave saved history unchanged. Files are limited to 2 MB and 10,000 entries, and links never leave the phone. An import that adds history ends Undo for an earlier clear and explains that change.

## 0.67.0 (2026-10-02)

* New patch, Block suggested video notifications, stops TikTok's "Videos you might like" pushes, the ones about popular videos it picked for you, like "25M+ people viewed". Its switch under Inbox starts on once the patch is in, so they're blocked from the first launch, and turning it off lets them through again. Messages, comments, likes, follows and videos from accounts you follow aren't touched.

* Hide search rewards (App) now keeps the floating coin off search as well as the points banner (#21). The switch only reached the banner's service before, so the coin stayed and the banner could come back. Now every search rewards piece takes the path TikTok already takes for accounts without rewards. TikTok decides this once per launch, so the switch now asks for a restart after you change it.

* Hushfeed's settings come in Azerbaijani (#77). Like the other languages they follow the language TikTok runs in, and it's a first pass, so corrections are welcome.

* The four resource optimizers accept a universal APK split down to one ABI, such as an arm64-v8a only copy (#43). They used to stop because the other ABI's libraries were missing. Every file the split kept still has to match its reviewed checksum, and a set missing only part of an ABI is still refused.

* Show author region puts the country on the video you're watching again after you swipe down (#75). TikTok keeps the videos above and below attached while you scroll, and the country was going on the one above, so it only showed after swiping back up.

* New patch, Stop saving search history, keeps new searches out of the search history TikTok saves on the phone. Its switch, Privacy > Don't save new searches, starts on once the patch is picked. Typed and suggested searches still work, searches you'd already saved stay until you delete them, and turning the switch off or pausing Hushfeed lets TikTok record again. It doesn't touch anything TikTok keeps on its servers.

* Streaks take several usernames separated by commas or new lines (#73). Each chat has its own attempts, so a recipient that couldn't be found can retry without repeating another chat's message. Duplicate names and names for the same chat are counted once. The sending account is checked again before each message. TikTok's reply receiver doesn't confirm delivery, so the status says delivery is unconfirmed and avoids retrying a chat that may already have received its message, even after the process stops.

* New patch, Feed text sizes, gives the video description and the creator's name their own sizes on Feed screen, from 8 to 48 (#66). Both start at 0, which keeps TikTok's size, and Android's font scaling still applies. Spoken captions keep their separate size.

* Build details under About copies or saves build identity and verified patch-time resource choices, even without Diagnostic tools or events. Automatic reports include the same facts. Older APKs show unknown, and runtime settings can't rewrite them. Patching an APK that Hushfeed already patched now stops with an error, so start from TikTok's original APK.

* A bundle saved under a filename or folder with a plus sign, a space, a percent sign or non-English letters now applies. The patcher used to read `+` as a space and stop with "no such file".

* Recovery records for unfinished saves survive Android cache clearing. Existing records move only after a verified commit, and unreadable records stay intact.

* Finishing a download releases its temporary-file ownership even if deletion fails, so later cleanup can reclaim the abandoned file. Mirror retries keep their active ownership.

* Share sheet actions you exclude by name are matched on the titles TikTok exposes to accessibility. The panel's attachment, layout and draw events recheck late labels and recycled rows, including a reopened dialog (#74).

* CAPTCHA challenges that can't be classified or read stay visible, including on signed-in accounts. Hide CAPTCHA popups is unavailable until a browsing scene is validated, and shown decisions still appear in diagnostics.

* Hide the music line now hides the track name and its "Contains:" song credit on feed and opened videos (#68). The music disc still has its own switch.

* The README's install steps and TikTok badge list all three supported builds, and it explains which patch-time removals need a new APK to undo. The settings tour uses the current Share page, without the removed friend-send confirmation.
* Video quality and Remove sound no longer intercept photo posts that also carry a video model (#71). Download original photos keeps control of still-image saves, and selected live-photo motion clips keep TikTok's native route.
* Download video on a photo post now queues original stills before TikTok starts video conversion. Missing originals produce an error, and even one or two images show a file count and Cancel. Live Photo video choices retain their native route (#71).

* The LIVE feed you open with the LIVE button can be filtered now (#57). Feed filter has a LIVE feed section that hides gaming, Shop and sponsored LIVEs, verified creators, categories you name, and rooms outside a viewer or follower range. Blocked creators, Creators hidden on this phone and Blocked caption words carry over (words are matched against each LIVE's title), and Creator exceptions lets chosen creators past the gaming, verified, category and count rules, though never past a block, a blocked word, Shop or sponsored. The first room comes with the LIVE button itself, so the rules start with the one after it. When they hide every room on five pages in a row, one room gets through, because a page with nothing on it makes TikTok ask for the next one about once a second. TikTok's LIVE feed doesn't say when a stream started or when an account was made, so there's no rule for either. The diagnostic report's LIVE FEED section counts pages, rooms and what each rule hid.
* A double tap, long press or left swipe set to open comments opens the comments of the video on screen (#63). Right after a swipe it could open the comments of the video before or after it, show that video's "restricted comments" message, or say comments weren't available. It went by the video the player was naming, and the player names a new video only once it starts playing. When what's on screen has no comment button of its own, you get the "not available" message rather than another video's comments.
* The other long press choices go by the video on screen too (#63). Copy the video link, Copy the sound link, Save the original sound and Find the sound on YouTube Music took the video before right after a swipe, so a link copied then was that video's. When what's on screen has no comment button of its own, like a LIVE, they say there's nothing there for them instead. Seek from the edges no longer moves the video before either, and if the new one hasn't started playing yet it says nothing is playing. In a video opened from a profile, a comments gesture never reaches the feed behind it.
* Hide the status bar now also keeps it away on videos you open from a profile, a hashtag, a sound or search (#50). It used to stop at the main feed, so the clock and status icons stayed over those videos.
* A new switch on the Feed screen page, Hide the comment bar on opened videos, takes the Add comment bar off videos you open from a profile, a hashtag, a sound or search, and the video grows into the room it held (#50). TikTok's Clear display hides that bar but leaves a black strip where it was. The comment button on the right still opens comments. It's off by default.
* A new switch on the Privacy page, Stop TikTok's benchmark runs, keeps TikTok's phone benchmark from starting (#64). TikTok's servers sometimes ask it to time the phone, and it does that in a background process of its own that held about 194 MB on one phone. The switch turns that process's service off, so it can't start. A run that's already going ends when TikTok restarts, and turning the switch off or pausing Hushfeed hands the service back. Turn it off before you patch TikTok again without that patch, or the benchmark stays off until TikTok is reinstalled. It comes with the Resource and battery governor patch and is off by default.
* New patch, Hide profile shortcuts, takes the shortcuts you pick off the row under a profile's bio, like TikTok Studio or Your orders (#49). TikTok's server decides what goes in that row, so Hushfeed settings > App > Hide profile shortcuts lists the ones TikTok has sent to your phone once you've opened your profile, and the row beside it takes names you type. A change shows once TikTok restarts. Hide all of them and the row goes away with no gap left behind. Nothing is hidden until you pick something.
* Hushfeed works in a second copy of TikTok made with Morphe's Clone app patch (#59). That patch gives the copy a new package name and renames TikTok's own resources to match, so the share sheet tools couldn't find their views, and neither could hiding video overlays, the captions settings, the comment tools or the author line. They now look views up under whatever name the app runs as. Logging in to a cloned TikTok was refused on the first try in testing, so the copy may only be usable logged out.
* Remove unused language packs keeps every language now unless you list the ones you want in Languages to keep (#67). It used to keep only English out of the box, so picking every patch in Manager left TikTok in English for everyone else. To keep removing them, set Languages to keep to your codes, such as en or en, tr. If your TikTok lost its language this way, patch it again with this patch off (or with your language listed) and install it over the one you have. You stay signed in.
* In Feed tabs, the Explore option is called Explore or Community now (#62). Some accounts see that tab as Community, and unticking Explore hid it with nothing in the list saying so.

* Hushfeed now needs Morphe Manager 1.33.0 or newer, because it's built against Morphe patcher 1.15.0. Older Managers say the bundle needs a Manager update. In a test with memory held near what Manager gets on a phone (768 MB), patcher 1.14.1 ran out of memory while saving patched TikTok 47.1.4, and 1.15.0 finished.

## 0.66.0 (2026-10-01)

* Hushfeed's settings now come in Italian (#61) and Russian (#60). Both are first passes, and corrections from Italian and Russian speakers are very welcome. Russian counts use all three of the language's forms, so 2, 5 and 21 results each read the way Russian says them.
* New patch, Change app name, puts a name you choose under the app's icon and in Android's app list, so a patched TikTok is easy to tell from another one (#59). Type the name in the patch's options in Morphe Manager. It's off by default, inside the app everything still says TikTok, and like Hide Play Store update offer it has the manager decode TikTok's resources, which takes more memory.
* Fit the video to the screen fits a video again when the space around it changes size (#29). A Pixel 9 showed a video fitted to about two thirds of the screen's height with bars on every side: the fit had been worked out against a space TikTok then laid out bigger, and nothing fitted the video again. The diagnostic report also has a VIDEO FIT section with the last few fits and the sizes each was worked out from, so a report taken when it happens shows where a wrong size came from.
* A phone set to English first and another language second shows Hushfeed's settings in English, as TikTok does, instead of in the second language. Counts also follow the rules of the language the settings are shown in. A phone whose language has no table yet showed "1 results", and one set to Japanese and then Russian showed "1 результатов".
* In Brazilian Portuguese a count of zero read as one, "1 resultado" for no results at all, because Portuguese counts 0 together with 1 and that form is written for exactly one. A count other than 1 now always shows its own number. A language whose one form covers more counts, like Russian's 21 and 31, gets a row of its own for them.
* The diagnostic report has a FEED MUTE section, so a report of a feed with no sound can tell Hushfeed's mute apart from everything else (#58). It shows whether Mute feed videos and its button on the feed are on, how many feed players it has muted since TikTok started, and how many audio focus requests it has turned down. When Hushfeed is paused it says so, since the feed then plays with its sound.
* The share sheet no longer shows "Tap again to send" on a friend you never touched (#58). That message came from the Confirm before sending to a friend switch, which was hooked to the code TikTok runs when a friend's picture scrolls into view, not to a tap, so it could ring a friend as the sheet opened and it never held back a real tap. On every TikTok version Hushfeed supports, tapping a friend only picks them and nothing goes out until you press Send, so the switch is gone rather than moved.
* You can add apps of your own to the share sheet's Share via row. Pick them under Hushfeed settings > Share sheet > Add apps to Share via, from every installed app that takes a shared link. Each one shows up just before More with its own icon and gets the same link the other apps get, so Sanitize sharing links cleans it too. An app TikTok already shows is left alone, and one you've since uninstalled drops out of the row until it's back.
* New patch, Look like the store app, for a follow or a like that undoes itself on a refresh on a patched build (#55). A patched TikTok is re-signed with the patcher's key and installed by Morphe Manager, and TikTok reports both about itself: its signature hash and its installer. This answers those reports the way the Play Store app would, so TikTok's signature hash carries TikTok's own certificate and its installer reads as the Play Store. TikTok can also read the APK on disk from native code, which no patch reaches, so this may not be enough on its own. It's off by default, under Hushfeed settings > Privacy, and needs a restart to take effect.
* New patch, Keep a streak going, sends one message a day to someone you pick, at a time you pick, so your message streak with them doesn't lapse on a day you don't open TikTok. Set it up under Hushfeed settings > Inbox > Streak: their username, the time and the message, which is a 🔥 unless you change it. It goes out through TikTok's own notification reply, and TikTok doesn't have to be open. When it can't send, it tries again every 15 minutes, up to three more times, and a message that still didn't go out that day is sent if you open TikTok later the same day. Send it now sends today's right away, and the line under the switch says when the last one went and when the next one goes. Turning it on, or picking someone new, after today's time has passed starts it tomorrow, and nobody gets two messages in one day, even if you switch away from them and back. It only sends from the account you set it up on. The diagnostic report gets a section on how the last try went, without naming who it's for. The patch is off by default, and it adds the exact alarm and start at boot permissions the daily alarm needs.
* New switch on the Screen time page, Let the last video finish. When the budget runs out, the video on screen plays to its end before the hold covers the feed, and the feed won't swipe to another video until then. A budget of five videos used to put the hold over the fifth, so you got four. Only the feed's swipe stops. It waits three minutes at most and it's off by default.
* Hushfeed supports TikTok 47.1.4 as well as 47.0.3 and 47.1.3 (#56), and 47.0.3 stays supported. Every patch applies to each of the three. The trimming patches know 47.1.4's rebuilt libraries and language packs, and Block P2P video relay has nothing to remove from 47.1.4's split bundle, which leaves those libraries out, so it says so instead of refusing the bundle.
* A new switch on the Feed screen page, Hide effect and template tags, takes the "Try effect", template, CapCut and AI style tags off the strip above a video's description (#51). Place, film and drama tags stay, and Diagnostics counts the tags it took away. The "Contains:" song credit belongs to the music line, which Hide the music line already hides.
* Patching takes less time (#54). The privacy patches, Ghost mode and Allow screenshots each read every call in TikTok to find the few they change, and a dozen patches searched the whole app for code they could have looked up by class. Now they look only where it can be. On a desktop the patch step for all 98 patches dropped from about 240 seconds to 140, and at a phone-like 768 MB memory limit from about 280 to 180. The patched app comes out byte for byte the same. On a Galaxy S22 in Morphe Manager at 640 MB, the recommended patches plus AMOLED dark theme went from about 8 3/4 minutes to 6 1/2.
* New patch, Keep playing in the background, keeps TikTok's own background play on whatever its server says (#52). The video you're watching keeps going after you leave TikTok or turn the screen off, and TikTok's media notification pauses and resumes it. It also covers photo posts and the videos on your own profile, private ones included, which TikTok leaves out. A feed video stops at its end, since TikTok doesn't loop or move on in the feed while it's in the background, and another app's sound still pauses it. TikTok's own background play switch in the long-press menu stays on while this is on. It's off by default. The switch is under Hushfeed settings > Playback, and TikTok needs a restart after you change it. Feature Gate Lab shows the switch deciding TikTok's background play value. Mute feed videos now stays muted when the notification resumes a video in the background.
* Stop on-device AI profiling does something again. Both of the places it looked for had gone from all three supported TikTok builds, so it applied without changing anything, and it searched all of TikTok for them on every patch. It now keeps TikTok's Pitaya plugin from starting. Pitaya's native engine doesn't load, and TikTok no longer hands it a copy of every analytics event it logs. TikTok carries on the way it does when the plugin isn't installed, and patching fails if a TikTok update moves any of this.

## 0.65.0 (2026-09-29)

* The Screen time page shows Start today over's result straight away, and a page left open while the day starts over shows what the new day changed. Both used to keep the old numbers and switches until you left the page and opened it again.
* Resource and battery governor's description, and the Block motion sensors switch it adds to Hushfeed's settings, no longer claim a battery saving that was never measured. They say which sensors it stops TikTok listening to.
* The README and the patch descriptions in Morphe Manager now give measured numbers for the optional trimming patches instead of adjectives: the storage each one saves, and what they did to memory use on a Galaxy S22 (alone or all together, nothing beyond the run-to-run spread, apart from about 13 MB less loaded code with all of them on).
* AMOLED dark theme's description and the README no longer say it needs a 768 MB memory limit to patch. Measured on two phones, it still finishes at 640 MB, just slower, so 768 MB or more is now advice rather than a requirement.
* The keyboard no longer rewrites an app's package name in Send links to another app, or a host in Share links through another host. A keyboard like SwiftKey used to capitalize it and add a space after every dot, so com.dv.adm came out as "Com. Dv. Adm" and the field refused it. The fields for handles, country and language codes, sound ids, filename templates and speeds get the same plain keyboard.
* A list or text setting saved right as you left the settings screen could keep its old value until TikTok restarted, even though the row and the saved file both already showed the new one. Closing a dialog is its own step after the tap on OK, and leaving the screen a beat too soon used to skip past it.
* When TikTok closes in the middle of a save, the next time you open it a banner says which saves didn't finish, or might not have, and how many of their files are missing. Files that already reached your gallery count as saved, and nothing restarts on its own, so save it again if you still want it. If another message covers the banner before its time is up, it comes back the next time you open TikTok. The start-up cleanup of half-written files from a day or more ago also runs now. It was meant to run every time TikTok started but never did.
* A save's progress row sitting on one of TikTok's pop-up sheets could close TikTok when the save ended or a second row came up. It stays where the sheet puts it now.
* With `{creator}/` at the start of the file name, the sound saved beside a video or a story now goes into that creator's folder with it. It went to the download folder one level up, so the two split apart. On Android 10 and newer it goes to the matching creator folder under Music.
* Every save says it's been taken the moment you ask, sounds, profile pictures, stickers and a live photo's clip included. Hushfeed runs three saves at once and lines up the rest, and a save in line used to show nothing until it started. Now a save with a progress row shows it straight away as waiting, with Cancel to take it out of line, and one without a row says how many saves are ahead of it. Past three rows, a single line counts the rest, with a Cancel that takes the last save in line out of it. Asking again for something already in line says whether it's still waiting or already saving, where it used to do nothing.
* On Android 10 and older, tapping the block button over a video, Unblock on its banner or Save media on a sticker no longer closes TikTok. Each of them marked itself busy in a way those Android versions refuse.
* Diagnostics can record a screen's layout for a "please hide this" report. Tap Record a screen's layout, go to the screen, and twenty seconds later the next exported report carries how that screen and any sheet over it are built, without any of its text.
* The block control, the mute button and Hushfeed's other buttons over the video now show on a video opened from a creator's profile, a hashtag or a sound, and come back to the feed with you. They stayed on the feed behind that screen, where nobody could see them. Mute feed videos mutes those videos too, so the button means what it says there.
* The budget label and the fade before the hold go as soon as you switch to Profile, Inbox or another tab. Only the playing video moved them, so they could stay over those tabs, the fade nearly black. The fade also stops above the tab row now.
* When the time budget runs out partway through a long video, the notice and the hold come right then. They waited for the next video, so a long or looping one could play well past the budget. Lowering the budget below what you've already watched today brings them on the same video too.
* New row under Downloads, Forget saved videos. It empties the record behind the already-saved check, keeps the files and your settings, and offers Undo while its notice is up. A save that was already running when you forgot doesn't add itself back.
* Mute feed videos leaves another app's music playing in two more cases. Turning mute on from the settings page now gives the sound back when you return to the feed, and turning the sound back on while a video is paused makes the feed ask for it when it plays again, rather than playing over the other app. The mute button also stays off stories and LIVE replays, which keep their sound.
* Blocking a commenter from the comments is remembered for the account that did it. After switching accounts, someone the first account blocked showed as blocked for the second, and the first tap there sent an unblock. A tap on the row while the banner's Undo is still working no longer sends a second unblock.
* Hushfeed now needs Morphe Manager 1.32.0 or newer, because it's built against Morphe patcher 1.14.1. Older Managers say the bundle needs a Manager update. The new patcher writes Hushfeed's changes into TikTok's own resource table instead of rebuilding it, so everything the patches don't touch stays exactly as TikTok shipped it. The old one dropped the quote marks around about 70 translated phrases in TikTok's effect tools and widened the type of five attributes. Patched code is the same with either patcher on both supported TikTok builds.
* Press and hold the Home tab to open Hushfeed's settings (#45), rather than going through Profile, the menu and TikTok's own settings. A tap on Home works as before. It comes with Feed tab navigation and has its own switch under Feed tabs.
* Settings say more exactly what's going on. A Reset or Undo that fails names itself instead of reporting a failed restore, and Reset no longer leaves Calm feed offering to bring back the setup from before it. The YTDLnis rows say to put its package name in Send links to another app, which is a text field, not a switch. The store region row names Override SIM details when that's the switch that's off. Start the day at takes 06:00 or 0600, which it used to read as 23:00. A long restore result now stays on screen long enough to read. Two playback rows moved out from under Auto-advance, where they didn't belong, and the Feature Gate Lab says when Undo stops covering a preset.
* Saves now connect only to the server address Hushfeed checked. It used to check that a download's host was a public address and then let the phone look the name up again as it connected, so a name that switched to a local address in between could still have been reached. Each download now goes straight to a checked address over HTTPS, and the certificate is still checked against the original name. Checked on a phone with a video, a photo, subtitles and an animated sticker.
* Mute feed videos works on TikTok 47.1.3 now, and on 47.0.3 it silences photo posts with a sound too. TikTok gets the next videos ready before you reach them and starts most of them by a route the mute never heard, so it never knew which videos were the feed's. It follows the feed's own list now, and a video is already silent when you swipe to it. It stays silent when you come back after watching the same video from a DM, and after scrolling a long profile grid or search results. On 47.0.3 ordinary videos went quiet before, but only because TikTok's request for the sound was turned down.
* The README has a troubleshooting entry for unfollowing many accounts at once. TikTok's own Manage view on the Following list does it with checkboxes, and the 10,000 follow limit is TikTok's server rule, which no patch can change.
* The feed filter table in a diagnostic report now has a line for each route that hands the feed one cached video at a time: the cache chain, the video TikTok slips in when playback lags, and the one it delivers when the feed reaches its end. They never had a line, so a report couldn't tell whether they ran.
* In the SIM country preset list, the chosen preset's operator line now sits level with every other row's, at any font size. The mark beside the chosen country made its title taller and pushed that line down, and with large text a long country name wrapped only once it was chosen. Every row now keeps a column for the mark, like Android's own choice lists.
* The README says why a one-photo post saved with TikTok's Download video keeps TikTok's watermark. The server holds no video for such a post, only the photo and its sound, so TikTok renders one on the phone with its logo, the creator's handle and an end card. Download image gives the clean photo.
* Exported diagnostics keep room for the events that matter. Playback quality wrote a line for nearly every video, since gear names and bitrates change each time, and a busy export was almost nothing else. It now writes one line per mode and size ladder.

## 0.64.0 (2026-09-28)

* Hiding buttons in the right column now works on videos opened from a creator's profile, a hashtag or a sound too (#47). Those play in a screen of their own, which the hides never reached, so only the feed lost its Like, Save or Share button.
* Hide TikTok Shop also hides a LIVE that is selling while it streams (#46). Only Hide LIVE videos took those away before, and that hides every LIVE.
* Tapping Pause Hushfeed in the settings search no longer closes TikTok. It opens the main settings page with that row picked out.
* The settings search finds rows that stay greyed out until another switch is on, such as Auto-advance session limit. Their page says which switch that is, where the search used to say nothing matched.
* Default playback speed, Subtitle language, the delay before controls hide and the edge press step grey out while the switch that uses them is off, and say which switch that is. A greyed choice puts that note on its own line under its value.
* Undo last restore or reset keeps whatever it replaces, so pressing it a second time brings back the changes you made after the restore. A restore that also wrote Feature Gate Lab rules retires the Lab's own Undo, which would have taken those rules back.
* A restore that kept one of your download folders is no longer undone at the next start when TikTok closed before it finished tidying up.
* The daily budget's countdown keeps running after you come back from messages, a creator's video or Hushfeed's settings, and Wait for a tap after a return only stops the feed when you actually left TikTok. A hold that ended while TikTok was in the background takes its panel down when you come back.
* With the feed muted, opening the comments or coming back to TikTok no longer pauses the music another app is playing.
* Clear all on the Inbox's suggested accounts works on TikTok 47.1.3. It found nothing to press there.
* A story saved with its sound is no longer reported as failed when only the sound ran out of space or time, so a retry doesn't make a second copy.
* The already-saved choice opens on the screen you're looking at, a video opened from a profile or search included. It used to open behind it, where nobody could see it, and hold the save until you went back to the feed.
* With Remove watermark off, Automatic saves keep TikTok's watermark even when Hushfeed makes the save for its details, progress row or saved-video check.
* With only Show download progress on, a video Hushfeed can't fetch as one file goes to TikTok's own save instead of being refused. A save that fails no longer announces "Stopping after this file".
* Only these caption languages reads three-letter codes such as eng or spa as their two-letter forms. Before, eng matched nothing and hid every English video it was meant to keep.
* A clip shorter than a second can now count as seen. It never played to the one-second mark, so it kept coming back.
* The like and follow confirmations let a tap through when TikTok hasn't said which video is playing, as on some photo posts. The button did nothing at all there.
* The Feature Gate Lab says why a change was refused, for example that none of the chosen gates had an override to reset, and shows its rule limit, instead of asking you to try again. A reviewed preset waits until the whole gate list has loaded rather than refusing as not matching.
* In the Feature Gate Lab the list ends above the selection bar at any text size, and the bar drops its hint line at large text. Switch Access, Voice Access and TalkBack's actions menu can open and select gates.
* Diagnostic reports leave out network addresses, your phone's own IPv6 address among them, TikTok's US and EU server names, and the video ids in saved file names. With SIM spoofing on, debug logging no longer records your real carrier and country.

## 0.63.0 (2026-09-27)

Includes the changes developed in 0.62.0, which wasn't published as a separate bundle.

* Diagnostic messages remove quoted credentials, headers and account identifiers before reaching system logs, the in-memory buffer or crash files. Long inputs and exception chains are bounded, and a long dotted hostname no longer overflows the redactor's stack.
* Opening links in an external browser preserves ordinary sites' `target` parameters. Only TikTok's known link-safety routes unwrap that parameter. Lookalike characters in a hostname no longer pass that check.
* Ghost mode shows whether this process has seen a reporting call and warns when a story-reporting check fails. Clearing diagnostics or toggling the switch doesn't erase that warning. A diagnostics row sits beside the switch. Blocking a local call still doesn't verify TikTok's viewer list (#39).
* Delayed budget changes survive a failed save and can be retried. Tightening a limit saves the new value and cancels its scheduled change together. A restore saves the delayed changes with the rest of its settings, and recovery restores both. A failed edit keeps its dialog open instead of claiming it was scheduled.
* A settings transaction that throws puts every live value back. A queued screen-time reminder also checks that its original screen is still active and the feature is still on before leaving TikTok.
* Failed settings and Lab exports remove the file created by the picker. If the provider refuses cleanup, the message points to the folder you chose. Backup actions stay disabled while a write is running, including after the settings page is recreated.
* Structured Lab edits keep their draft after a failed save. Discard returns to the last successful save, newer edits survive an older save finishing, and untouched null fields keep their original values. Reset refreshes the fields to the value it restored.
* Multi-file saves stop on a storage refusal or deadline instead of trying another mirror or counting the last file as an ordinary skip. Counted audio saves preserve the same reason.
* Sticker saves check free space in their destination before writing and again while PNG, GIF and video output grows. Running out of space removes the unfinished output and keeps an older saved file intact.
* Share-action and button checklists keep your choices open when a save fails. Apply saves the whole selection together, and you can retry without choosing everything again.
* Clear seen videos waits for storage before announcing success. Failed clears keep the record and earlier Undo, and completion from a previous account can't offer recovery on the current account.
* Undo and Unblock controls respect Android's requested time to act. The Calm feed preset keeps its heading and action visible at larger text sizes in both themes.
* New release receipts check the source commit and clean source snapshots embedded during the build. A dirty build stays ineligible after its files are restored, even with a matching timestamp. Ignored source files also make it ineligible. Equivalent checkout line endings keep the same metadata. Builds whose before-and-after source bytes differ stay ineligible. Previously published receipts are accepted only when their exact recorded bytes and bundle identity match the verified archive.

## 0.62.0 (2026-09-27)

Source changes included in the v0.63.0 release.

* Installation instructions name the current published bundle and distinguish it from the 98-patch source build. Removed the inherited donation button and corrected the Android verification advice.

* Show download progress adds a bar for a single video save, including Automatic quality (#27). Known-size video transfers show a percentage; preparation and unknown-size transfers keep a busy indicator. It starts off and announces the start once to a screen reader.

* Downloads can save a TXT file with the video's caption and source details. An optional saved-video check offers Open or Save again before making another copy, even when the post no longer supplies a download link. Start a video filename template with `{creator}/` for a folder per creator. The switches start off and existing templates keep their current folders.

* The Feature Gate Lab leaves more room for gates on small screens (#42). Its title fits in the toolbar, the warning opens from the icon beside Apply overrides, and tabs can scroll sideways at larger text sizes. Search and the override switch stay on screen.

* The Feature Gate Lab now has Reviewed presets in its menu. The first restores See translation on 47.1.3 by setting both required gates together. You can review the values before applying and undo the whole change. A preset for another TikTok version won't apply.

* New patch, Mute feed videos. It adds a movable button beside the block control, and a switch under Playback, that play the feed without sound while the phone's volume stays where it is. Music from another app keeps playing while the feed is muted, since TikTok no longer takes the audio over for it. DMs, stories and LIVE keep their sound, and the button says Muted or Sound on to a screen reader.
* With a playback quality set, a video's quality list is read once instead of on every switch. TikTok asks for it through two getters and reads the next video's list in between, and Hushfeed kept only the last one, so each switch parsed the whole list again. It keeps the last four now.
* New switch under Feed screen, Hide the status bar in LIVE rooms (#38). A LIVE then fills the screen up to the top edge, camera cutout included, and TikTok's buttons at the top move up into the space the bar left. The status bar comes back as soon as you leave the LIVE or switch apps. Hide the status bar never reached LIVE rooms, since TikTok opens them as a separate screen. It's part of Hide video overlays.
* New row in Feed filter, Only these caption languages. List the languages you understand, like en, es, and a video whose original caption is in another language is hidden. It goes by the caption TikTok marks as the original, so a video with no caption, only translated captions, or a tag that isn't a language always stays. It takes effect without a restart, leaves profile pages alone and counts what it hides in the diagnostic report. The section it sits in is now called Words, countries and languages.
* Restoring a settings backup no longer takes a download folder that can't hold what it's for. A backup from before the three download folders were split names one folder for everything, and a Pictures folder there used to become the video and sticker folder too, while those saves quietly went to DCIM/TikTok. Now that folder keeps what you had, and the restore says so in its banner. Undo still puts every folder back as it was.
* A number setting greyed out by another switch shows "Turn on ... first." on a line of its own. It used to run straight on from the current value, as in "Current: Off Turn on Auto-advance videos first."
* Plainer words in the Feature Gate Lab and the number editors. A gate's source line says whether TikTok declares it and whether it has a current value, where it used to say "generated registry" and "current cache". Player config is now Video player settings and Save JSON is Save report. An empty number field shows the range it takes, and an empty maximum in a range reads No limit.
* The block symbol Block from comment puts beside a comment's heart is easier to hit. It was about 40 by 24 dp, and a tap now counts anywhere in a 48 dp square around it where the row has blank space. A tap meant for the heart, the comment text or the next comment still goes there, and Easier comment likes keeps working beside it. How far it reaches depends on the row: on a Galaxy S22 it's about 45 by 35 dp, because the comment text sits right above it.
* Ghost mode also holds back the play report TikTok sends when a story plays (#39). Every story view went out twice: once as a story view, which Ghost mode already blocked, and once as an ordinary play count carrying the story's id, which it didn't, and a second account could still see you in its viewer list. Feed videos still send their play reports as before. This hasn't been checked with two accounts yet, so the diagnostic report now has a "story play stats" line saying whether the report was held back.
* Hide videos you have already seen has a new row, Count a video as seen after. Set a percent and a video only counts once you've watched that much of it, so five seconds of a ten-minute video no longer hides it at 50%. Zero, the default, keeps the old rule of a few seconds. A video TikTok gives no length for still counts after two seconds, and a short clip never needs its last second.
* The settings search and the Feature Gate Lab search match text the same way now: case, accents and punctuation don't matter in either, so "pre roll" finds "Pre-roll".
* Saving, restoring, resetting and undoing settings, and the Calm feed preset, tell you how it went in a banner at the bottom of the settings window instead of toasts that vanish. A restore that left some settings alone says so in the same banner, and a change that needs a restart has a Restart now button.
* On a phone whose blocked creators, hidden creators, creator exceptions or blocked caption words list grew past the limits added on 2026-09-14, restoring a backup, resetting settings and undoing now work again. Before, all three failed with the generic try-again message. Saving a backup names the list that's too long instead of writing a file no restore would accept.
* The Feature Gate Lab works from the TikTok build you have installed. It shows that build's own gate list and names it in exports and backups. When TikTok updates, it keeps the overrides whose gates didn't change, turns the rest off and tells you how many. Before, it treated 47.1.3 as 47.0.3 and carried every override across unchecked.
* The Lab's "first caller" and its SettingsManager observations name the right code again. Reads without a default had stopped being recorded after the first read with one.
* The diagnostic report has a LIVE BUTTON section that says what decided the LIVE button in the feed's corner each time: the Hide the LIVE button switch, TikTok hiding it because LIVE has a bottom or top tab, or Hushfeed keeping it because that tab was taken off (#28).
* New patch, Stay on the video in full screen. When a video ends in TikTok's full-screen viewer, you stay on that video instead of being moved to the next one, and the next-video countdown doesn't show. Turn it on in Hushfeed settings > Playback. Swiping still moves on. The viewer has an auto-next of its own, which Auto-advance and Stop video looping never reached.
* People and apps hidden from the share sheet one per line are hidden from its contact row too. That row only split the list on commas, while the rest of the sheet also split it on line breaks.
* Share sheet tools looks through TikTok's screens once per layout pass instead of four times. It runs on every layout of the main screen, share sheet open or not.
* The block symbol that stands in for the thumbs down on comments is drawn in the same grey as the comment's name and time, so it shows on TikTok's dark comment sheet. It used to take its colour from the phone's theme, which TikTok's own dark mode doesn't follow, and came out almost black on black.
* Hide videos you have already seen keeps a separate record for each TikTok account on the phone. Before, a second account inherited everything the first one had watched, and could have seen that list. Clear seen videos now names the account it forgets for. The record from before this update doesn't say whose it was, so it hides nothing until you add it to an account with the new Add older seen videos to this account row, which shows up while there's anything to add.
* Saves refuse a download address in any block the internet's registry sets aside for testing, documentation, benchmarking or network equipment, not just private and local ones. TikTok's servers never use those, so a link that points there is not a TikTok file. On a mobile network that only has IPv6, saves from IPv4-only servers keep working.
* Your own profile shows your newest posts again (#35). TikTok loads a profile's posts in the same kind of list as the feed, so the feed rules reached profile grids too. With Filter location-tagged videos on, recent posts with a place tag were taken off your own grid and only older ones were left. Your own posts now stay wherever TikTok shows them.
* A profile you open keeps all of its videos. Minimum views, likes and the other count limits, Hide seen videos and the rest of the feed rules used to hide posts there as well, so a small creator's page could look nearly empty. Profiles, their favorites and their reposts now lose only ads, the same as the rest of the profile page.
* The camera and microphone indicator stays up for as long as TikTok records. Before, the orange diamond only flashed at the start of a story recording, because TikTok records a story's sound in its own native code, which the patch never saw. On Android 11 and newer the mark now also reads what Android itself reports for TikTok's camera and microphone, the same thing the status bar's privacy dots show. On older Android it works as before.
* On a TikTok version where a patch's hook can't be written the way the patch asks, that patch now stops with a message naming the method, instead of applying and then doing nothing. Morphe's patcher could leave a hook call out without a word when a method has more than 16 registers. It never happened on 47.0.3 or 47.1.3, and now it can't happen silently on a later version either.
* Save story works again when you press and hold a story. It looked up TikTok's story player by names from TikTok 46.2.3, and neither 47.0.3 nor 47.1.3 has them, so holding a story showed "Open the story again and try once more" and saved nothing. It finds the story by TikTok's own class names now, which don't change between versions.

## 0.61.0 (2026-09-26)

A large release. Hushfeed supports TikTok 47.1.3 as well as 47.0.3 now, and it carries every fix made since 0.60.0. Copy comments without username works from the comment menu again, folding a foldable no longer jumps to another video, and sticker saves read TikTok's own sticker data. The settings screens also had a long polish pass.

* Save media on a sticker's sheet lightens while you hold it, like TikTok's own Share and Save next to it. It used to be the one button there that showed no press.
* Save media on a comment sticker reads the sticker from TikTok's own sticker data now, which keeps its names from one version to the next. It used to look first for a field and a class that neither 47.0.3 nor 47.1.3 has, and only reached the sticker through its last fallback. It saves the picture the sheet shows, and if a later TikTok renames that data, Hook status says so.
* Hushfeed supports TikTok 47.1.3 as well as 47.0.3 (#33). Every patch applies to both, and Morphe Manager lists both versions. 47.1.3 renamed 42 of the screen parts Hushfeed finds by name, so each one is looked up by the name the running build gives it. The feed filter reads 47.1.3's rearranged cold-start cache, AMOLED dark theme knows its gray palette, the corner LIVE button check reads its LIVE mode where 47.1.3 moved it, and the four resource optimizers and the language purger accept its reviewed files, from the universal APK and from APKMirror's split bundle. On the S22 running 47.1.3, the feed, comments, inbox, share sheet, captions and the dark theme were checked.
* The Feature Gate Lab names its export file in UTC like every other Hushfeed export, so they sort together.
* A like, comment or share count range restored with spaces around its numbers is read as that range instead of being reset to any.
* A CAPTCHA check whose type TikTok sends as a number is named by its scene now, not by the word scene.
* Region spoof no longer works out the country, locale and timezone again on every call, and TikTok asks for them constantly. Share sheet tools, the comment tools, search card filtering, Fit the video to the screen and the Feature Gate Lab look up what they need once instead of on every screen update, and the block button's overlay no longer keeps a closed screen in memory.
* A blocked-creator pattern that could stall the feed is refused when you type it and skipped, with one note, when it comes in with a backup or from an older list. That covers back-references, a repeat inside a repeated group, and patterns stacked with open-ended repeats. The time limit that was meant to catch these never actually ran on a phone.
* Rarely, the block, Not interested and sound buttons stayed off for a whole video when it started playing at the moment the feed loaded it. That no longer happens.
* A restored backup that had a number out of range, like an edge seek of 90 seconds where 60 is the most, is no longer undone at the next start as if the restore had been interrupted.
* A day locked by the daily budget stays locked when TikTok restarts after the phone's timezone moved forward. Before, swiping TikTok away after the change handed the rest of the day back.
* A settings search that finds nothing now says that switches from patches you didn't tick in Morphe Manager aren't listed. Fill the screen with the video is one of them, since it comes with Fit the video to the screen, which is off by default.
* Camera and microphone indicator draws a green square for the camera and an orange diamond for the microphone, so telling them apart doesn't depend on seeing green and orange. The text on Hushfeed's banners over a video is easier to read against a bright frame or TikTok's light comment sheet.
* In settings, the back arrow is announced as a button, and the search box's clear button, the Lab's switch rows and its Technical details heading show when they're pressed or focused. A chosen SIM preset no longer looks like the row that has focus. When a budget change or Pause is refused, the reason stays on screen, under the number you typed or in the settings banner, instead of a toast that was gone before the time in it could be read.
* Settings text reads more naturally, with contractions throughout, one way of asking you to restart TikTok and one of saying to try again in a moment. Number rows show their range the way they show the value, as in "0 to 86,400 seconds". The Feature Gate Lab says On or off where its filter said Boolean, tells you what to fix in a bad value or bad JSON, uses a real ellipsis while it loads, and its menu has a title and a Cancel.
* The settings home's status mark is a rounded square now, on the same corner scale as the cards and icon tiles, and the three quick routes no longer sit on the search card's edge. The Feature Gate Lab's icon buttons show where keyboard or d-pad focus is, which the round ripple they had never did.
* The page that opens when settings can't load now has a proper title, and Retry is drawn as the way forward instead of a second plain row next to Back. Choice dialogs line their marks up under the title and show Cancel in the dialog's own language. What's new offers Got it and Later and has an icon of its own. When Undo or Restart now fails, the message says which one failed, where it used to talk about undoing a clear either way.
* A What's new row sits at the top of Hushfeed's settings after an update. It opens the changelog for the version you're on, and for any releases you skipped since you last dismissed it. Later keeps the row for another look, and Got it takes it away until the next release.
* Hide Play Store update offer is a new optional patch. On the S22, Play changed from Update to Open while Morphe Manager kept showing TikTok 47.0.3. Android won't install a lower-code APK over this one, so leave the patch off if you expect to switch back without removing the app.
* The settings home has pink section icons, quieter group labels and a warmer active card in dark mode. Search now has its own framed field and a separate results card. Section pages keep pink headings and larger row titles.
* Repost diagnostics writes the request, TikTok's response status and the next repost-list result into a diagnostic report when logging is on. It keeps the video's ID and any repost note out of the report.
* Taking LIVE off the top feed tabs now keeps the corner LIVE button available, just as taking LIVE off the bottom bar does. Hide the LIVE button still works on its own.
* On a foldable with the split comment view, folding or unfolding no longer moves you to another video when Hide seen videos is on. The rebuild for the new width let the filter drop the video you were watching before TikTok could put it back.
* Camera and microphone indicator shows its mark on TikTok's camera screen. Before, the first time the camera opened the mark was drawn on the main screen hidden behind it, so on a phone it rarely showed at all.
* Copy comments without username works from the comment sheet's own menu again. Since TikTok 46.9.3 that menu builds the clipboard text a different way, and the option was only reaching Copy in Favorites. Stickers and emoji in the copied text come through as before.

## 0.60.0 (2026-09-25)

A small release with three fixes. Comments that TikTok dropped without a word now go out, the caption no longer shows over the video when Caption above comments is on, and Allow Duet and Stitch covers creators who limit duets on their whole account.

* Comment send fix, a new patch that's on by default, covers a way TikTok drops a comment without a word. TikTok checks a send against the page opened most recently, and when that page has already lost its screen, the check stops the comment and shows nothing, so the text just stays in the box. The check now gets the comment panel's own screen in that case. The diagnostic export names the page that had none, so a report from a phone where comments still don't post says whether this was the reason.
* With Caption above comments on, the caption over the video goes away, since the whole caption now sits at the top of the comments. It used to show in both places. Hide the caption still hides it on its own.
* Allow Duet and Stitch now answers the creator's account-wide choice as well as the video's own. TikTok checks both, and on the S22 a video that allowed anyone still had no Duet entry because its creator's account allowed only people they follow back. With the switch on, Duet and Stitch both show on those videos now. Whether TikTok's servers accept the upload is still up to them.

## 0.59.0 (2026-09-25)

The biggest release so far, with everything built since 0.58.0 and this week's bug reports. The seek bar that TikTok's experiment took away is back (#16), Watch history works with the browser guard on (#16), the tab names above the feed can go (#32), a video can fill the screen (#29), the corner LIVE button survives a filtered bottom bar (#28), split comment view follows the fold (#26), and the Products block in search has a switch (#21).

* Taking the LIVE tab off the bottom bar no longer takes TikTok's LIVE button off the top of the feed too. TikTok hides that corner button while LIVE has a bottom tab, and it checked its own list of bottom tabs, which still had LIVE after Filter bottom tabs removed it, so LIVE had no way in from the feed (#28). Hide the LIVE button still hides the corner button when you want it gone.
* Fill the screen with the video, a new switch under Playback beside Fit the video to the screen, crops a video until it covers the whole window, for the phones where TikTok leaves a black strip under a 9:16 video (#29). Turning either of the two switches on turns the other off.
* Hide the tab names above the feed, a new switch on the Feed tabs page, takes the Following and For You names off the top of the feed. Swiping between the feeds and the search button stay (#32).
* Show the progress bar now beats the two TikTok experiments that hide the seek bar. One hides it on every video except paid content for whoever the server puts in that group, which left the bar gone from the whole feed but present in the drama player, and it can come and go between restarts (#16). The other hides it on any video the server hasn't marked as draggable. Both ran before Hushfeed's switch was asked.
* Wait a day to loosen the budget, a new switch on the Screen time page, keeps a change that loosens the daily budget until the day starts over, while one that tightens it applies at once. A higher budget or none, a shorter hold, more times to open the feed anyway, another hour for the day to start and the switch itself going off all count as loosening. The row says what it will change to and at what time. Restoring a backup, resetting and Undo follow the same rule, and Start today over and Pause Hushfeed are refused while the switch is on, since each would take the budget off at once. A restore on a locked day now leaves every budget setting as it is, where before it could hand a locked day a looser budget.
* More opens the comments, a new switch under Comments, makes tapping more under a video open its comments with the whole caption as the first row, instead of spreading the caption over the video (upstream #156). A tap on the caption text does the same. The row is TikTok's own, the one its comment list shows when an opener asks for it, so the caption keeps its links and its own more and Hide. Caption above comments, the switch beside it, does the same for the comment button. Photo posts keep TikTok's own page for this, which already puts the caption above the comments, and ads keep TikTok's handling. Both switches are part of Comment tools, which now brings Double-tap controls with it to open the comments. On the S22 more on a video opened its comments with the caption on top in place of TikTok's Tako panel, the comment button did the same with the second switch on, a photo post still opened TikTok's post page, and with the switches off everything was TikTok's again.
* Three new switches under Feed screen > Gestures let a long press on Comment, Share or Favorites play the video at the hold speed, the way it did before TikTok gave those buttons menus of their own (upstream #87). With its switch off a button keeps TikTok's menu, which is the emoji row on Comment, the quick share row on Share and the new collection offer on Favorites. The hold is TikTok's own and shows its speed banner. Letting go doesn't count as a tap, so it doesn't open the comments or save the video. A press TikTok won't hold, because the finger slid off the spot or a second finger landed early on, opens the button's menu as before. The switches need the Long press row on TikTok default and Seek from the edges off, since both take the right side of the screen for themselves, and they grey out otherwise. They're part of the Long-press controls patch. On the S22 a hold on each switched-on button played at 2x with no menu and went back to normal speed on release. A hold on Favorites left the video unsaved, and a tap on Comment still opened the comments. Every menu came back with its switch off, and with edge seeking on.
* Show poll results before voting, a new switch under Comments, draws a creator's comment poll with its bars and percentages before you pick an answer. The counts already come with the comments whether or not you've voted, and TikTok only waits for your vote or the poll's end to draw them. Tapping an answer still votes, and no answer is marked as yours until you do. It's part of the Comment tools patch. On the S22 a poll the test account hadn't voted on arrived with every answer's count and the total, and with the switch on it drew 72, 26 and 2 percent of 276 votes with no answer marked, where TikTok's own row showed only the answers.
* Show TikTok's feed buttons, a new switch on the Feed tabs page, puts TikTok's own play and pause button and its previous and next buttons on the feed. TikTok builds that row into every feed page for people who use a screen reader, and shows it only while one is running. With the switch on it shows for everyone, and a change to the switch shows as soon as you're back on the feed. TikTok's own analytics note the row and each press on it, as they do for screen reader users. TikTok's layout lets each button take focus on a tap, which a screen reader never runs into, so the patch also makes each one act on the first tap instead of the second. Previous on the first video of For You reloads the feed, as it does with TalkBack, unless Keep For You on a pull down is on. On the S22 each button acted on the first tap whichever one was tapped before it, and the row stayed hidden with the switch off.
* Keep a paused video paused, a new switch on the Screen time page, stops TikTok from starting a video you paused when you come back to the app. TikTok plays it again twice as it returns, once as the feed resumes and once as the video's surface is rebuilt, and both plays go through one method, which now turns down a play of that video for three seconds after the return. Your own tap plays it as usual, and so do TikTok's feed buttons and a screen reader's play action. A video you left playing starts again the way it always did, whether you went to the home screen or to another TikTok screen such as your messages. It needs Android 10 or newer, the first version that lets the app read the video before TikTok stops it, and the Block author button patch, which carries the other playback switches too. On the S22 a paused video stayed still after a trip to the home screen, played at a tap, and one left playing picked up again on return. TikTok doesn't draw its play button over the kept video, so it shows as a still frame.
* Open TikTok on, a new choice on the Feed tabs page, picks the tab TikTok starts on when you open it from its icon: For You, Following, Friends, Inbox or Profile. TikTok default leaves the pick to TikTok. A notification or a link still opens where it points, and a TikTok that Android restores goes back to the page it was on. A tab hidden on the same page isn't opened, so TikTok starts where it would have, and neither is Inbox without a signed-in account, since TikTok sends a start there to its login screen. On the S22 a start from the icon opened on Inbox, Profile, Friends, For You and Following in turn, a hidden Friends or Following tab left TikTok's own pick in place, and a start carrying a notification's tab still went to that tab.
* Two new switches on the Feed tabs page keep For You where it is. Keep For You on a Home tap stops a tap on Home, or on the For You tab while For You is showing, from reloading the feed, and Keep For You on a pull down does the same for a pull at the top of the feed. Both are off by default, and the other feeds refresh as before. A kept refresh ends the way TikTok ends one it skips, so the Home icon turns back from its refresh arrow and no spinner hangs. TikTok's own reloads, like the one after you block the creator on screen, still go through. Keep For You on a pull down also covers the Previous action TikTok's accessibility tools offer at the top of the feed. On the S22 a Home tap and a pull each kept the video playing with its switch on and reloaded the feed with it off.
* Confirm feed interactions has three new switches under Feed screen, for a comment's like, a story's like and TikTok's quick repost from the bar under a video. Each is off by default. The first tap arms and a second one within four seconds goes through, the way the Follow and like switches already work, and removing a like stays immediate. A comment's like asks from the heart in the comment list, from a double tap on the comment and from the like on a comment's photo page. A repost from the bar asks whether it comes from the bar's repost button or from the repost guide TikTok shows on the same bar, since both send it at once. On the S22 a comment's heart and a story's heart each armed on the first tap, liked on the second and unliked at once, and with the switch off one tap liked as before. The photo page's like and the quick repost bar didn't turn up for the test account, so those two haven't been seen on a phone yet.
* The diagnostic export now counts the strips TikTok shows above a caption and the banners under a video, by kind, whatever the logging switch says. A kind is TikTok's own key for it, such as a place or an effect, and never what the strip says. Some phones get strips that promote something else, like a Lemon8 link or a "Find ..." search, and a switch that hides them needs those keys, so an export from such a phone now carries them. With diagnostic logging on, a banner kind that first showed up before logging went on used to stay unnamed until TikTok restarted. It's named the next time it shows up now.
* AMOLED dark theme paints the right colors on TikTok 47.0.3. TikTok added a color ahead of its dark palette in 47.0.3, which moved every name in it one along, and the patch kept rewriting the 46.x names. So it turned TikTok's pink-red accent, an orange and two see-through overlays black, and it left four of the five dark grays as they were, among them the one fifty of TikTok's layouts use. Each build now has its own palette, read off that build, and on a build nobody has read yet the patch stops with nothing changed instead of guessing. On the S22 the only colors the rebuilt table changed were those five grays, and TikTok ran in Dark as before.
* Hide mini dramas now takes TikTok's Short Drama block out of search results as well. That's the header with an Explore button, a row of category chips and a strip of dramas that a search for "short drama" opens with. The block isn't one of the results the other search filters read. TikTok streams the Top results in pieces and builds it afterwards as a server-drawn card, so it's now caught where its row is drawn and folded away. On the S22 a search for "short drama" showed the block with the switch off and went straight to the videos with it on. The diagnostic export also names each server-drawn card a search shows, by its template and never by what it says, so a report of another block can say which one it was.
* Disable telemetry now stops the analytics uploads themselves. With the switch on, TikTok's AppLog SDK still sent its queued packs to the log hosts (session starts and ends, and events that reach it past the entry points the switch covers). Its forward worker posted copies of them to a second path and a backup, and the install SDK checked in once a start with the advertising id, carrier, SIM region and time zone in the query. On the S22 that came to 10 requests and 134 KB over 20 videos, about as much as with the switch off. Three walks since the fix sent none. The pack send answers as if the pack had gone out, so the SDK clears its queue and nothing piles up for later. The forward send stops before its post, and the SDK has already dropped those rows by then. The check-in answers success without leaving the phone. The SDK's priority uploader gets the same treatment. It sent nothing on the S22, but a setting it stored earlier could turn it back on. Device registration and the settings fetch aren't touched. With debug on, the network report also writes the path of each request to a log host into the log, so a leftover line in the report can be traced to the SDK behind it.
* The comment keyword filter now reaches comments TikTok shows translated. It judged a comment's text when the page loaded, and a translation landed in that same text afterwards, so a blocked word the original never had could still show up: with batch translation on, 2 of 14 shown comments on the S22 held the blocked word. A translation is now judged as it arrives, before TikTok shows it, and again whenever a translated comment is drawn, and a comment whose translation holds a blocked word collapses out of the list. TikTok's own translations count too, and Comment tools does this on its own, without Translate comments. A collapsed comment comes back as soon as the filter is off. Comments shown in their original language are judged as before, and a voice comment's translated transcript is left alone, like its original one.
* The Bottom tabs to keep row under Feed tabs now says to open the feed once while TikTok hasn't been seen loading a tab yet, and its dialog says the same above the two tabs every install has. The note was written for both tab editors but could never show for this one: Home and Profile are always offered, so the two rows counted as tabs already seen, and the row said All loaded tabs when nothing had loaded. Select every tab waits for a seen tab, as it does for feed tabs.
* The Long press row under Feed screen > Gestures gains Find the sound on YouTube Music. A long press opens YouTube Music's search for the sound's title and artist, the pair TikTok's own sound page shows, so the track can be saved to a playlist there. TikTok used to offer that and took it away. Nothing is sent anywhere else and no account is involved. Without YouTube Music installed, or for a sound with no title, a short toast says so and nothing opens, and so it does for the video's own original sound, which YouTube Music won't have.
* New Creator exceptions row under Feed filter, beside the block lists. Name a few accounts by handle or id and their videos stay when only a preference filter would have hidden them: stories, photo posts, location tags, AI labels, verified accounts, playlists, age, length and the view, like, comment, favorite and share ranges. Ads, blocked creators, words, sounds and countries, paid and Shop content, LIVE, mini dramas, Series and seen videos still hide them. The row names any entry a block list also holds, since that creator stays hidden, and refuses a pattern or a display name before it saves. One that arrives in a settings backup is ignored and named on the row. The list rides along in a settings backup with the other rule lists.
* Hide the Tako bubble now takes the Ask Tako pill off the search results page too, the first tab on every search that the switch had left standing. It isn't one of the served tabs but a view TikTok builds into the strip, so it is hidden by the id name its text keeps once the page is built. The other tabs keep their order, and switching it off brings the pill back after a restart. The served tab list is filtered as well, for a build that ever serves the tab as data, and with diagnostic logging on the export lists the tab keys the strip held.
* A save of three or more files (a post's original photos, a story's photos, a video with its sound and subtitles) now shows a running count in a row above the save banner, with a Cancel that lets the file under way finish and leaves the rest. A file that fails is skipped instead of ending the save, and the result says how many landed, how many were skipped and whether the rest were cancelled, or stopped for lack of space or time. The row is read out once when it appears, once when Cancel is pressed and the result once at the end, not on every file.
* Saving a live photo from a comment now keeps its motion. TikTok's own Save photo hands its downloader the still alone, so the clip never landed (upstream #169). Once TikTok has the comment and the tapped photo in hand, Hushfeed fetches the clip and saves it beside the still as an MP4, with a banner of its own. A plain photo comment saves as before. Needs the Downloads patch. Not yet seen on a phone: no live-photo comment turned up on the test phone, so the clip's own landing there is unverified.
* Remove ads now reaches the cold-start TopView, the full-screen ad TikTok can open with. Its ads never pass through a feed list the filter sees: the feed fetch hands them straight to TikTok's splash service before the list is filtered, which is why an earlier reset of that list at filter time reached nothing. The list is emptied as TikTok reads it, so TikTok's own "nothing to preload" path runs, the one it takes on every start served no ads. The diagnostic export carries a TopViewPreload line saying the route ran, ads or none. The test account is served no TopView, so the empty handoff was checked on a phone and the ad itself gone was not.
* The speed menu's toast now names the speed you picked. Choosing a custom speed such as 2.5x played at 2.5x but the toast said "Playing at 2x speed", because TikTok labels a custom speed with its nearest built-in and only 0.5, 1.5, 2 and 3 have their own. It reads "Playing at 2.5x speed" now, and TikTok's own speeds are unchanged.
* New switch under Screen time, Leave when TikTok says time is up. TikTok's own daily screen-time reminder (the full-screen card once the limit under TikTok's Time and well-being settings is spent) sends the app to the background instead of waiting to be dismissed. Coming straight back within a few minutes leaves the reminder on screen, so the limit and the switch itself stay reachable. (upstream #2)
* Every full patch run on a fixture now checks the rebuilt resource table against TikTok's own, across all twelve of its packages. A resource that no longer resolves, a lost value or style item, a missing file or a reference to nothing fails the run and names the id. That's the kind of failure behind upstream's crash on a layout in TikTok's search package (upstream #84). The report also lists every value the patches changed, which is how the dark theme's wrong palette on 47.0.3 turned up. On all five fixtures, TikTok 46.2.3 to 47.0.3, every patch applies and every one of the 80,632 to 83,292 resources resolves.
* Every runtime view ID Hushfeed uses is now tied to TikTok 47.0.3 code, including share actions, comment dislike controls and caption text. Each one is also told apart from the other ids the same TikTok class or layout loads, by the view it is set on, cast to or handed to, so a build that moves a name to a neighbouring view fails the test instead of passing it. Every lookup in the code is traced back to that table too, whatever helper, loop or constant carries the name, along with the package it resolves under.
* In-app browser privacy guard now protects external websites without breaking Activity center, Watch history, shop checkout or CAPTCHA. Its Privacy switch has clearer wording and still starts off.
* New Pause Hushfeed switch at the top of Hushfeed settings. From the next start TikTok runs as if it weren't patched, which answers "is it Hushfeed?" without turning things off one at a time, and your settings stay put for when you switch it back. Hushfeed also pauses itself after TikTok crashes within a minute of starting three times in a row. If the settings can't be reached at all, an empty file named `hushfeed-safe-mode` in TikTok's folder under Android/data pauses it too.
* New switch on the Feed filter page, Hide TikTok Shop in search, takes the Products block and single product cards out of search results. No account here is shown that block, so if it still turns up for you, a diagnostic export made right after that search now says what kind of card it was. (#21)
* Foldable split comment view now follows the fold while TikTok is open. Unfolding past your width setting refreshes the feed so comments can sit beside the video, and folding back refreshes it again. Before, it only took effect if TikTok was started already unfolded. (#26)
* AMOLED dark theme works on an .apkm again when Morphe Manager merges it. It used to refuse every merged bundle, because rebuilding the desktop CLI's merge made TikTok crash at launch. Manager's merge keeps TikTok's own file paths and loses nothing, so the dark theme now refuses only an APK whose paths clash with the rebuild, which is what the desktop CLI's merge still produces. (#21)
* Hide comment popup ads now stops the brand animation itself. On 47.0.3 it only turned off TikTok's analytics report about the animation, so the animation still played. TikTok's own celebration when you post a video's first comment still plays. It now tells TikTok's own celebrations from a campaign's by where the surprise comes from rather than by what is written on it: a surprise sent with a comment page stays only when the page was fetched for one of TikTok's own scenes, a surprise sent with a comment you posted stays only when it is the first-comment kind, and the replayed first-comment milestone always stays. Before, a campaign's surprise with no trigger word written on it played, and a celebration with one written on it didn't. Comment pages and posting a comment were checked on a phone, where no surprise came either way. The celebrations and the campaign case were checked against TikTok's code, not with a real campaign or a first comment on a video that had none. Tell us if one still plays for you, or if a celebration stops.
* AMOLED dark theme now blackens 47.0.3's sheets and panels too, the comment panel and the share sheet among them, along with menus and pop-ups. They had stayed dark gray, because 47.0.3 paints them from a different color than 46.x did.
* New Swipe-left controls patch. A left swipe on a feed video opens the creator's profile in TikTok, and the new Swipe left row under Feed screen > Gestures can make it do nothing or open the video's comments instead. Only a swipe toward the profile changes. Swiping right still opens TikTok's side panel, a photo post keeps its own swipe between pictures, and where TikTok doesn't page to a profile itself (the Inbox, your own profile) nothing happens. Changes take effect without a restart.
* Video download quality now takes effect on TikTok 47.0.3. Hushfeed looked for the list of qualities under the name older versions used, found nothing there, and every chosen quality fell back to TikTok's own save. A saved video is also never taken from ByteVC2, TikTok's own format that other players can't open, and at the same size H.264 comes before HEVC. When only ByteVC2 is left, TikTok's own save runs as before, and when the size you picked comes only as ByteVC2, TikTok's own watermark-free file is saved if it says it's closer to that size, rather than a smaller copy.
* Save the original photos works on TikTok 47.0.3. A photo post's Download never reached the step Hushfeed took the save from, so TikTok's own save ran and no original was fetched. Now "Download image", a photo saved without asking, and the photos picked in TikTok's selection sheet save the originals under your filename template, numbered by their place in the post. A live photo you chose still comes down as TikTok's video. TikTok's picker for posts with several photos goes through the same step and saves only the ones you pick, but it wasn't tried on a phone yet. One photo now says "Saving one original photo".
* Turning automatic clear display off while it had the controls hidden no longer keeps TikTok's top bar, and its search button, away on the next videos. TikTok brought its other controls back by itself, but Hushfeed still thought they were hidden. The same went for a feed item that comes without a video id after a cleared video, with clear display automatic or remembered.
* Clear display, TikTok's own or the automatic one, no longer lifts the daily hold. It hides TikTok's tab bar, and Hushfeed took that as you leaving the feed, so once the budget ran out the hold's panel came down and the sound came back. Now the panel stays up. With Remember clear display patched in, TikTok's controls come back as the panel goes up, so the Inbox and Profile tabs the panel points you to are right there, and nothing clears again until the hold is over. Without it, TikTok's own clear display bar stays uncovered under the panel, and its X brings the tabs back. The same mistake hid Keep captions in clear display as soon as the controls cleared. The caption stays now, but never on top of the hold's panel. The Block and Not interested buttons still go away with TikTok's controls.
* A finished save now offers a way to it. Saving a video at a chosen quality, a story, original photos, a profile picture, a sound or an original sound used to flash a two-second toast with a folder path. The same words sit on the six-second banner now, and its Open button hands the saved file to a viewer. One banner per save: a video or story that carries its sound as well announces the sound with a plain toast beside the banner. Saves made of several photos open on the post's last one. Where there is nothing to open, or no app on the phone opens that kind of file, the toast says so.
* A bigger caption size no longer splits words in the middle. The caption kept the width TikTok measured for its own smaller text, so at size 28 a word could break across two lines ("conditio" over "ns."). It lays out wider now, up to TikTok's own caption width so it stays clear of the buttons on the right, and longer lines wrap between words. Only a single word wider than that still breaks. At any size the caption's box now fits its text, with no empty band beside it, and the size is applied to the caption itself, so other text TikTok draws the same way, such as a video's description, keeps TikTok's size.
* The daily hold pauses the video on TikTok 47.0.3 again. The panel went up but the video kept playing behind it, because the pause Hushfeed called by its TikTok name had turned into something else in 47.0.3. The hold now finds TikTok's own pause and resume where TikTok's feed uses them, and Open the feed anyway picks the same video back up.
* The two pause switches work on TikTok 47.0.3. Silence the feed while comments are open did nothing there at all, sound included, because 47.0.3 draws the comments into the app's own screen rather than a window of their own, and a window was what the switch watched for. It goes by the comment sheet itself now. Under "Tap to start the feed" after coming back to the app, the video kept playing, since 47.0.3's player plays on when something else asks for the sound. Both switches now pause the video with the same TikTok pause the daily hold uses, and it carries on from the same spot when the comments close or you tap. A video that was already paused when the comments opened stays paused, turning the switch off with the comments still open leaves the video quiet until you tap it, and the comments switch's description says it pauses now.
* New Network request report patch, off by default. It counts the requests TikTok's own API client sends, grouped by domain and by kind (API, log, monitoring, messages, LIVE and the rest), and adds them to the diagnostic export. Video and image downloads and other companies' SDKs use connections of their own and aren't counted, and the report says so. Nothing about the requests changes.
* Feed filter adds Hide mini dramas, for TikTok's short drama episodes and the cards that promote them. It's off by default. Hide Series already caught drama episodes, since TikTok sells them as Series, but this one leaves other Series alone. (upstream #155)
* Feed tabs adds Hide the unread badges on the bottom tabs, for the red counts and dots on Inbox, Profile and any other bottom tab. The inbox itself still shows what came in.
* Playback adds Hide TikTok's Auto scroll button, for readers who want videos to advance on their own but not TikTok's own Auto scroll action in the video panel.
* Playback adds Speed while you hold the video, so the hold gesture and its pull-down lock run at 1.25x to 3x instead of TikTok's fixed 2x. TikTok's own banner, lock guide and lock toast say the speed you picked.
* Leaving Hushfeed's settings search with the Back arrow now takes the keyboard down with it. It used to stay up over the next page until Back was pressed once more.
* The four optional cleanup patches accept APKMirror's 47.0.3 bundle too, the way they accept 46.2.3's. A merged 47.0.3 bundle carries the full APK's files less 92 armeabi-v7a libraries, byte for byte, and 27 of the 64 language packs. Every file they empty is still checked first. (#21)
* Hushfeed's settings now survive TikTok's own crash recovery. After three crashes in a row at launch, TikTok deletes every settings file it doesn't recognize, and that used to take all of Hushfeed's settings with it, Lab rules and the Calm feed undo included.

## 0.58.0 (2026-09-21)

This week's bug reports, two requested switches and Turkish.

* Hide series no longer empties creator profiles. TikTok 47.0.3 tags every ordinary profile video as episode 0, and Hushfeed took that for a series. Only a real episode number counts now. (#20)
* Hide the Tako bubble now also removes the Ask Tako button floating over the search page, including the version paired with a Voice button. (#22)
* The Save media button is back on comment stickers. TikTok renames its button class with every build, so the button had quietly gone missing since 46.7.3. Hushfeed finds the sheet's buttons by their layout now. (#23)
* Cut the in-app browser off from TikTok now says plainly that it also stops Activity center and Watch history from responding. If Watch history ignores your taps, turn that switch off under Privacy. (#16)
* Feed screen adds Hide the Report button on videos, for the flag button some regions get above the creator's picture. App adds Hide search rewards, for the points banner under the search box and the coin counter floating over results. Both are off by default. TikTok doesn't show either one in our region, so they were checked against the app's code and not on a phone. Tell us how they behave for you. (#21)
* Hushfeed's settings now come in Turkish. It's a first pass, and corrections from Turkish speakers are very welcome. (#13)

## 0.57.0 (2026-09-20)

Block a creator and move on.

* The one-tap block button now skips to the next video as soon as TikTok confirms the block. A small Unblock button appears at the top left for two seconds instead of the large bottom banner. It always reverses the original block, even after the video changes.
* If you've already scrolled or left the feed while a block is being confirmed, Hushfeed won't move you again. Failed requests don't skip a video. Other Undo notices keep their existing recovery time.

## 0.56.0 (2026-09-20)

Give video controls the space used by suggested searches.

* Feed screen adds Hide the search bar below videos. It removes the suggested-search strip above the bottom tabs so video details and side controls can use that space. The top search button and suggestions above comments stay unchanged. It's off by default and needs a restart.
* Includes the independent location badge hiding and location-tagged video filtering from 0.55.0, plus Full screen button hiding and Easier comment likes.

## 0.55.0 (2026-09-20)

Choose which video overlays you want to see.

* Feed screen adds Hide the Full screen button and Hide location labels. Each has its own switch inside Hide video overlays. Hiding a location card doesn't filter the video or change location permissions. Full screen hiding leaves playback and automatic rotation alone. Both options are off by default and need a restart.
* Location hiding covers multi-place badges too. Filter location-tagged videos is a separate option under Feed filter > Ads. It skips videos with place badges, whether or not they're paid ads. Hiding a badge doesn't erase the location markers used by the filter. Both controls are optional.
* Includes Easier comment likes from 0.54.0. The heart can receive taps in nearby blank space without making comment rows taller. Enable it under Comments.

## 0.54.0 (2026-09-20)

Comment hearts are easier to tap.

* Comment tools adds Easier comment likes. It extends the heart's touch area into nearby blank space without enlarging the icon or adding space between comments. Text, Reply and neighboring controls keep their own areas. Swipes and interrupted presses don't turn into likes. It's off by default and needs a restart.

## 0.53.0 (2026-09-20)

Give the comment list more room.

* Comment tools adds Compact comment header. It removes the comment count, sort and close buttons, plus the suggestion area above them, including its empty space. Comments and the reply box stay available. Use Back or swipe down to close the panel. Headers with list-navigation tabs stay visible. The switch is off by default and needs a restart.
* Fixed a local release check that could block a new tag even though its source commit was already on GitHub. Update-index changes still require a published, verified bundle.

## 0.52.0 (2026-09-20)

Comments get their own suggested-search control, and search settings now say where they work.

* Comment tools adds Hide search suggestions above comments. It removes TikTok's "Search: ..." banner above the comment count without removing comments, their controls or Hushfeed's separate search box. It's off by default and needs a restart.
* Search controls now distinguish the feed button, Inbox button, LIVE drawer, image-search prompts, main search-page suggestions and searching within loaded comments. Poll hiding also explains that it removes voting cards and ended poll results.
* Fixed the Hushfeed source metadata that made Morphe report "The remote metadata file is unavailable." Refreshing the source is enough. The release check now rejects timestamps Manager can't read.

## 0.51.0 (2026-09-20)

Commission posts now use the same location-affiliate signal TikTok checks before showing its disclosure.

* Remove feed ads catches location videos marked "Creator earns commission" even when TikTok leaves the shopping and standard ad fields empty. It filters the video before display, without matching English text. Ordinary location tags aren't enough to remove a post.
* Paid partnerships and branded content are included in Remove feed ads. The separate paid-partnership switch remains available, and the related controls now sit together under Ads.
* When For You is the only remaining top tab, its title and underline are hidden. The feed and Search stay available.
* App settings can hide the purple rewards shortcut beside Add friends on Profile. This belongs to Hide floating promotions and is off by default.

## 0.50.0 (2026-09-20)

Settings failures are recoverable, movable controls stay reachable and the largest settings catalog no longer ranks searches on TikTok's UI thread.

### Interface and accessibility

* Large translated settings titles now keep words whole at enlarged text sizes. The title adapts within a limited range while Android's chosen font scale remains unchanged everywhere else.
* Movable feed controls now stay clear of status bars, navigation insets, display cutouts and TikTok's bottom tab row. They recheck those boundaries whenever the window geometry changes.

### Performance

* Feature Gate Lab now precomputes searchable gate text and performs fuzzy ranking on a cancellable worker. Typing a newer query immediately invalidates older results, so a slow search can't replace what the reader just requested.

### Reliability

* A failed settings write now keeps the live value aligned with the value that will survive a restart. Concurrent writes can't cross its rollback window, and feed actions show a failure instead of a false success or Undo state.
* Settings restore now rejects fractional and overflowing backup schema numbers instead of truncating them into a supported version.
* Session budget resets now invalidate older queued writes, so one test can't quietly restore a spent budget after the next test has cleared it.
* A first push of a branch now checks its complete resulting tree. A documentation-only tip or stale tracking ref can no longer hide a code path from the local gates, and the script contracts follow the current TikTok 47.0.3 target.
* Guarded S22 acceptance now checks the focused window on Android's default display and sends every input to that same display. TikTok on another task or display can't authorize input, and the helper still resolves Windows `adb.exe` and evidence paths correctly under WSL.

## 0.49.0 (2026-09-20)

Settings feedback is clearer, easier to recover from and more consistent across every page.

### Premium settings polish

* Invalid number, text, range, creator, folder and Feature Gate values now show an inline explanation inside the editor. The field keeps focus, announces the problem once and clears the message when typing resumes.
* Text cursors, selection handles, picker frames and list edge effects now use the Hushfeed palette instead of leaking TikTok's theme into the settings screen.
* Clear seen videos and Start today over now offer Undo in a ten-second settings banner. The action survives page changes and remains at least 48 dp for touch and accessibility input.
* Restart-gated changes now offer Restart now in the same banner while keeping the pinned restart row for later. Returning a value to what TikTok already runs no longer asks for a restart.
* Feed and bottom tab pickers now join the persistent restart state correctly instead of showing a restart message and then losing it.
* Forty-one labels and descriptions now use one naming system across Feed filter, Feed screen, Inbox, Playback, Region, search and the share sheet. German, Spanish, Indonesian and Brazilian Portuguese were updated with them.
* The three home shortcuts now become full-width rows at Android's first large-text step, so Privacy and Screen time stay intact instead of breaking in the middle of a word. The full settings matrix was rendered again in dark and light themes, large text and mirrored layout.

## 0.48.0 (2026-09-20)

Feed filter now has a reversible starting point for a calmer feed.

### Calm feed

* Calm feed turns on six focused filters together: feed ads, Shop posts, LIVE videos, LIVE replays, promotional music and paid partnerships.
* Applying the preset saves the previous values first. Restore puts that exact setup back, even after TikTok restarts or after one of the six switches is changed by hand.
* The preset leaves stories, photo posts, AI labels, creator rules, keywords and time limits alone.
* Its status card shows when the preset is on or has been adjusted. The action is a real 48 dp button, stacks at large text sizes and is translated with the rest of Hushfeed settings.

## 0.47.0 (2026-09-20)

The settings home is faster to scan and easier to use with touch or a screen reader.

### Settings

* A new status card confirms Hushfeed is active and shows the installed Hushfeed and TikTok versions. Diagnostics opens directly from the card.
* Feed filter, Privacy and Screen time now have direct buttons beside Search at the top of the settings home.
* The new actions use real button roles, visible focus and press feedback, and touch targets of at least 48 dp. They stack instead of clipping when text is enlarged.
* The settings home screenshot has been refreshed from the tested native Android view in both theme and accessibility checks.

## 0.46.0 (2026-09-20)

All 91 patches now support TikTok 47.0.3.

### TikTok 47.0.3

* Hushfeed is the first row in Settings and privacy again. TikTok 47.0.3 changed how that menu is assembled, and the patch now moves the existing row instead of creating a duplicate.
* Downloads now follows the actual comment-image watermark draw when TikTok moves nearby MIME and pending-state strings.
* Feed filter now handles TikTok's separate golden-cache and offline-cache delivery methods. Hide already seen videos follows the same repaired boundary.
* Playback speed now finds the player boundary by its behavior after TikTok obfuscated both method names.
* Empty comment pages and ordinary posts without a survey no longer appear as broken hooks in Diagnostics.
* Block P2P video relay, Remove LIVE extras, Remove content credential and card scanner assets, Remove creation tools, and Remove unused language packs now use reviewed 47.0.3 file inventories.
* Feature Gate Lab now treats 47.0.3 as its target. Saved rules from an older target stay disabled until they are reviewed.

## 0.45.2 (2026-09-19)

One settings search fix found during the TikTok interface audit.

### Settings search

* Opening a search result and pressing Back now keeps the query visible. Before this release the filtered result list stayed on screen, but the search box looked empty.

## 0.45.1 (2026-09-19)

Two fixes for TikTok 46.9.3, one of them a crash (#12).

### Fixes

* On TikTok 46.9.3, Feed filter no longer closes the app when the Following feed loads. That build renamed where the feed keeps its videos, and the filter now finds them under either name.
* On TikTok 46.9.3, a download with no clean address falls back to the video's own playback address again, the way it does on 46.2.3.

## 0.45.0 (2026-09-18)

TikTok 46.2.3 from APKMirror's bundle download, an .apkm file, now patches cleanly (#9).

### Fixes

* The four optional cleanup patches now accept APKMirror's 46.2.3 bundle. They refused it before, because a merged bundle carries fewer files and only 25 of the 64 language packs. Every file they empty is still checked byte for byte first.
* AMOLED dark theme now refuses an APK merged from a bundle instead of building one that crashes at launch, because rebuilding a merged bundle's resources loses about 1,400 of them. Use the plain APK from APKMirror if you want the dark theme.

## 0.44.0 (2026-09-18)

Separate share lists for profiles and LIVEs, and two fixes from a patching report (#9).

### Share sheet

* A profile's share sheet and a LIVE's share sheet can now hide a different set of actions from a video's. Each has its own checklist under Hushfeed settings > Share sheet, and until you save one it hides whatever your video list hides, so nothing you set up before changes.

### Fixes

* Downloads no longer fails to patch on TikTok builds where the download step's code is larger than usual. A reporter's 46.8.3 lost Downloads to this.
* When one of the four optional cleanup patches meets a TikTok APK it hasn't checked, its error now says nothing was removed and what to do next: untick it, or patch the full APK from APKMirror. A split bundle (an .apkm file) can cause this.

## 0.43.1 (2026-09-18)

A packaging fix. No patch changed.

### Fixes

* The 0.43.0 bundle was published without its patch code, so Morphe Manager showed zero patches for the source and could not build anything. This rebuilds it correctly, with all 91 patches. If you updated to 0.43.0 and saw no patches, update the source again.

## 0.43.0 (2026-09-18)

One new patch, from a feature request.

### App

* A new Use system font switch draws TikTok's text in your device's own font instead of TikTok Sans. The icons, the gift animations and the @ and # glyphs keep their own fonts. It is off by default and needs a restart. Switch: Hushfeed settings > App.

## 0.42.0 (2026-09-18)

Two ad and Tako surfaces that slipped past the feed filter, both reported on 0.40.0 and traced to routes the earlier hooks never saw.

### Feed filter

* Ads no longer appear while you scroll a creator's videos from their profile. The profile's own video pager was asking a separate ad endpoint and splicing the answer between the creator's videos, so those ads were in none of the lists the filter already cleaned. That request is refused now while Remove feed ads is on.
* The "Ask" bar that sat under some videos is gone with Hide Tako AI on. It looked like a Tako feature but was one of TikTok's bottom banners, so Hide Tako AI now covers it along with the floating bubble, and its switch says so.

## 0.41.0 (2026-09-18)

A polish release. No patches were added or removed. Most of it makes the settings screen and the Feature Gate Lab read as one app, with a round of accessibility fixes and a changelog Morphe Manager can finally read.

### Morphe Manager

* Every patch description now says where its switches live, for example "Switch: Hushfeed settings > Feed filter.", so choosing a patch in Manager tells you which page to open afterwards. Eight descriptions that opened with "Adds an option to" now start with what the patch does.

* Manager's update screen can show what changed. It only reads changelog headings that carry a date, and every release since 0.23.0 had none, so updating Hushfeed showed an empty list. Every heading here has its date now, and each entry names TikTok so Manager can tell the update touches it.

### Settings search

* Search keeps what you typed when the phone rotates or the text size changes, and the keyboard no longer covers the last results or the empty-state message.

* Tapping a search result scrolls to it with a little of the page still showing above it, and the row flashes briefly so you can see where you landed. With TalkBack on, focus lands on that row too.

* The clear button is a drawn cross at the same stroke weight as the back arrow, with a ripple when you press it. It used to be a typed × character that grew with the text size. The query and the result count now share one left edge.

### Settings pages

* A setting set to zero says what zero means. Caption text size reads "TikTok's size" instead of "0 points", and Clear display delay reads "No delay".

* Opening a page slides it in from the side you're moving toward, and Back slides it out the way it came, instead of the same fade both ways. Right-to-left languages mirror the motion, and with animations turned off in Android's settings, pages switch instantly.

* Page titles break between words at large text sizes instead of mid-word, so German no longer shows "Kommen-tare". Menu summaries are 14sp like every other summary, not 12.8sp.

* Disabled text in the light theme is readable now, at about 4.5:1 against the page where it was 3:1, and a disabled row's arrow dims along with its title.

* Dialogs share one corner radius, one set of margins and one 20sp title size. The SIM preset and tab dialogs had tighter corners, and the gate recording dialog's title was 28sp.

* The About row says it opens github.com in your browser, and it no longer shows the arrow that means another settings page.

* Browse in a download folder dialog keeps what you typed. The dialog stays open under the folder picker, a folder you pick fills the field, and a folder Hushfeed can't use, like one on an SD card, shows the reason under the field rather than in a toast after the dialog has closed.

* The hidden creators editor labels its search and add fields the same way, and adding a creator now confirms it the way removing one already did. With only a few creators in it, the list shrinks to fit instead of leaving a tall empty band.

* Clear seen videos becomes "Undo clearing seen videos" while you can still undo, says the undo only lasts until TikTok closes, and shows how many videos a clear would forget.

* The Hook status row on Diagnostics starts with a green check when every hook found its target and an amber warning sign when something is missing, and TalkBack reads that state before the sentence.

* Cancel buttons follow Hushfeed's language instead of the phone's. The tab picker explains why it's empty until TikTok has loaded the feed, and its Select every tab button waits until there are tabs to select.

* Choosing a SIM preset no longer toasts what the row already shows, a speed list that can't be saved shows the reason under the field, and the Hide feed save button row explains how it differs from the Save entry in the checklist above it.

### Feature Gate Lab

* The Lab looks like the rest of settings. Its title matches every other page title, row titles are 16sp, the section titles on a gate's page match the settings categories, and the scope row underlines its choice the way the source tabs above it do.

* The account warning on the Lab and the sensitivity note on a gate's page sit inside a card with a warning sign, instead of hanging between controls as loose orange text.

* A field that can't be saved on a gate's page is marked where it is, with the cursor moved into it, instead of reported in a toast. The custom value dialog says "unverified" once, and asks for a whole number rather than naming a data type.

* Holding a gate to select several is easier to discover. The selection bar says how, the count is announced as it changes, and TalkBack offers "Select" on each row.

* The gate list scrolls without reading every row's saved override from storage. Leaving the Lab no longer repeats "Restart TikTok to apply this." after each change already said it, and an export's file name follows the TikTok version the Lab targets.

### On the video

* The ring that arms a Follow or Like confirmation is white with a dark inner edge, so it shows on TikTok's red buttons, and arming it vibrates. It used to be the same red as the button it circled.

* Block, local hide, block sound and Not interested vibrate when tapped, like the share sheet's confirm step. The comment block used the long-press vibration for a tap.

* When automatic advance reaches its limit, the notice offers Keep going, which starts a fresh run from the video you're on. Before, the only way on was to open settings and raise the limit.

* While a block or a sticker save is running, the button stays readable instead of fading into the video, and a screen reader hears "Blocking" or "Saving". The sticker Save button also follows the sheet's own light or dark look.

* The comment search box lines up with the comment text instead of running edge to edge. The daily hold panel keeps its text away from the screen edges at large text sizes, and the tip about dragging a control shows only until you've moved it once.

* The CAPTCHA notice stays up long enough to read. On Android 13 and newer, copying a link no longer shows Hushfeed's toast on top of Android's own, and a failed hand-off to a downloader app names the app instead of its package name.

### Accessibility

* The range dialog reads its Minimum and Maximum labels once, as part of their fields, and the keyboard no longer autocorrects a value like "1.5M" into something that won't parse.

* Pressing Done on a dialog's keyboard saves it just like tapping Save, including on number keyboards that send Enter instead of Done.

* The hold panel's two actions are announced as buttons. A gate's Technical details heading says whether it's expanded, once rather than twice, and each info row on a gate's page is read as a single item.

### Wording

* Failure messages end with what to do next. A failed save now says "Allow storage for TikTok in Android settings to save sounds." rather than only that permission is missing.

* The feed is called the feed everywhere, not "the homepage", "Home feed" or "TikTok home", and TikTok LIVE is spelled LIVE throughout.

* Remove creation tools says plainly that the Create tab stops working, rather than that it may.

### Diagnostics

* The diagnostic export lists Hide Tako AI whenever one of its hooks attached, even with the switch off. Before, the Tako family could be missing from a report entirely.

* When every mirror fails a download, the error keeps the cause of each attempt instead of only the last one.

## 0.40.0 (2026-09-17)

* The settings menu is four groups instead of one list. Your feed holds Feed filter, Feed tabs and Feed screen. Watching and sharing holds Playback, Screen time, Comments, Downloads, Share sheet and Inbox. Privacy and system holds Privacy, Region, App, the Feature Gate Lab, Diagnostics and Backup and restore, and About sits on its own at the end. The "YOUR EXPERIENCE" label over a single card of fourteen rows is gone. Five pages have shorter names: Interface is Feed screen, Feed navigation is Feed tabs, Comments and translation is Comments, Region settings is Region, and App behavior is App.

* Screen time is its own page. The daily video and time budgets, the reminder, the hold and its fade, the budget label, the lock, the day's start and the passes all sat at the bottom of Playback under a "Daily budget" heading. They have a page of their own now, with "Do not start the feed on returning" under a Focus heading at the top of it.

* Backup and restore is its own page. Back up, Restore, Reset and Undo used to be the tail of Diagnostics, so anyone who patched without the diagnostics patch found them on a page named for something they didn't have. The Feature gate recorder row moved the other way, off the menu and into Diagnostics, where it stops being the one row without an icon.

* The Feed screen page is laid out by where things sit. Right column first, with one checklist row over the six hides and the counts (its second line says what is hidden, "Hidden: Like, Share", instead of seven rows each saying "Hide the ... button"), then Video info, Around the video, Popups, Captions, Screen, Clear display and Gestures. The three long-press rows that lived under Player on the App page sit beside the Long press row now, and the playlist bar, event badge and inserted cards rows moved here from Feed filter, since they hide things drawn around a video rather than videos.

* Feed filter reads in the order people ask: Kinds of post with Remove feed ads first, Limits, Creators and sounds, Words and countries, Seen videos, then one Advanced switch. The four player buttons (block, local hide, block sound, Not interested) moved here from the App page, next to the lists they add to.

* The App page keeps what is about the app: Layout, Player, Search (with Hide search suggestions), Profile (Keep the Favorites tab) and System. Downloads has Files, Video, Photos and stickers, Long press, Subtitles, Hand-off and Offline videos headings, and Comments has Reading, Hiding and Blocking.

* Every menu icon is its own picture. Feed screen and App shared the sliders glyph; Feed screen draws the feed now, a screen with the right column down its edge, Screen time is a clock and Backup and restore is a box with an arrow rising out of it. The App page has Search and System headings so its last four rows stop reading as part of Player.

* A Privacy page. Everything that decides what TikTok learns sits in one place now. Disable analytics and tracking and Ghost mode moved there from App behavior, the three link rows came with them, and each of the device-access patches below has a switch of its own. Before this the seven device patches had no row anywhere, so there was no way to see they were installed and no way to turn one off short of patching again.

* Seven patches that stand between TikTok and the phone: Block contact list access, Block installed app scanning, Location access governor, Device privacy guard for clipboard reads, Resource and battery governor for the motion sensors, In-app browser privacy guard, and the Camera and microphone indicator. All but the browser guard are on as soon as the patch is chosen. The browser guard stays off until you turn it on, because TikTok's own web pages are built on the bridge it cuts, the shop checkout and the CAPTCHA page among them.

* Three of those patches said more than they did, and two did nothing at all. The contact blocker matched the plain call form only, and a five-argument ContentResolver.query is always the ranged form, so it intercepted zero call sites and applied anyway. The installed-app blocker watched getInstalledPackages, which TikTok 46.2.3 never calls. The app list is read through the launcher enumeration, which is what it watches now, and a check for one named app is left alone so opening another app still works. The device privacy guard claimed to block local network scanning and the battery governor claimed to throttle preloading. Neither did, and both descriptions now say what the code does. Every one of these patches reads both call forms now and refuses to apply when it finds nothing to intercept.

* The camera and microphone indicator draws the dot it promised. A green dot sits in the top corner while TikTok has the camera open and an orange one while it records sound, both when both, on whichever screen is in front. It follows Camera.open, camera2's openCamera and AudioRecord.startRecording, and goes when the camera is released or the recorder stops. The first version wrote a log line and nothing else.

* Block P2P video relay strips TikTok's peer-to-peer CDN libraries so the phone isn't used as a relay for other people's video. Stop on-device AI profiling returns early from the Pitaya inference engine's start. Remove content credential and card scanner assets now also empties six Pitaya model libraries per ABI, the LIVE casting feature and the ART log monitor probe. It leaves libbytemonitor, libprofiler and libAndroidPitayaCore alone: other libraries in the APK link against those, and an emptied one fails their load. The first cut emptied libbytemonitor too, which libbytebench needs, which the whole video editor needs, so the Create tab killed the app until the S22 showed it.

* Maximum views per comment joins Maximum views per like under Feed filter, for hiding videos with a lot of views and few comments.

* The six right column switches (hide the like, comment, favorite, share, avatar and music buttons) work again on 46.2.3. Since 0.35.0 they looked for the video cell under the long-press layer, which on this build sits beside the column rather than above it, so the walk found no buttons and hid nothing. It starts from the cell's own root now, which holds both.

* Feed button size makes the right column's icons a quarter larger for anyone who finds them small. Under Feed screen. The first cut offered 1.5x and 2x as well and scaled the whole button, and on the phone that did nothing: TikTok animates those buttons itself and writes its own scale back on every frame. The setting scales the icon inside each button now, from the icon's base so it grows upward, and puts the size back before each frame TikTok draws. Past 1.25x an icon runs into the next button, so the two larger sizes are gone, and a stored 1.5x or 2x reads as 1.25x.

* A feed check asked from a new window no longer takes its answer from a Home tab that belongs to an older one. Anything drawn only on the recommendation feed could otherwise show up, or stay away, on the wrong screen for as long as the old window lingered.

* The share prompt that pops up after a like can be hidden. With the switch on, the bubble asking you to share a video with friends never appears. Under Feed screen, off by default. Upstream #22.

* The four feed overlay controls are drawn by one class at one stroke weight. Sound was a Unicode note in whatever font TikTok picked, local hide was a bold ×, and not interested was a thin dash; only the block symbol was drawn. They all draw through `OverlayGlyphDrawable` now, at the same 2dp stroke and the same radius fraction, so they look like one set.

* The remembered speed can be turned off. It was always on, so a reader who wanted TikTok's per-video reset had to drop the whole playback speed patch. With the new switch off, each video starts at 1x and a manual choice from the menu lasts for that video only. Under Playback, on by default.

* "Enter a number. The previous value was kept." is gone: the dialog stays open for a correction now, so no value was kept. Five Playback summaries that opened with "Off by default." lead with what the feature does instead; the switch already says whether it is on.

* The asset strips patch the newer TikTok builds again. Remove content credential and card scanner assets knew one reviewed set of files, 46.2.3's, and 46.7.3 and 46.8.3 ship 23 of those 33 paths while 46.9.3 ships different bytes behind 15 of them; Block P2P video relay carried a hash from the wrong build for one 46.9.3 library. A forced patch on any of those builds refused both. Each build has its own reviewed set now, read off the real files, and a test holds every set of every strip against every fixture on the machine before a release is built.

* Holding Like does nothing with Disable the long press repost on. It kept the repost panel away, but it told TikTok the hold was not handled, so Android treated the release as a tap and a hold liked the video: on the S22 the heart went red and the count rose by one. The hold is consumed now.

* "Save the sound as well" saves the sound. Every attempt ended in "The sound couldn't be saved. Try again." and the export said "Download contains no media samples". TikTok's AAC tracks open with an edit list that puts the encoder's priming frames before zero, so the extractor hands the first frames back at a negative time (the S22's files start at -161 ms), and the copy loop read the very first one as the end of the track. A track's lead-in is now taken off every stamp, and when a picture and a sound are put together they move by the same amount, so nothing drifts. Found on the S22 on 2026-09-17.

* A sticker save says where it landed, the same as every other download. It used to say "Sticker saved as MP4" and the reader had to guess the folder. It says the folder now, matching the four other savers.

* The Feature Gate Lab speaks in plain terms. "Getter used", "Loaded", "All actionable", "Applies saved rules at supported getters", "Effective getter result", "TikTok cached value", "Not present in the current cache", "Getter not requested yet" and "Override saved but off" were implementation words that meant nothing to anyone who didn't write the code. The tabs say Seen, All, Overridden; the filter says Not seen; the states say TikTok read it, Not seen yet, Saved, override off; the detail page says What TikTok gets, TikTok's own value, Not read yet; and the master switch says Replace values when TikTok asks for them. The three source-name tables are two: the row badge matches its tab label, and the detail page spells it out.

* Hide Tako AI now covers three additional trigger components. The slot component hooked in 0.39.0 only draws the ask bar on some accounts; on others, TikTok routes through a trigger component in the tikbot package instead, plus a "roof" variant and a detail-page trigger. A reporter's export on 0.39.0 showed the slot hook never firing while the bar was still drawn: the feed-level trigger was the one that ran. All four trigger binds now guard the same way, and the hook status family records whichever path fired.

* Text rows in the settings show their value. The twenty text preferences (Country ISO, Video filename, Blocked caption words and the rest) only showed their description, so the only way to learn what was in one was to open its editor. Each one now carries a "Current:" line underneath, the same as the numeric rows, truncated to roughly sixty characters so a list of blocked words stays one line. An empty field says "Empty", and the value updates after Save, after a backup restore and after Undo.

* Three things in the Feature Gate Lab. The "Unloaded" state label was painted in the disabled color, about 3.7:1 on the dark surface and 3.4:1 on white, under the 4.5:1 floor for 12sp text, on a row that is fully tappable. It uses the secondary color now, and the word carries the meaning instead. Picking a filter used to move the tab and picking a tab used to reset the filter, with nothing on screen saying why either happened; now only the one real contradiction (asking the Loaded tab for unloaded gates) is resolved, and the picker offers only the filters the current tab can answer, so nothing moves. The overflow was a platform PopupMenu in grey next to everything the bundle draws, Undo was offered whether or not there was anything to undo, and the two Resets sat side by side with nothing saying the second also clears the switch, the acknowledgement and the recordings. It is a themed list now, Undo is disabled when there is nothing to undo, and the labels say what they take away.

* Save is reachable in the tab picker at a large text size. The dialog was one column: a title, a two-sentence helper, a list that is never shorter than 220dp, and its own Save and Cancel underneath. At twice the system text size on a short phone that comes to more than the screen, and the panel a custom dialog view sits in clips rather than scrolls, so the actions were what got cut and Save could not be reached at all. Save, Cancel and Select every tab are the platform's own buttons now, which it keeps on screen and shrinks the list for. The SIM preset picker had the same shape and got the same repair, so Clear preset and Cancel stay put too.

* The feed filter notice is a banner over the feed instead of a dialog across it. A scroll used to be stopped dead by a modal whose only action was opening a settings page, and it was written in the code's own words: "No videos remained after Hushfeed applied your feed filters to 3 batches. Most matches: Ads (12)." It now reads "Your filters hid everything TikTok sent, 3 times in a row. Most were Ads (12)", takes no focus, announces itself once, takes itself away after six seconds, and carries a Filter settings action for anyone who wants it. The banner the block controls already used can now carry an action other than Undo, which is what made this possible.

* A web address someone left in a comment can be tapped. TikTok draws comment text as plain text, so the only way to follow a link in a comment was to copy it out by hand, which is what an upstream reader asked for a year ago. The comment text view is found by what it is showing rather than by a resource id, so it is the same answer on any build, and a tap that lands anywhere other than the address still does what it always did: a comment that carries a link does not stop opening the replies. Under Comment tools, on by default, and off in one switch.

* Comment search counts the comments it has seen instead of the rows on screen, and the box has an X that clears it. The count was taken from the rows the list had attached, so scrolling turned "3 results" into "5 results" into "no matching comments" while nobody was searching for anything, and the line is a live region, so a screen reader read out every one of those. A comment is counted once, when it comes into view, and scrolling past it again neither doubles it nor takes it away. The line says "so far", because TikTok pages comments and this has only seen the ones it loaded. The empty state used to tell a reader to clear the search when there was nothing on screen that could; there is now an X at the end of the box, and a screen reader gets a Clear the search action on the field rather than a second stop in the traversal.

* Hide quick comment reactions hides the row above the comment box. The switch only reached the quick comment strip TikTok draws on some videos, so the emoji clusters in the comment sheet stayed put with it on, which the S22 showed. The comment keyboard adds that row through a trigger rather than a visibility write, and the switch now answers the trigger before its own checks run, so the row is gone whether or not the keyboard is up. TikTok builds that slot tree once per session, so the switch takes effect after a restart and its row says so.

* The block control on a comment now looks like one. With Block from comments on, a tap on what was still drawn as TikTok's thumbs down blocked the account, and the only thing that said so was a tint that arrives after the block has already happened. The control draws the block symbol instead, in the same color the icon beside it uses so the row keeps its weight, and TikTok's own icon goes straight back the moment the switch is turned off.

* The register search follows a switch instead of stopping at one. It used to treat a packed or sparse switch as the end of the road and answer with whatever it had proved free before reaching it, which at the top of a method is nothing, so the patch was told there were no free registers and refused to apply. R8 turns a chain of string comparisons into a switch, which means the same method can be an if-else chain in one TikTok build and a switch in the next with nothing about the patch having changed. A switch is now read the way a two-way branch already was: a register is free at the switch only when it is free down every arm and down the fall-through. A payload it cannot read still ends the search where it used to, so an odd one is no worse than before.

* A feed batch that came out empty now says so in the diagnostic export. Hiding livestreams over a page of nothing but livestreams legitimately leaves zero videos, and putting one back would be the switch not working, but from the outside an empty batch and a broken feed look the same: there is nothing to swipe to until TikTok asks for another one. Upstream reported the feed freezing on exactly that swipe. A route's line now carries how many of its batches it handed back empty, so a report about a stuck feed can say whether anything was ever delivered to show.

* A share hook that fails now leaves TikTok's own share sheet alone instead of taking it down. Three of them ran inside the share model's constructor with nothing catching behind them, and the link rewrite replaced a native method outright, so one bad read anywhere in there reached TikTok as a Share button that did nothing, followed by the app stopping. That is what upstream's report looked like from the outside. Each of those boundaries now catches for itself and hands back exactly what TikTok passed in, and a failure that used to be silent shows up in the diagnostic export as a named hook that threw. The confirm step keeps holding a send to a person, but it no longer eats a tap on Repost, Copy link or Save when it cannot tell what it is looking at.

## 0.39.0 (2026-09-16)

* Ads no longer appear while paging through a creator's videos from their profile. TikTok has a mid-roll ad component that waits for the pager to load, then takes the video on screen and an ad, finds the video in the pager and puts the ad in its place. That runs after every list the feed filter reads, which is why issue #2's exports showed a profile list of 184 organic videos with nothing removed while the reporter was looking at an ad: the ad was never in the list. Remove feed ads now refuses that swap, on all four retained builds, and the diagnostic export carries a line for it, so a report can say whether the route ran and what it kept out. The video the ad would have replaced stays where it was.

* Hide Tako AI now covers the "Ask" strip that appears under some videos' captions, the one offering to answer a question about the video. It is drawn by a different component from the floating Tako button the switch already hid, so a reader who turned the switch on still saw it. With the switch on, the strip is hidden before it is filled, and the diagnostic export names it either way.

## 0.38.0 (2026-09-16)

* Hide series no longer empties the feed. TikTok hangs a paid content struct on ordinary recommended videos with its fields left at defaults, and the filter treated the struct being there as the marker, so with the switch on nine of ten videos in a batch were removed and For You never loaded anything. A video counts as a series when it says it is paid content, or when that struct carries a collection behind it: an id, a name, an episode number or the intro flag. Hide playlist videos and Hide AI generated videos had the same fault and got the same repair, so an empty mix or moderation struct is no longer a match. Reported on 0.36.0 with a diagnostic export that named the filter.

## 0.37.0 (2026-09-16)

* The Android 17 audit covers the changes the platform will actually enforce, not just the three on the developer site. A phone running Android 16 already carries eleven compat changes gated at target 37, and three of them could have reached injected code. None does: the payload loads no code from a file, nothing in it subclasses Thread, and a handshake the platform refuses is reported rather than retried, which is the same answer Certificate Transparency gets. Each verdict is held by a test, so a change to any of the three fails the suite instead of a phone.

* Every source notice that cites ReVanced's blocked GitHub repository now carries the GitLab mirror beside it, so a reader following the origin of a file reaches the file rather than a takedown page. The original line stays as the record of which revision the code came from, and a test fetches each mirror once so the next takedown is found by the suite.

* The legacy settings import and export path is gone from the shared library. Nothing but its own test reached it, and it held the last English toasts the translation tables could not cover. Backups go through the settings backup, which still reads the older metra-settings format.

* Inside the patch bundle, thirteen hand-rolled register checks, sixteen hand-written entry guards, two copies of the argument-register helper with different casts, two same-named string helpers with different meanings and four superclass walks are one helper each. Nothing a user sees changes; the next TikTok build that moves a shape is one fix in one file instead of a hunt.

* Auto translate comments no longer walks every field of every comment cell's manager, and the manager's declared methods, three times per cell on the thread that binds the list. The manager's shape is a property of its class, so the first cell of a class pays and the rest read three fields.

* Follow diagnostics lets go of a request when its response is parsed or it fails, instead of holding up to 160 request graphs, bodies and buffers included, until TikTok is killed. A request that never finishes is held weakly, and the readback context expires after its thirty-second window.

## 0.36.0 (2026-09-16)

* The feature gate recorder's report dialog puts Save JSON last with the accent, and Copy report no longer closes the dialog, so the preview stays where it was. A stop with nothing read says so in a sentence instead of showing an empty JSON object, and offers nothing to copy or save. A fresh install's row says no recording has run yet rather than "Last recording: 0 gates", and it has no chevron while a tap starts recording on the spot. Once a report exists, the row offers Start recording or Show last report, so a report closed too soon can be opened again until the next recording.

* Saved gate reports are named by date, like a settings backup, and land in Download/Hushfeed, which is the folder the toast names. They used to be an epoch number under a Morphe folder with a toast naming a Downloads folder the phone doesn't have. When the background pool cannot take the write, Save JSON now says so instead of doing nothing.

* A session hold no longer keeps a once-a-second timer running while TikTok sits in the background. With Lock today's budget on, a hold ran to the reset hour, and the countdown, the layout pass and the budget checks ran every second of it for a screen nobody was looking at. The countdown stops when the app leaves the screen and comes back with it.

* Settings rows keep their drawables when the list rebinds the same view. Scrolling a long page rebuilt the ripple, the card, its mask and a switch's track and thumb for every row that came into view, on every frame.

* A settings backup without a schema number is read as the first schema, and a schema newer than this build reads, or one that is not a number, is refused with the schema reason rather than a generic rejection.

* Every patch applies on TikTok 46.9.3, the build after the three the bundle is checked against. Fourteen patches used to fail there, all for the same reason: 46.9.3's build of TikTok marks methods final and stops merging small lambdas into shared classes, so a getter the patches matched by exact access flags, a lambda they matched by its outlined static shape, a service class they matched by name and a CAPTCHA overload they matched by its parameter list all moved without changing what they do. Feed filter, Hide already seen videos, Hide CAPTCHA popups, Hide the risk control CAPTCHA, Comment sort controls, Comment tools, Advanced downloads, Subtitle tools, Share sheet tools, Translate comments and Disable the long press quick share now find their targets by what the code does rather than by how the compiler shaped it, and the three resource optimizers carry a reviewed profile for the new build. Nothing changes on 46.2.3, 46.7.3 or 46.8.3, which still apply 81 of 81; the declared target stays 46.2.3.

* Playback quality now reaches the player. The setting picked a gear out of the video model's own list and reported it, but TikTok's player builds its models from a different, unfiltered list, so every video still played at whatever quality the player chose. That is what issue #3 saw on a Galaxy A56. The choice is now made at the one door into the player's list, on all four retained builds, and the report names it: a line like "picked lowest_540_1 540p of 5 gears from SimVideoUrlModel#setBitRate" is the player's list, not a bystander's. Checked on a Galaxy S22 with the setting on lowest and then on highest. The hook status row also stops counting a non-adaptive video's empty model as a missing hook, which is what turned "2 missing" into a false alarm, and single-gear lists no longer write a report line each.

* Playback speed and the Feature Gate Lab (and the Feature Gate Recorder with it) apply on TikTok 46.9.3. That build carries the speed menu's list factory twice, two identical copies of one outlined lambda, and a second raw App AB getter next to the first. Both patches used to refuse with "found 2". The speed patch now hooks every identical copy and still refuses when the copies differ, and the Lab holds both raw getters open. Nothing moves on 46.2.3, 46.7.3 or 46.8.3, which carry one of each.

## 0.35.0 (2026-09-15)

* Hide feed surveys no longer empties the profile's Favorites tab. TikTok gives the Favorites page the same view id as the feed survey card, and the overlay hider took every view with that id anywhere in the window. Feed furniture (the caption, the music block, the action column, the survey card, the rail buttons and their counts) is now hidden only inside a feed cell; the tab strip is unchanged. Found on a Galaxy S25 by restoring the settings one group at a time, and the fix was checked there.

* A Feature Gate Lab import that accepted something now reports in a dialog: one line per count, the first rejection selectable so it can be copied, and Undo beside Done. It was a five-clause toast that vanished in 3.5 seconds. An import that changed nothing keeps its one-line toast.

* The Feature Gate Lab's switch rows (Enable overrides and the detail page's Override and Forced result rows) are one screen-reader stop each with the Switch role, and the whole row toggles the switch. They used to read twice and only answer a tap on the switch itself.

## 0.34.0 (2026-09-15)

* A new patch, Comment publish diagnostics, on by default. When a comment will not post, the text stays in the box with no toast and nothing in the log, and TikTok's publish code has a dozen ways to return before the request without a word. The diagnostic report now says whether the send reached that code, what it had in hand (the text's length, the attachments, a reply target, the video), and whether it returned early or handed the comment to the request.

* Reposting a video no longer arms the send-confirmation step. With Confirm before sending on, tapping Repost, Copy link or another share-channel action used to show "tap again to send" and act only on a second tap, because the confirmation gate treated every share-sheet button as a person to send to. It now gates only the recipients you can send to.

* The feed filter table in the diagnostic report now says when a profile or insertion route was handed something that is not a video, and with diagnostic logging on the profile routes list every video they kept with its ad markers (ad, soft ad, raw ad, promotion, commission disclosure). A report about an ad that got through a profile page (issue #2) used to carry the counts and nothing about the ad itself.

* The diagnostic report now has a Feature Gate Lab section: whether overrides are on, each rule with its value, and for each one whether TikTok has read that gate since the app started, from where, and what TikTok had before the override. Until now an export from a phone where an override changed nothing could not say whether the override was live at all.

* Editing the fields of a structured gate in the Feature Gate Lab now shows that a save is pending, offers Discard edits beside it, and says so if you leave with edits unsaved. Before, Save looked the same before and after typing and Back dropped everything without a word. When overrides are off, the page says so above the controls instead of after the last one, with a Turn on overrides action that enables them without leaving the page.

* While a settings backup, restore, reset or undo is running, the four rows on the Diagnostics page go out of reach and the one acting says what it is doing. Before, they looked exactly as they had a moment earlier, a second tap earned "A settings operation is already running", and a screen reader was told nothing at all.

* A settings row greyed out by another switch now says which switch would turn it on, and a greyed switch shows whether it is on or off instead of looking the same either way. On the Region page the two rows that only said in prose that they need Override SIM details are now actually wired to it, so they grey out rather than letting you switch on something that does nothing.

* The SIM country preset list now marks the preset that is already chosen and opens scrolled to it, and a Clear preset action takes the row back to no preset. It used to be sixty identical rows with no sign of which one was on, and no way back short of retyping three fields.

* When a settings dialog refuses a value, the focus now moves to the field that was refused and the reason is read out. Before, the dialog stayed open with the reason under the field while focus sat on Save, and a screen reader said nothing at all.

* Search settings now opens with the search box focused and the keyboard up, the way every other search on the phone does, with a Search key that takes the keyboard down again so the results can be read. Autocorrect is off in that box, so it can no longer rewrite a setting's name into another word.

* The "Blocked" banner with Undo now sits above TikTok's tab bar on the feed and above the input row in the comments sheet, instead of a fixed distance up from the bottom of whichever screen it was on, which put it over the tabs on one phone and on top of the comment box in the sheet. It is drawn on the same scrim, hairline and corner radius as the chips beside it.

* New patch, Keep the Favorites tab, on by default. Two people found the Favorites tab on their profile empty after patching (issue #4): the tab was there, the saved videos were not. TikTok's server can put an account into an experiment that skips building that tab's pages, and forcing either of the two gates behind it on the test phone produced the reporters' page exactly. The patch answers those two reads with the values that keep the tab, the diagnostic report says when it did, and the switch is in Settings, Interface if you'd rather see what the server sends.

* AMOLED dark theme now rewrites the theme style values behind the comments sheet and the share sheet, and one more page background color. Both sheets are painted from style values that never go through the color table the patch rewrote, which is why they stayed TikTok's grey with the patch on. Only dark values are touched, so the light theme keeps its white sheets. On a TikTok build the patch is forced onto, a sheet style name that build does not have is skipped instead of failing the whole patch.

* The feed filter table in the diagnostic report gives the profile detail pager's ad event a line of its own. It used to share the profile grid's line, so a report about an ad seen while watching videos from a profile (issue #2) couldn't say whether that route ran at all or what it took out.

* The diagnostic report now says which playback quality gear was picked and from what. The gear-list path was silent, so a report from a phone whose model strings come back empty (issue #3) couldn't say whether a gear was chosen and then ignored or never offered at all. Hook status lists the gear list getter, and one line per distinct choice names the mode, the gear it settled on and every gear it had to choose from.

* The diagnostic report's feed filter table now counts a profile list or a late insertion that arrived empty. A report from a phone showing an empty Favorites tab used to carry no profile line at all, which read the same as the hook never running, so it couldn't say whether TikTok asked for the list and got nothing back or never asked.

## 0.33.0 (2026-09-15)

* Hide suggested accounts now covers every "People you may like" card, not only the inbox lists. The profile header, the Friends tab and the feed's account cards each build their own list, so the switch used to leave them all standing. Every one of those cards is collapsed as it is bound, and comes back at its own size when the switch goes off.

* A change that needs a restart now leaves a row pinned to the top of every settings page, "Restart TikTok to apply this change" (or how many), and tapping it restarts TikTok. Before, the only sign was a toast that disappeared, so a switch that hadn't taken effect yet looked broken. The rows still waiting say "Restart pending" in place of the usual sentence, a switch flipped back to where it was owes nothing, and the row goes away once TikTok has been restarted.

* Hiding a rail button now hides its count too. Hide like button used to leave the number standing under an empty space, half under the creator's avatar, which looked like the switch had done nothing. Counts under buttons you keep are untouched.

* Clear all in the inbox's suggested accounts now counts as it goes ("Clearing, 12 so far") and a second tap stops it. It used to read "Clearing" and refuse every press for up to eighteen seconds with nothing to say how many were left. Stopping reports how many it dismissed, and the next tap picks up the rest.

* The diagnostic report now says what the CAPTCHA gate saw. A report of a comment or a follow that went nowhere used to carry no CAPTCHA line at all, so nobody could tell whether Hushfeed had seen the request, whether TikTok raised a puzzle, or whether the gate was in that build. The report now names the gate as installed, logs the first write it sees go out and the first puzzle that reaches it, keeps the reason a puzzle was shown next to the line it already kept for one it hid, and puts all of that back after you clear the diagnostics.

* Coming back to TikTok with "Do not start the feed on returning" on now shows a "Tap to start the feed" label instead of a silent, frozen feed with nothing to say why. TalkBack announces it once and can no longer swipe through it to the like and comment buttons underneath. And if you tap Profile or Inbox instead, the stop goes away on its own: it used to stay up over the new page, eat your first tap there, and keep the sound held for a feed you had left.

* The block, hide and sound chips no longer start out on top of TikTok's own avatar, like and share column. Out of the box they sat right on it, so a tap on the creator's face hid the creator instead of opening the profile. They now sit a finger's width to the left of that column. If you have already dragged them somewhere, they stay where you put them.

* When a structured override in the Feature Gate Lab can't be applied, the page now says why, and what to do about it. Before, the status stopped at "could not be applied" and the reason only went to the log. It now sits under the status as a warning line: the field this build doesn't have, the value that can't be copied, the list the override never named, or the type the catalog disagrees on, each with a next step. Translated into German, Spanish, Indonesian and Brazilian Portuguese alongside the English.

* The actions that appear when you hold a gate in the Feature Gate Lab fit the screen now. Reset, Disable, Enable and Cancel sat in a row that couldn't wrap, so at larger text sizes the last of them were squeezed down to a box too small for the word and the labels were cut. In German they don't fit at ordinary size either. They wrap onto a second line instead. Cancel is also no longer painted like Enable, so the action that just puts the selection down doesn't look like the one that writes to every gate in it.

* A boolean gate in the Feature Gate Lab has its own override switch now. Importing a profile brings its rules in with the overrides off, so a gate the file said should be true opened with the switch showing on, and the first tap turned it off and forced false. Two taps to get what the file asked for, and the wrong value was live in between. Turning an imported override on takes one tap, and the switch that says what to force is no longer the same one that says whether to force it.

* A download that was interrupted at the wrong moment no longer leaves an invisible half-saved entry in your gallery forever. The cleanup that was meant to find those gave up as soon as it saw a finished file of the same name, so anyone who had already saved a video called the same thing kept every leftover. It also could not find a leftover at all when the gallery had renamed it, which is what happens when the name is already taken. Both are fixed, and the filename a save reports back is now the one the file actually got.

* The diagnostic report now says what Ghost mode did. It stops TikTok telling other people you looked at a story or a profile, or that you are typing, and until now an export said nothing about any of that, so a report of missing follower counts could not be told from a page TikTok never asked about. The report names each of the three places it answered and what it answered, and says Ghost mode is in the build even on a run where none of them came up. It still names no creator.

* Settings, About now has a Licenses row. It shows the notices Hushfeed and the projects it was built on ask to be passed along, with the full licence a tap away. They were only ever in the repository before, which is no use to anyone holding a patched phone, and the projects this is built on ask that the notices reach that person too. The settings search finds it.

* **Hushfeed now needs Morphe Manager 1.30.0 or newer.** The bundle is built against patcher 1.13.0, which Manager 1.30.0 was the first stable release to ship, and Manager refuses a bundle built against a patcher newer than its own. On 1.29.0 the bundle will not load at all, so update Manager before the next release.

* The build classpath no longer carries a Bouncy Castle release with known advisories against it. Nothing here reaches the app on your phone, which is signed by your own Manager, but the version used to sign and assemble during a build sat inside two advisories and now does not.

* The block, hide and sound chips no longer sit over a creator's profile opened from the feed. Tapping a name or an avatar slides the profile in beside the feed rather than over it, and the feed's bottom navigation, still laid out a screen width to the left, kept telling Hushfeed the feed was showing. The chips were live there too, so a press blocked the video underneath rather than the creator on screen. They hide while the profile is up and come back when you swipe back to the feed.

* The same controls no longer sit over a story. Tapping an avatar with a ring opens the story viewer, which hides the feed rather than sliding it aside, and the controls stayed on top of it. A press there acted on the video you had been watching, not the person whose story was playing.

* Comment translation now tells the Hook status row what it found. The four places TikTok calls into it read fields of TikTok's own objects, and a release that renames one used to leave the switch on with nothing happening and nothing said. The row names the class and the field instead, and it travels in the exported diagnostic report.

* Settings rows show where the focus is. Moving through the list with a keyboard, a d-pad or switch access left nothing on screen to say which row you were on, because the only thing a row painted was a ripple, and a ripple draws focus at a fraction of its own strength. A focused row now carries an accent ring inside the card's corners, and so does the back button in the header. A press still looks like a press.

* A text field in settings shows which one you are typing into. Every field wore the same accent underline whether or not it had the cursor, which the Min and Max dialog made worst: two accent underlines and one caret to tell them apart. The field with the cursor keeps the accent and the rest sit quieter.

* A Feature Gate Lab override that fails to save no longer leaves the switch showing the value that was refused. The toast said it could not save while the screen carried on claiming the new value; the controls go back to what is actually stored.

## 0.32.0 (2026-09-15)

* Every control Hushfeed draws over the video answers a press and shows where the focus is. The four feed controls, the two actions on the daily hold, Undo, Clear all in the inbox and the sticker Save button used to paint the same thing pressed, focused or at rest, so a keyboard, a d-pad or switch access moved through them with nothing on screen saying so. Each one ripples under a finger now and carries a white ring while it holds focus.

* The settings screen's hand-built actions do the same. The Feature Gate Lab's view tabs, source tabs, Filter, its selection actions and the value picker, the creator editor's actions, the settings search box and the rows in the SIM preset and tab pickers were flat in every state. Tabbing through the Lab shows the focus moving now, a tap on a tab ripples, and the value picker has the frame that says it is a control. The preset and tab rows painted an opaque fill that covered the press highlight the list would have drawn; the fill sits under it now.

* A gate you have chosen in the Feature Gate Lab looks chosen. Selecting rows for an action changed nothing about them, so the count in the action bar was the only sign anything was picked. A chosen row now carries a tinted fill, an accent edge and a check mark at its start.

* The daily hold no longer reads itself out once a second. The whole panel was a live region and three of its lines were rewritten every tick, so TalkBack repeated the hold over the audio for as long as it stood. The panel is announced once when it appears, only the time remaining is live, and nothing is rewritten unless it changed.

* The daily budget label stays on the feed. It asked the loose question the block button asks, which counts a video opened from a profile grid or a search result and says nothing about the comment sheet, so opening the comments took the feed controls away and left the label sitting on top of the sheet. It now shows only when the Home tab is on screen and selected and nothing is covering it.

* The Region rows stop asking for a restart twice. Both summaries carried their own "and a restart" and then the shared restart sentence was added under it. Each says it once.

* The Region summaries name the switches they depend on by the titles those switches actually carry in German, Spanish, Indonesian and Brazilian Portuguese. A German phone told you to turn on "SIM-Details überschreiben" while the row above it was titled "SIM-Angaben überschreiben", and the other three tables had the same drift. A check now holds every summary that names another row to that row's title in every language.

* The Diagnostic tools description in Morphe Manager says Hushfeed rather than the project it was forked from, and says where the switches it adds live: under Diagnostics in Hushfeed settings.

* The README's settings captures were re-taken after the recent changes, and the page that shows a settings failure is captured in English rather than in the language of whichever phone took it last.

* The hidden creators editor keeps what you typed and says what is wrong under the box. Type a handle and press Save without pressing Add and the dialog used to close, then a message appeared over whatever was behind it, and the handle was gone. Adding an empty, duplicate or broken entry did the same thing over the open dialog. The reason now sits under the field it is about, the dialog stays open, and nothing is written until it can be.

* One sentence asks you to restart TikTok, not nine. The same screen used to say it four or five different ways, sometimes twice in view of each other, and each wording was its own thing to translate. Every row summary and every single-change message now says "Restart TikTok to apply this." Restoring, resetting or undoing settings, where several moved at once, says "Restart TikTok to apply all changes." Nothing else.

* The section rows on the settings screen say how many settings you have changed, not how many are on. The number was always a count of settings away from their default, and two of them arrive switched on, so turning one of those off read as having turned something on.

* Four patch descriptions in Morphe Manager no longer end in a stray space left behind when a sentence was cut, and two no longer carry a credit line in the text somebody reads while deciding whether to select the patch. The credit is in the README, where it has a link to follow.

* The release gate is now itself tested. The check that holds the README and the published index to the generated patch catalog runs on every push and before every release, and had never once been shown to refuse anything. It is now driven against a copy of the checkout with one fact moved at a time: an index naming another version, a patch count that is not the catalog's in either the index or the README, a README pointing at a Manager too old for the patcher, and a download link that answers nothing.

* Hook status speaks for the sensitive-warning switch. Turning those overlays off means writing one flag on a model TikTok owns, and if that model is renamed the switch still reads on while every warning stays exactly where it was, which looks the same as a video that was never flagged. The row now names the field and the model it looked in.

* The README and the Region page answer the three questions people keep asking. Downloads has always ignored the flag TikTok sets when a creator turns downloading off, and nothing said so. Region settings now says plainly what spoofing cannot change, which is your IP address, your account's history and the language you read in. And a patch run that sits at 24 or 25 percent forever is a memory problem with a known way through it, which the install steps now give.

* The daily budget rows and the feed tab picker are translated. Six Playback descriptions, the unit words beside their numbers and every tab name in both pickers had no entry in any table, so a German, Spanish, Indonesian or Brazilian phone showed them in English under a translated title. Both translation checks were blind to it, because a row's text is joined with its range and current value before anything sees it. The check now reads the wording from the row itself, where nothing has been joined to it yet. The feed tab names also read the same way as their siblings now: Nearby, Friends, LIVE, STEM and Drama and Series.

* The two country lists in the feed filter check what you type, and "UK" now works. Only from these countries took anything at all, and an entry that is not a country code matched no video, so one typo hid the whole feed with nothing on screen saying why. The row names the entry it cannot use before it saves, "UK" is read as the GB the videos carry, and a list saved before this check existed can no longer empty the feed either.

* Copying a sound link now cleans it the way copying a video link already did. TikTok's share URL for a sound carries the parameters that say who sent it, and the long press put it on the clipboard exactly as written, so the identifiers travelled with every shared sound. The link is stripped now and takes the custom share domain like the video link does. Both copied links are also marked sensitive, which they were not: they were the only clips the bundle wrote without that flag.

* The Not interested button no longer goes dead for the rest of the session. It marks itself busy before handing the request to the shared worker pool, and when that pool is full the request is refused and never runs, so nothing ever cleared the busy mark. The reader got one "Sending feedback" that never resolved and then a button that did nothing at all. A refused request now says so and leaves the button ready for the next tap.

* The App behavior page can be opened again on a bundle that carries only the launcher shortcuts patch. The row into that page asked a list of patches kept separately from the page's own, and the two had drifted by one: the shortcut switch was built, and nothing on the home screen led to it, so the settings search was the only way in. The page answers for itself now, and the test that sweeps one patch at a time covers it.

* The text, range and tab rows say when they need a restart, the way the switches already did. Nine of them carry restart-gated settings, the country lists, the five count filters and the two tab pickers, and said nothing about it, so a change that showed no effect looked like a hook that had stopped working. A test now walks every settings page and holds every row whose setting needs a restart to the sentence.

* The About row names the TikTok build as well as the Hushfeed version, and the settings search finds it. The row sat outside the search index with no key, so "version" and "hushfeed" both came back empty on the phones that showed it. Searching either now lands on the row, and the second question on every bug report, which TikTok the bundle was applied to, is answered on the same line.

* Diagnostics has a row for the failure messages. The switch behind them was on from the first release and had no row anywhere, so the only way to stop a message was to turn diagnostic logging off with it. Show failures on screen now sits under the logging switch and decides on its own whether a failure is put in front of you while logging is on. Off keeps failures in the report alone.

* The exported diagnostic report no longer names the creators you block, hide or follow. The block, hide and Not interested paths wrote the creator's display name into the log beside the toast that showed it, and every toast is written to the report as it is shown, so a report attached to a public bug had the names in it. Log lines now carry a pseudonym instead, the same one the follow report uses for the same account, and the name in a toast is marked so the export leaves it out in every language. Handles standing on their own are dropped too. Follow diagnostics phases are debug-level lines now; the refusal itself still reports at once.

* Double tap set to open comments now opens them. It pressed the comment button's click listener, which on the current app is a placeholder that does nothing while the real press is handled as a touch, so the double tap returned true and nothing opened. The press now goes through the comment assem's own icon-press method, the one TikTok's keyboard shortcut uses, with all of TikTok's own checks in front of it. Confirmed on the S22 on 46.2.3: do nothing leaves the like and the video alone, comments opens the sheet with the like untouched, and the default still likes.


## 0.31.0 (2026-09-14)

* The exported diagnostic report now says which feed filter route handled each list, whether or not diagnostic logging is on. Several routes can put a video on a profile page or in the feed, and an advert in a screenshot cannot say which one delivered it, so every ad report so far has needed a second round of questions. Each route now reports the lists it was handed, the videos in them and what it took out. A route that has never run has no line at all, which is the answer that was hardest to get before.


* Double-tap controls now reach the feed the app actually uses. Setting it to "do nothing" still liked the video, because the guard sat on the older feed panel and the current one never goes through it: its gesture listener holds the like component and calls it directly. Every route from a double tap to a like was traced on the app itself, and there are four of them, including the landscape player and the Friends tab. All four are guarded now. Two more classes carry the same method and neither can like anything, so they are left alone.


* Playback quality stops complaining about a model it cannot read. On some builds and accounts TikTok's video model getter hands back an empty string, and the quality picker parsed it anyway, failed, and put "Could not read the playback quality model" on screen once per video. It now hands back whatever it was given and leaves the quality to the app, which is what it did all along, without the message. The Hook status row names the getter that supplied the unusable model, so a diagnostic report says which one it was instead of the feed saying so repeatedly.


* Error messages from inside Hushfeed no longer appear over the feed unless diagnostic logging is on. They carry the name of the class that failed and the exception's own English text, past every translation the bundle ships, and on a path the feed runs one of them fired once per video. They still reach the log, the diagnostic buffer and the exported report, which is what a bug report needs, and the same message now shows at most once per run rather than queueing behind itself.

* A switch that needs TikTok restarted says so. Fifty settings do nothing until the app starts again and only thirty-four of them mentioned it, so sixteen switches moved and nothing happened, with nothing on screen explaining the gap. The sentence comes from the setting itself now, so it is on all fifty and cannot be forgotten on the next one added.

* The four controls Hushfeed draws on the feed, the budget label and the hold's release control now share one backdrop and one corner radius. They were built five separate times from the same two colors and then rounded three different ways, so a column of controls sitting on the same video read as three unrelated add-ons.

* The About row shows which version of Hushfeed is installed. It was only in the exported diagnostic report before, so there was no way to read it off the screen, and searching the settings for "version" found nothing.

* The Feature Gate Lab says which of the search and the filter emptied the list, and offers to clear the search when that is what did it. It used to blame the search either way, because the message was written once when the catalogue loaded. The gate details page's "no longer available" state now offers a way back to the Lab it tells you to refresh.

* When settings will not open, Try again comes first and is drawn in the accent. It was listed under Go back in the same weight and color, so the first thing offered was the way out.

* Save media on a sticker, the tap that starts the feed after a hold, and both actions on the settings recovery page are offered to a screen reader as buttons rather than as text. Save media also has a 48dp floor now, which it did not when the TikTok row it copies its size from was shorter.

* Four places spaced a row from the physical left edge instead of the start edge, so in a right-to-left layout the gap between a menu icon and its label, the gap before the chevron, the indent under a share action and the inset in the Lab's search row all stayed on the wrong side.

* Comment search takes its eight colors from the same palette as the rest of the settings screen instead of its own copies of them. It still works out the comment sheet's theme itself, because that is not always the system's.


* Ghost mode no longer closes the app when a story is opened. The old guard returned early from TikTok's story and profile reporters with a made-up null where the caller expected the lazy request it was about to enqueue or subscribe to, and the caller fell over on it. The same null was handed to the profile page's view model halfway through building the page. The guard now sits at each place a reporter is called and steps over the whole send, so the reporter is never called and the caller carries on with what it was doing. A reporter whose caller only checks for a suspended coroutine completes with nothing instead, and the typing indicator, which returns nothing, keeps its early return. A patch test walks the four caller shapes shared by 46.2.3, 46.7.3 and 46.8.3 with the guard answering both ways, and the patch refuses to apply to any chain it cannot follow to its send rather than guessing.

* New Playback setting, "Show what is left of the budget", off by default. A small label at the top of the feed shows the minutes or videos left of today's budget, whichever is closer to running out. Both budgets were previously only visible at their own edges: a reminder partway through, a notice when the day was spent, a hold if one was set. Between those you were guessing. The label appears only on the feed, goes away under the hold, changes at most once a minute, and is never read out on its own. A screen reader finds it in traversal and hears the value then.

* Reset position on a feed control now moves only that control. It used to re-place every control that had never been moved by hand, which meant resetting one of them could jump two others across the screen if the block button had been dragged since.

* Inbox Clear all says it is working on Android 10 and older too. The control's description is what a screen reader is given instead of its label, so changing the label alone left the whole eighteen second run announced as an ordinary disabled button. A heading TikTok rebuilds mid-run now also comes up saying the run is still going, instead of looking pressable while silently refusing.

* The four feed controls can now be moved with a screen reader. Each one offers Move up, Move down, Move left, Move right and Reset position, in the phone's language. A move shifts that control by its own width and stops at the screen edge, reset puts it back where it started, and neither touches the other three. The pointer long-press drag is unchanged, and an accessibility long-click is still refused because it has no release to end the gesture with.

* Inbox Clear all now shows what it is doing. Clearing up to 60 suggestions takes about eighteen seconds, and the control used to sit there looking pressable the whole time. It now reads as a button to screen readers, fades and refuses presses while a run is going, says "Clearing" as its state, and comes back on every ending: finished, nothing to clear, the 60 cap, the Inbox closing, or a dismissal that failed. A failure says how many accounts it got through before it stopped, and the run can be started again straight away. Every outcome is announced as well as shown.

* Robolectric tests now use Bouncy Castle 1.85.2 instead of 1.81. Every TikTok extension test inspects the resolved dependency graph first, and Gradle's reviewed checksums no longer accept the vulnerable jar.

* Feature Gate Recorder copies now use Android's sensitive clipboard flag while keeping the existing success, large-report and failure messages. Empty reports remain safe to copy, and reports above 60,000 characters still require Save JSON without replacing the clipboard.

* Settings pages now replace partial content with translated Back and Retry actions when loading fails. A failed preference update restores the typed saved value, dependent controls and default-value storage on the main thread, then reports one translated result. Nested recovery callbacks keep the outer update locked, and restart-required settings report success only after the complete update succeeds.

* Comment search now shows a translated result count below the field and explains when nothing matches. The polite status follows scrolling, recycled rows and cached sheet reattachment without moving focus. Turning search back on restores row tracking even when TikTok does not bind the rows again.

* Feature Gate Lab messages now stay in the selected language, including errors and current state text. Block and unblock results do too. Gate keys, raw type spelling, values and creator identifiers remain unchanged.

* Text and number settings, download destination dialogs and Feature Gate object fields now give screen readers one named editor. The spoken node keeps the current value, required keyboard and disabled state without repeating the visible label.

* Caption and creator filters now parse unchanged lists once per stored value instead of once per video. Feed-rule lists accept up to 10,000 entries or 256 KB, and oversized dialog edits or imports stay out of storage with a translated explanation.

* Downloads with a missing or malformed size header now recheck free space while streaming. They stop and remove partial media before reaching the 32 MB floor, with another 8 MB kept for publication.

* Rapid Feature Gate detail edits now save in tap order. Only the newest result can update the screen, and one Undo returns the whole burst to the value that was present before the first tap.

* Settings backup, restore, reset and Feature Gate Lab changes no longer stay locked when the shared worker queue is full. Rejected Lab switches return to their stored position so the next tap retries the change, and a translated message asks you to try again.

* The Add Hushfeed links now use the encoded repository slug. The install steps also include a manual Manager path for browsers that refuse to open other apps. The browser button, source download and Manager 1.29.0 and 1.30.0 flows were exercised on the S22.

* Remove feed ads now catches videos carrying TikTok's Creator earns commission disclosure. It reads the structured anchor label rather than matching visible English text, and malformed or unrelated anchor data stays in the feed.

* Comment tools can now remove TikTok's polls from the comment sheet before they are drawn. A missing or changed poll model leaves comments working and identifies the broken contract in Hook status.

* The block, local-hide, sound and Not interested controls now disappear when TikTok's comment sheet covers the feed. The local-hide and sound buttons have their own switches, and each visible control can be moved and remembered on its own. Enabling local hide after the controls attach keeps it in its own slot instead of covering the sound button.


* Eight optional TikTok optimizer patches from Kveld are now built into Hushfeed. The four resource patches validate complete path and SHA-256 profiles before emptying language, creator, LIVE, C2PA or card-scanner assets. The startup, network, Fresco and update patches use exact reviewed method contracts, stay off by default and describe their feature tradeoffs. Disable telemetry also covers TikTok's two Npth startup tasks behind its existing switch. The pre-push preparation check can keep the published 71-patch index intact while this unreleased catalog grows at the same version. Strict publication checks still reject the mismatch.

* Media downloads now validate the original address and every redirect. They allow only public HTTPS destinations with no embedded credentials, stop redirect loops after five hops, recheck DNS before connecting, and remove partial files when a destination or body is refused.

* Right-column counts now follow both parts of TikTok's feed layout: the outer count row and the numeric text inside it. Layout variants that replace the row can no longer leave like, comment, favorite or share counts visible, and turning the switch off restores only the views Hushfeed hid.

* Hide inbox stories now responds without restarting TikTok. It hides only the story tray, restores recycled rows when they change purpose, and shares one live Inbox observer with Hide inbox items when both patches are selected.

* Remove feed ads now recognizes TikTok's raw auction metadata even when both native Boolean ad flags are false. The shared check covers response, cache, Following, Friends, profile, search and late-insertion feeds while leaving ordinary paid-partnership posts alone.

* Share sheet confirmation now handles every click path, including accessibility actions and keyboard input. It follows the recipient's account or conversation ID. Reusing a row or letting the timer expire resets the check, and TikTok's original row highlight comes back. If the confirmation setup or setting read fails, the tap is stopped and an older confirmation is forgotten. Turning confirmation off restores normal sending even if an old row highlight cannot be cleared.

* Feature Gate Lab now checks its 1,024-rule limit before writing a change or importing a file. Reset all Lab data can recover an older oversized store without clearing other Hushfeed settings.

* Settings Undo now recognizes an interrupted current or legacy undo write when only its recovery file remains. It always prefers the current Hushfeed copy, and the next verified snapshot moves storage off the old Metra filename.

* Injected-register verification now requires identical Android verifier message counts from clean and patched APKs. Its static check also rejects removed host methods and DEX files unless an exact reviewed removal is listed beside the verifier.

* Device verification now removes each uploaded APK and its generated ART files after every result, including failed uploads and disconnected runs. Cleanup errors are reported without replacing the verification failure that caused them.

* Session budget recovery now validates the whole persisted record before making any of it live. Damaged fields and invalid shapes reset to clean current-day values and are rewritten, while historical five-field records and the current nine-field format keep their exact meaning.

## 0.30.2 (2026-09-13)

* GIF conversion now has separate deadline regressions for its color-precision, palette and frame-encoding passes. Each check has to stop before the second frame, so losing one cannot hide behind an earlier pass.

* Logger keeps a failed message builder contained even when the thrown object also breaks its own `toString()` or `getMessage()`. The emergency line falls back to fixed text and the original hook can keep running.

* Comment tools now resolves every native anchor, reply model, field and register before it changes the APK. If a later TikTok build makes the reply row ambiguous, patching fails without leaving the settings flag or dislike redirect behind.

* The obfuscated identity audit now records Java binary class names such as `X.0GSy`, as well as smali descriptors. Exact token boundaries keep longer names and ordinary Java text from being counted, and a regression proves a new `Class.forName` literal stops the build.

* Patch result checks now accept dependency rows declared by a selected patch while still rejecting a missing root or any duplicate or unrelated row. Device patching and fixture checks use the rule, as does heap measurement.

* Cached model reflection now finds public methods inherited from interfaces. Follow diagnostics uses the required lookup for a request path, so a future TikTok rename appears in Hook status instead of making every path look unknown.

* Video fitting now hands a changed center gravity back to Android so the view is laid out again. The story path forgets its fitted result after both offset reads, and its tests now prove the feed and story paths independently read an uncopyable result.

* Lazy AB gate discovery now follows one integer register move back to the factory number, including a second four-instruction lookback. A merged-lambda entry point must switch on its own integer `$t` field, so an unrelated field and switch cannot make a decoy class look like the requested gate.

* Passing a Java directory without `bin/java.exe` or `bin/java` now stops with that directory in the error. It can no longer ignore the explicit choice and run a different Java from `PATH`. Java discovery also works in Windows PowerShell, where the normal `java -version` banner arrives on the error stream.

* Device replacement now checks whether TikTok is installed before trying to remove it, so a clean phone proceeds to installation. Device patching, fixture verification, heap checks and release validation all read the target package and version from the generated patch catalog.

* CAPTCHA patch validation now follows request and callback methods inherited from superclasses or interfaces. The risk-control hook also refuses a static `execute` method because its injected parameter registers require an instance receiver.

* Settings journal recovery now has direct regression coverage for a valid record that storage refuses to apply. The test requires the failed recovery notice, retains the record for diagnostics and confirms that the next settings change can start.

* Each unreadable settings journal now gets its own recovery notice. Its fallback identity includes the actual file path, length and modification time, so another damaged record at the same path is not hidden for the rest of that process.

* A settings journal that was recovered successfully keeps that result when only deletion of the journal fails. The record is set aside for diagnostics, while the notice still reports recovered or already completed settings.

* The release check now ties the README's minimum Morphe Manager version to a `manager-floor` value beside the patcher pin. Device-only signing helpers read their password from `HUSHFEED_SIDELOAD_KEYSTORE_PASSWORD`, retain `sideload` as the documented local test-key fallback, and keep the value out of child process command lines.

* The README patch table now uses the same descriptions Morphe Manager reads from the shipped catalog. A regression checks every name and description, so changing either side cannot leave the project page describing a different feature.

* Patch failures now name the selector or method contract that changed instead of ending in a collection or null crash. The offline option hook requires the exact six-register enum constructor it reads. Story downloads require both bind methods, and the settings row reserves low registers for its plain invokes. Region spoof keeps the getter's documented first-field rule. Screen-capture patching no longer writes a count to standard output.

* The release gate now checks the published bundle against the version tag during the final index push. The index is committed after the artifact exists, so comparing the bundle to that later commit rejected a correct release.

## 0.30.1 (2026-09-12)

* TikTok's own Photo Mode save now gives every image its own `{index}` number instead of naming the whole slideshow as image 1. This also prevents later photos replacing the first one on Android 6 through 9. Animated WebP to GIF conversion now budgets the canvas and decoded frame alongside the stored frame pixels, which cuts the worst pixel allocation from about 100 MiB to 32 MiB before encoder overhead. Turning off Keep captions in clear display removes its overlay and layout observer immediately. Media jobs keep their two minute deadline without carrying a cancel path that no shipped control could call.

* Creator identity now uses the same canonical value for equality and hash collections. Fire-and-forget background and main-thread callbacks report every failure instead of letting an Error escape into TikTok. Android API checks now cover the full shared and settings source rather than being disabled for two whole files, the TikTok stub matches the app's API 23 floor and has its own namespace, and artifact verification rejects any DEX payload with no classes.

* Silent reflection failures now reach Hook status for CAPTCHA account checks, external browser handoff, sticker source adapters and story saves. Each feature keeps its existing fallback, while a renamed required class, method or field identifies the affected family and member in Diagnostics.

* The dark and light Included diagnostics screenshots now come from the shipped preference. Both show its eight real choices and Apply and Cancel actions. The capture test rejects a missing choice or the return of the invented Done button.

* The Feature Gate Lab filter now uses the same themed radio rows as the other settings pickers. Rows stay fully readable while selecting several gates. Exporting before values have loaded says why it cannot start, and a selected import keeps going if the Lab closes while its file is being read. The Lab itself now appears when its title or description is entered in Settings search.

* Numeric dialogs let long descriptions scroll without squeezing out the field, and an empty number stays open with a clear explanation. The sticker save button follows the current text colors when TikTok gives it no text button to copy. Clearing diagnostic data can be undone with the next tap, including buffered events, saved crashes and hook findings.

* Feature Gate Lab saves now confirm when they finish, and disabled values have a visible muted state. Its custom actions are announced as buttons, source tabs report the selected tab from the focused control, and filtered lists in the Lab and settings announce their result count. Creator removal says which entry was removed and moves focus to the next action. Number fields now carry a hint, and custom dialog titles are marked as headings for screen readers.

* Hooks that change a value as TikTok returns it now keep the return's branch label on the hook. A direct jump to that return can no longer skip Hushfeed's filter, setting override, diagnostic callback or UI attachment. The same rule now covers every current return hook, including ones added after the original audit.

* Settings no longer unpacks the APK just to find the Hushfeed row's gear icon. The patch reads the icon from TikTok's own Ad Browser settings action, following the method that the stable icon renderer calls. Ordinary patch jobs can now stay in bytecode-only mode. The full resource rewrite still runs when the optional AMOLED theme is selected.

* Feed filtering follows TikTok's rebuilt cache delivery on 46.7.3 and 46.8.3. Cached videos now pass through the same filters before either new callback wrapper sees them, including the local seen-video history. The older 46.2.3 chain stays supported. A rejected reach-bottom cache result is also marked unsuccessful, so TikTok asks the next source for a video instead of treating the rejected one as delivered. The friend recommendation-card selector now tolerates TikTok swapping its String and List parameters, and the Tako button selector follows stable view behavior instead of its changing method name.

* Hide quick comment reactions works on TikTok 46.8.3 after TikTok removed the experiment the patch used to change. The reaction row still exists, but an Aweme check now decides whether to show it. The patch follows the row itself and applies the setting to every native visibility change, which also keeps 46.2.3 and 46.7.3 working without their old experiment name.

* The project page now opens with a 1600 by 900 hero built around the approved H and current native settings screens. The artwork carries no release number, so a routine version bump cannot make it stale.

* The README puts the Morphe source link, latest bundle, settings tour and patch list near the top. Its feature overview is shorter, the exact supported TikTok build is harder to miss, and the release link points at the current bundle.

* The previous header, both finished hero layouts, README-width previews, fresh offscreen screenshots and rejected mark studies now live in the marketing concept archive. A regression test keeps the selected hero first, prevents a second copy, checks its dimensions and locks the approved H to the supplied file.

## 0.30.0 (2026-09-10)

* Fit the video to the screen now works on the For You feed. The feed cell never sized its video through the method the patch hooked; it hands the size to a helper of its own, and that helper is what the patch reaches now, on every build seen. A fitted video is handed back as a copy of TikTok's own answer, so the size the feed applies and the size it checks against are the same one. The story cell's own path is still covered, and the copy it keeps is looked up by the object rather than by its numbers, which a size change had moved out from under.

* Fit the video to the screen no longer writes a size of nothing into a story when it can't read the video's size. On every path where it has nothing to fit, it leaves TikTok's own numbers alone, the way it did before the feed rework. The patch also refuses a build where either feed helper it hooks has a twin, instead of hooking whichever one it met first, and checks the size getters and the copy method the feed path relies on before it writes anything. With the switch off, the feed skips the size lookups altogether.

* Anchors that find a setting behind a lazily read value no longer skip a class that carries two methods of the shape they were looking for. Before, such a class was passed over as if it read some other key, and the failure said no class read the key at all. The walk through R8's merged lambda groups also follows entry points that take an argument, reads every no-argument method of a lambda class rather than the first, takes the constant from the register the factory call actually reads, and answers only from the switch that opens the dispatcher.

* A settings journal that can't be read or applied is set aside instead of being left in place. Left there, every later settings change, Undo and Restore included, was refused with a notice telling you to use Undo or Restore. The notice now says what happened. The lock that guards the journal is also released through a finally block, so an out-of-memory error during recovery can't leave every later change waiting forever.

* Twelve toasts and one dialog in the Feature Gate Lab and the diagnostics export reached the reader in English on a translated phone, several of them branded for the shared library rather than for Hushfeed, and two carried an exception's own text. All of them go through the translation table now. The Undo entry says there is nothing to undo instead of showing the path of a file that doesn't exist, and an import that accepted nothing no longer offers an Undo that would revert the previous Lab change.

* The creator list dialog saves a handle that was typed into the box and never added with the button. It was dropped without a word.

* The free-space check before a save no longer stands down when the destination folder doesn't exist yet, which is exactly the first save into it. A crash report cut at the size ceiling now says so, at the top as well as where it stops, and is cut on a character boundary rather than in the middle of one. Converting a sticker to GIF checks the job's deadline once per frame, while it decodes and again while it encodes, the way the MP4 path does, so a small canvas with tens of thousands of frames can't hold a media worker for good. A muxer that fails mid-copy no longer replaces the real error with its own complaint on release.

* A log message that fails while being built, or a log line that can't be written, no longer throws out of the hook that was logging, into TikTok. The follow diagnostics path looks up the request's path through the cached reflection helper rather than an uncached lookup on every network request.

* Patches refuse more of the builds they can't patch, by name, rather than applying and doing nothing or shipping an instruction a phone's verifier rejects: every injection that writes a scratch register at the start of a method checks that the method has a local to write; every call that names a register read off a return uses the range form; the quick reactions gate reads its return register off each return instead of assuming v0; follow diagnostics counts its hooks and fails when a rename leaves one unhooked; the photo download anchor no longer matches the lookup method beside it; the risk-control CAPTCHA patch checks the request and callback shapes it calls; and a missing instruction is reported with the method it was missing from.

* Follow diagnostics checks all three of its hooks before writing any of them. A build that renamed one used to fail the patch with the other two already written into the app.

* Resume videos after scrolling no longer writes three of TikTok's internal class names into the code it adds. Those names only mean the right thing on 46.2.3. On a newer TikTok they belong to other classes, so the patch applied without complaint there and the first video played to the end with the switch on would have stopped the app. It now reads where TikTok keeps its playback positions off TikTok's own code, and refuses a build where that doesn't add up.

* Comment tools reads the reply row's model off TikTok's own code too, instead of naming it. The search box above the comments uses that model to keep a collapsed reply row collapsed, and three of the four names it needs are different on a newer TikTok.

* The thumbs down that Comment tools turns into a block button is found by what it does now. TikTok installs the like and the dislike touch handlers back to back, and the patch used to take the second of the two by the name of the view it sat on. It now follows each handler to the code that runs on a touch and takes the one that asks whether the comment is disliked, so the block gesture can't end up on the like button if the two ever swap places. The same change lets Comment tools apply to TikTok 46.7.3 and 46.8.3, where it used to fail.

* Custom offline videos limit finds TikTok's lists of offline choices through the offline page that reads them, instead of by the name the class had in 46.2.3. Newer builds keep four lists instead of two, and the custom limit is added to every one of them, so the patch applies to TikTok 46.7.3 and 46.8.3 as well.

* The Hook status row in Hushfeed's debug settings says so when a build has renamed the bottom navigation tabs. The block button relies on the Home tab to tell the feed from other screens, and on a build without it the button quietly stopped hiding itself off the feed.

* Search features, Allow Duet and Stitch and Open links in external browser no longer refuse a build just because the value they read sits in a high register. They use the instruction forms that reach it.

* A crash report that was being written when the app died is read back from the last whole copy. It used to look as though no crash had been saved.

* The included diagnostics picker won't apply with every kind cleared. It used to save that as all events and then say it included all of them.

* The Feature Gate Lab says why it turned down a loaded-values file: it's from another TikTok version, it isn't that kind of file, it has no values in it, or it has more than the Lab takes at once. It used to call every one of them invalid or too large.

* Automatic video advance and Comment sort controls override the setting they read by following the setting's key to the lookup it is handed to. They used to take the first answer after the key, which on a build with another call in between would have been some other value.

* A settings backup carrying more Feature Gate Lab rules than the Lab keeps is refused, and the refusal says so. A hand-edited one used to restore, and after that every backup, every Reset and every Lab change failed because the next copy was too large to write.

* The pre-push check runs the patch module's tests as well as the runtime ones, and treats the version catalog, the settings script, the dependency verification file and the Gradle wrapper as release facts. A push touching only one of those ran no gate at all. A README edit on a clean checkout is no longer blocked by a release check that wanted a built bundle it had just said it didn't need.

* The device scripts read as success when adb refused an install, chose the clean APK by file size, could carry one dex2oat exit code over to the next run, left gigabytes of unpacked APK behind, and wrote an empty screenshot when the capture failed. Each of those is fixed. The verification probe compiles again and holds its broadcasts to the DUMP permission, which the shell has and an ordinary app can only be given over adb.

* The register check keeps its report when it fails. Run without a report path, it named the report in its FAIL line and then deleted the folder the report was in.

* The README's Patches heading renders on GitHub again; a stray line break tag had swallowed it into body text. The bug report template asks for the phone and its Android version, and its example names a Manager release that can load this bundle. The split-view width setting says dp, which is what it compares against, instead of pixels. The Feature Gate Lab no longer says "No gates match" under "Loading" before it has looked, every switch on its detail page has a name for a screen reader, its page title follows the font scale like every other page, the share checklist's boxes take the theme, and the greyed Undo row says why it's greyed.

## 0.29.0 (2026-09-10)

* A new switch empties the menu that opens when you press and hold TikTok's icon on the home screen. Those entries are not declared anywhere in the app, TikTok builds them while it runs, and it only rewrites them when it notices a difference. So the switch takes away what is already published and answers the handover that would publish more. Turning it off asks TikTok to build them again. Tapping the icon still opens the app, and a shortcut you pinned to a home screen yourself is left alone.

* The v0.28.0 download has been replaced. The bundle pins a build stamp to the commit it was built from, so that anyone can rebuild it and check the published checksum against their own, and that file was built a couple of commits before the release it shipped as. Its patches were the right ones, entry for entry; only the stamp was wrong. The release check now reads the stamp back and refuses a bundle that was not built from the commit being released.

* Everything the patches inject is now checked against the register count of the method it lands in, and against the Android runtime's own verifier on a phone. A patch that writes into a register a method never declared assembles cleanly, applies cleanly, and fails only on a device; nothing here does that.

## 0.28.0 (2026-09-10)

* Automatic video advance now works from a cold start. Two things stood in the way. TikTok builds its auto scroll component only once somebody opens the video panel and asks for it by hand, so with the setting already on, a fresh launch had nothing to work with. And the check for whether the feed was on screen asked TikTok's auto scroll indicator about itself, which TikTok keeps hidden until scrolling is already running, so the answer was always no. With the setting on, the component is now built alongside the ones TikTok always builds, and the feed it sits in is what answers for being on screen. With the setting off, TikTok's own choice is left alone. Automatic advance also looks again when a video ends rather than staying down for the rest of the session, so changing the session limit or coming back to the feed picks it up again without restarting TikTok.

* Changing the auto-advance session limit now starts a fresh count on the same feed. The new session can count its current video and show its own stop notice. Saving the same limit, changing another setting or returning from settings keeps the existing count.

* A final playback report can arrive before TikTok applies a daily hold's queued pause. That report now keeps the matching resume ready for audio focus to return. Playback after an observed pause still releases that ownership.

* A daily hold now keeps its paused video ready when another app owns audio focus at expiry. A later native focus grant can resume that same video once, provided its feed is still visible. A reported independent resume gives up that ownership, so a later pause won't be undone.

* Profile-picture saves now try TikTok's largest image before the medium and smaller variants. The previous priority picked a 300-pixel image even when the current profile supplied a 1080-pixel original. Current-profile ownership and secure fallback URLs are preserved.

* Long-press actions now run from the current feed's coordinate callback as well as its older gesture listener. The patch keeps TikTok's own timer and menu coordinates, and hands the gesture back when the chosen action doesn't handle it.

* Edge seeking now converts the requested position into the percentage TikTok's player expects. Its position, video identity and duration checks still use milliseconds. The player fixtures were corrected to use the native conversion, which exposed this mismatch.

* Turning comment search off removes its box from an already open comment sheet and restores the rows it hid. Turning it back on works with those same loaded comments, while rows TikTok collapsed keep their native state.

* Selected patches now activate on app launch, before their first runtime hook. Opening Hushfeed settings is no longer needed to turn them on, including search controls used before that page opens.

* Settings changes now survive an older settings page remaining open. Each page reads the saved choice before refreshing its controls, so an old switch or text field can't undo a newer choice.

* Custom long-press actions now take precedence over TikTok's 2x edge hold, including seeking by the chosen distance. The default keeps TikTok's behavior.

* Hiding search suggestions now also covers cached recommendations and search-page returns. Your search history stays available.

* The comment-sort description now explains that media and creator filters depend on the post's native availability flags. Device checks confirmed those optional categories and preserved the stock menu after disabling the switch.

* Profile-picture saving now handles the current profile header and resolves the picture from the pressed component. Story long presses reach the native child that consumes the gesture and save its current story, even when the outer view holds a collection. Turning either option off keeps the native gesture.

* Comment search now hides reply controls with their nonmatching parent comments. Clearing search restores the rows. Turning search off also releases its saved heights and visibility during native rebinding, with either comment-blocking setting, while preserving rows TikTok hid itself.

* Follow readback now recognizes the modern profile response and keeps each relationship state with its own account identity. A reported zero remains zero; conflicting states stay unclear. Diagnostics can report a mismatch after an accepted follow without guessing its cause.

* Daily-budget holds pause the current native player and resume only the player they held, while its feed is visible and audio focus permits playback. Holds survive settings returns and activity recreation. Their lower edge follows the actual tab row, including the system navigation gap, so Home and messages remain tappable.

* Enabling the block or Not interested button now attaches it to the current creator immediately. Disabling the last button removes the controls. A daily-budget hold keeps those controls hidden while the feed is covered.

* The phone helper rejects a log query without its required filter. That usage error no longer exits successfully after printing an error.

* The phone helper reports failed activity, log and frame-stat queries instead of hiding their exit status behind output filters. A screenshot no longer claims success when its foreground check fails.

* Changing font size or navigation mode keeps the Hushfeed settings page you were using. The restored page reuses its original container, and Back still returns through the pages you opened.

* Follow diagnostics no longer injects a String logger over integer arguments in TikTok's detailed follow caller. Both direct follow methods are covered inside their shared native API; the separate stream path keeps its own hook. Skipped and failed requests can't inherit an earlier diagnostic ID. Account pseudonyms now use keyed SHA-256 instead of a reversible short hash.

* New regressions press the installed search, Hook status and About controls, render the block symbol, and load all four generated gate catalogs. Caption checks drive real pre-draw callbacks through detach and activity replacement. Seen-history checks exercise initial loading, expired SQL records and the 200th progress-write cleanup.

* Comment blocking recovers when the worker queue is full instead of leaving the button busy. Turning it off restores the original dislike touch handler and the actual comment cell's appearance. A press already started as a block can't become a native dislike, and discarded cells can be collected. Rebinding a row during a press also keeps that release away from a cancelled native gesture.

* On Android 6 through 9, a profile-picture long press explains when storage permission prevents saving. Granting permission lets the same picture save. The message is translated into all four supported languages.

* Saving a video without sound preserves its rotation metadata before the muxer starts. Tests also check sample timestamps, flags and cancellation without deleting the input.

* Native GIPHY sticker URLs now obey the same HTTPS restriction as other sticker sources. Rebinding the save button to an invalid source can't leave the previous sticker attached.

* Story saving no longer keeps discarded story screens alive through its owner index. A live or rebound story still resolves its own media; a missing owner reports that the story is unavailable.

* An MP4 sticker that fails during graphics setup releases its encoder surface and graphics resources. Cleanup still runs if another release step fails, and the original error remains available.

* The two long-press copy choices now copy the current video or sound link. They were wired to double tap, whose settings never offered them. Default double tap is unchanged.

* Turning Inbox hide and expansion options off now preserves TikTok's own decisions. Suggested accounts and stories aren't forced into otherwise unavailable layouts, and a list TikTok already expanded stays expanded.

* Repeated taps on Inbox's Clear all control keep one paced run. Failed dismissals and a closing screen release the control so it can be used again.

* Enabling or saving a Feature Gate Lab override keeps populated arrays intact, including arrays loaded from TikTok. An empty default no longer replaces the edited value.

* Native graphics tests serialize font initialization across Android sandboxes. Graphics errors still fail the run, and every tested Android version remains enabled.

* Feed tests now run all five count ranges through real responses, with lower and upper boundaries, missing counts and disabled settings. The content fixtures also fail if the runtime catches an unstubbed getter, so an incomplete fixture can't quietly pass.

- Follow diagnostics now recognizes the same real follow write routes as the CAPTCHA gate, including nearby follows and follower removals. Diagnostic requests stay bounded after the session limit while refusal notices still work.

* The settings screen uses TikTok's theme before painting behind the system bars. Light TikTok on a dark phone no longer leaves the clock and battery on a black strip, and the reverse combination is covered too.

* The device helper starts correctly in Bash and refuses any serial except the S22 test phone. Failed device commands stop the step before it reports success.

* The oversized animated-sticker check now closes its test file on Windows. It still rejects the canvas before allocation and checks the rejection reason.

## 0.27.0 (2026-09-09)

* The settings screens are done being half English. Around eighty strings still went out in English whatever your phone was set to, nearly all of them in the Feature Gate Lab: the gate details page top to bottom, both override switches and the sentences under them, the overflow menu, the filter, the three buttons that reset or force a selection, and nineteen of its messages. The close button on the Lab's search box and the three buttons under the tab picker went with them. All of it is in the four tables now.

* Two of the Lab's lines count things, and they were built from a verb, a number and a couple of tails. No table row can hold half a sentence, and the plural rule of the language never got a say. Those are whole sentences now with the counts as placeholders, and so are the export count and the four-part import summary.

* The list under the diagnostics picker reads correctly in every language. It was "Includes downloads, errors events.", lower-cased from labels that every table capitalises, which suits English and nothing else. The list comes after a colon now: "Includes these events: Downloads, Errors".

* An undo of a settings backup says it's an undo. If the copy it put back held Feature Gate Lab rules for another TikTok build, the line on screen said your settings had been restored, and that's a different thing.

* Thirteen wrong translations. Brazilian Portuguese said to restart TikTok "para valer", which means for real rather than to take effect. German and Indonesian pointed at two settings by names those settings don't carry, and both called a video's caption a subtitle. Spanish and Portuguese write maximum as "máx.", and ten rows had lost the period that belongs to the word.

* The README named two patches by names they lost in 0.26.0, so looking either one up in Morphe Manager found nothing. The 0.26.0 notes also said seven patches were renamed when ten were, and gave the wrong number for how long a caption problem goes unreported.

* Four of the checks meant to catch all of this were letting it through themselves, and each now has its own failing case pinned in front of it, because a check that has only ever seen code it passes proves nothing. A patch-time helper that overrides the result of a call reads what an instruction writes more carefully too: five comparison opcodes were in no write set at all, and a conversion away from a long was read as though its answer took two registers.

## 0.26.0 (2026-09-09)

* The last English left on the settings screen is translated. The diagnostics picker with its eight kinds of event, the line you see after saving any of the fifty settings that ask for a restart, the message when diagnostic data is cleared, and every line of the hook status report. These live in code shared with other bundles that carry no translations at all, so they could not simply be wrapped: the shared classes ask this bundle for the words and fall back to English for anyone else. The report line was five pieces glued together, which no translation can hold, and is one sentence now.

* Thirteen more strings in the Feature Gate Lab are translated: the screen titles, the two warnings about what an override can and cannot do, the empty and loading states, and the reset action. They had been going out in English because the check that catches this looks at what is handed to a view, and these went through a helper first. The check follows the helper now.

* One word for one thing across the settings screens. The strip down the right of a video is the right column everywhere, not the action bar in one row and the action rail in the next. LIVE is written the way TikTok writes it. Eleven ways of saying "restart TikTok" are now one. A save that fails says so in one shape and tells you what to try. Favourite is spelled the American way, like the App behavior section it sits under. And nine patches were renamed to match the row they add, so a patch you applied by name can be found by that name in the settings: Skip content warnings, Fit the video to the screen, Keep the screen's refresh rate, Use non-personalized search, Show LIVE search, Show the progress bar, Show the progress bar thumbnail, Disable the long press quick share and Disable the long press repost. If you had any of those selected, select them again after updating.

* A pass over the words on the settings screens. Photo posts are called photo posts rather than "image video", which is TikTok's own internal name. The region rows talk about the region TikTok reports instead of "region getters". The auto-advance limit lost sixty words about prefetches and component lifecycles and says what it counts. A restore, a reset and an undo say which of the three just happened, rather than all three saying "Settings saved". Both "picker is not available" messages say what to do instead. The ghost mode summary got the word it was missing, and the file name help points at a row that exists. In the patch list, "Hide BdTuring CAPTCHA popups" is now "Hide the risk control CAPTCHA"; BdTuring is ByteDance's name for the service and it stays in the description.

* The dialogs that were still in English are not. The SIM country picker, the tab pickers and their help text, the Feature Gate Lab from its search box to its selection count, the gate editor with its value hints and status lines, and what a screen reader is told about all of them. Thirty-five more strings in German, Indonesian, Spanish and Brazilian Portuguese. Two of them had a German row all along and never asked for it, which is the sort of thing a check catches and reading does not, so there is a check now: text handed straight to a view in English fails the build.

* The daily budget costs less to keep. Working out which day it is used to read the device's timezone on every frame the player reported, and on Android that hands back a copy each time. It now listens for the timezone changing instead, which is the one moment the answer can be wrong, so the check on the hot path is two comparisons.

* One line of the settings screen was still in English on a translated phone: the summary under "Start today over" after you have tapped it. It is translated in all four languages now, and the check that catches this kind of gap taps the row itself rather than waiting for it to be found by accident.

* Hook status catches the other way the caption settings can go quiet. It already reported an id this build does not have. Now it also reports an id the build does have that has been handed to some other view, which is the likelier of the two, and which used to leave the caption size and background doing nothing while the row said everything was fine. It takes twenty renders of a container holding a caption view before that is called a problem, and forty for a container that holds neither, because TikTok's own render method returns early often and an empty container is not a broken build.

* The little "2 on" numbers on the settings menu mean what they say now. Each one counts the settings on the page behind it that you have moved off their default, worked out from the page itself rather than from a list kept beside it. That list had drifted: it named 17 of the 34 settings on the Feed filter page, so nine switches there changed nothing, and it counted switches that ship on as things you had turned on, which is why a fresh install showed "Comments and translation, 3 on" before you had touched anything. The numbers also move while you use the screen. Turn three filters on, press back, and the count is three; it used to be whatever it was when you opened settings.

* The settings screen speaks Spanish and Brazilian Portuguese. Both tables carry all 687 strings, so a phone set to either language gets the whole screen rather than a half translated one. Neither has been read by a native speaker yet. They were written here, against the English, and corrections are welcome: each language is one file under extensions/tiktok/src/main/l10n and a pull request against it needs nothing else.

* Two switches for a feed that plays when nobody is watching it. "Quieten the feed while comments are open" takes the sound the moment a comment sheet opens and hands it back when it closes. "Do not start the feed on returning" holds the feed after you come back to the app until you tap once, and leaves the tab bar alone so messages, a profile and search are still one tap away. Both are off by default. Neither presses a pause button, because there isn't one to press: they ask for the audio focus, the way the session hold does, which is how one app tells another to stop.

* You can see the hold coming now. "Fade the feed out before the hold" is off by default; switched on, the feed dims over the last three quarters of a minute of a time budget, most of it in the final half minute, and the last shade of the fade is the shade of the hold itself, so there is no jump. It needs a budget in minutes and a hold to lead into, since a budget counted in videos has no time left to follow and a fade towards nothing is just a dark feed, and it does nothing at all if you have turned system animations off. It takes no touches and a screen reader is told nothing until the hold speaks for itself.

* A value a settings dialog will not take no longer closes the dialog first. Type a creator pattern that will not compile, a smallest larger than the largest, or a folder Android will not write to, and the dialog stays where it is with what you typed still in it and the reason under the box. Change a budget row while today's budget is locked and the dialog stays put too, though that refusal is about the day rather than the field, so it is still said in a line at the bottom of the screen. Before this all three closed, threw the text away and put the reason in a toast over whatever was behind, so you reopened the row and typed it again.

* Small things across the settings screens. "Add" in the hidden creators dialog is flat like the Cancel and Save below it, instead of the one raised button in the app, and an empty list says so where the list is rather than under a blank band of it. "Reset to loaded" in the tab pickers ticks every row and leaves the dialog open, so pressing it to see what it does no longer saves and closes. Rows say milliseconds, pixels and points instead of ms, dp and sp. Clearing diagnostics says that it also resets the hook status. The SIM switch stops promising operator fields on a build that does not have them. And blocking a creator twice says the same thing from both places it can be said.

* At a large text size the settings page shows the page, not just its title. A page called "Kommentare und Ubersetzung" took five lines and most of the screen at 2x text, and the first row of the page was below the fold. The title still grows with your text size, just not without limit. The Feature Gate Lab's search box grows with it too, instead of clipping the letters in a fixed height.

* The hand-drawn arrows and chevrons turn round in a right-to-left language, and they are the width they were meant to be. Their containers already mirrored, so an Arabic or Hebrew reader had a back arrow pointing left at the right edge of the screen and chevrons pointing back into the text. Separately, every one of these strokes was given its width in raw pixels, so on a dense screen the settings menu tiles drew lines under a pixel wide next to very large type, and the shadow behind a caption was almost nothing on a 3x screen, which matters most when you pick the transparent caption background. The chevron on the Lab's value picker turns round too, which it could not do before: it hangs off the text rather than sitting in its own box, and a row built by a list adapter has no direction to take one from yet.

* Three small things on screens you actually touch. The four buttons on the feed are 48dp instead of 44, and "Not interested" is the same round shape over the same shade as the three it sits with, rather than a rounded rectangle over a darker one. Pressing a settings row at the corner of a card no longer paints outside the card. And every flat action in a dialog, the Saves and Cancels and Applies, is at least 48dp and is announced by a screen reader as a button rather than as a label.

* A quiet reminder partway through, if you want one. "Remind me every" takes a number of minutes and shows a short line at the bottom of the feed after that much watching, then again after the same again. It goes on its own, it takes no focus, and a screen reader hears it once. It counts feed time only, so messages and profiles do not bring one on, and nothing appears while the feed is on hold. Three wordings take turns, because one sentence stops being read. Zero, the default, means none.

* The Feature Gate Lab acts on a whole selection at once. Press and hold a gate to start one, tap to add and remove, then Enable, Disable or Reset the lot. It goes through as a single change, so one Undo puts all of it back rather than the last one you touched. Gates that do not take a true or false value are skipped and it says how many.

* Both daily budgets show how much of today has gone. Set one to 200 videos and the row reads "Today: 57 videos" under it, so the day's progress is visible where you set the budget instead of only in the one notice when it runs out. With a budget of zero there is nothing to measure against and the line is absent.

* The hold panel offers a way to your messages. It always said messages, profiles and search still work, and then covered the screen, so you had to already know the Inbox tab was underneath. There is an "Open messages" action under the countdown now. It opens the Inbox tab exactly as tapping it would, the hold stays up behind it, and it comes back when you return to the feed. If you have hidden Inbox in Feed navigation, the action is not there.

* The install steps say what Android now asks for. From 2026-09-30, phones in Brazil, Indonesia, Singapore and Thailand put an app from an unverified developer through an extra flow: Developer options, confirmation of the device lock, a restart, then a 24 hour wait before it installs, and after that a window of 7 days or indefinitely. Every release is an update, so it comes round again once that window closes. The README says so, and says that installing over adb skips it. It also now says that 640 MB is the manager's default rather than a measured minimum.

* You can cap how many times a day the hold lets you through. Until now the way out on the countdown was either always there or, with Lock today's budget on, gone entirely. The new row sits between the two: pick a number and the control counts down, saying how many are left, then goes once they are spent. Zero, the default, changes nothing. The count survives the app being killed and comes back when the day starts over.

* A saved gate override no longer costs 19 MB on every launch. The check that refuses an override whose type TikTok's own catalogue disagrees with used to load the whole catalogue, 17,393 entries, and hold it for as long as the app was running, on launches where the Feature Gate Lab was never opened. It now loads the one thing it reads, a type per AB key, which measured 1.9 MB against 19.1 MB. The Lab screen still loads the whole thing when you open it, and refuses exactly what it refused before.

* With a SIM preset on, TikTok no longer reports your SIM changing. Swap a SIM, or change which one carries data, and a startup check sends one event: how many SIMs the phone has, how long since it last looked, and the country and carrier before and after. The preset covers the country and the carrier, so both halves read as the preset, but the SIM count comes from a part of Android the preset never reached, and the event still says the hardware changed. With a preset on the check is skipped. Nothing else in the app reads what it stored.

* "Resume videos after scrolling" works on the Following and Friends tabs. TikTok kept a position for every feed it played, then handed one back only for a short list of places it built into the app, and the Following tab is not on that list. The switch looked broken there while the position was being stored all along. With the switch on, any feed that has a stored position now uses it.

* Every number row says what it accepts, and says so when it moves what you typed. Twelve of the fourteen stated their range nowhere: type 5000 into "Daily time budget" and it came back "Current: 600" with no explanation. Each row now carries its range under its own wording, and a number outside it is reported rather than quietly pulled in. The seven rows whose text says zero turns them off read "Current: Off" at zero instead of "Current: 0 videos", which was a limit of none rather than no limit.

* Each download destination dialog is headed by the row you tapped. Video, photo and sticker all opened a window titled "Download path", so nothing on the screen said which of the three you were editing, and the sentence under it stayed English on a German or Indonesian phone. Both follow the language now.

* TalkBack says which box is which in the five Min and Max dialogs. It read them as "edit box" and "edit box, Unlimited": the headings above them are separate views and the only hint on either field was a value rather than a name, and that one vanished the moment anything was typed. Both fields are labelled now. The sentence above them still says an empty maximum means no upper bound.

* A gate override whose type the catalogue disagrees with is refused on a fresh launch too. The check that catches a rule which would hand TikTok a word where its own code expects a number could only work while the catalogue happened to be loaded, and nothing loaded it until the Feature Gate Lab screen was opened, which is exactly the launch where the check was needed. Reaching that path now asks for the catalogue in the background, so one read goes through unchecked instead of all of them.

* Restoring an older backup keeps the settings it predates. Anything added since the file was written went back to its default, so a backup taken before the download destinations were split put your video, photo and sticker folders back to DCIM/TikTok without a word, and so did every other setting added since. A backup is a set of values to apply now, not a picture of the whole app: what the file does not mention stays as you have it, the restore and the undo both say how many that was, and a file carrying only the old single download folder fills in all three.

* The cached-feed filter stops working in a register TikTok owns. It read its answer into the register holding the cache payload and then jumped back into TikTok's own code at two points, both of which are also reached with a reference in that register. On this build each of those points overwrites it before anything looks at it, so the app was never wrong; on a build that reads it first the feed would have refused to load. The filter has a register of its own now.

* The comment image watermark keeps the position TikTok gave it. The patch read its own on/off answer into the register holding the watermark's x coordinate, then wrote a zero back before drawing. That is the same picture on this build, because TikTok moves the canvas first and draws at nothing but zero, and it would have pinned the watermark to the left edge on a build that draws anywhere else. The switch has a register of its own now.

* The patched app carries less code. Twenty classes inherited from ReVanced were compiled into the shared payload of every build and nothing in this project called any of them, including a color picker, a second settings backup, a network helper and an environment nag screen that had been switched off and left in place. They are gone. Nothing reachable changes.

* The two caption settings say so when a TikTok build drops them. Caption text size and the strip behind the captions found their views by a number baked into this project, which the next TikTok build is free to reassign, and both settings would then have done nothing while the Hook status row reported everything fine. They are looked up by name now, the way every other lookup here is, and a build without those names is reported under "captions" in the diagnostics.

* The five Min and Max rows show the range they actually hold. Reset settings, restore a backup or undo one, and rows like "Views" kept the old "20K to 1.5M" under them while the stored value had already gone back to its default. Only closing the dialog rebuilt that line; every path that changes the value rebuilds it now.

* "Hide comments with pictures" leaves your own alone. Your stickers and images disappeared from threads you were in, which reads as the comment having failed to send rather than as a filter doing its job. Other people's are hidden as before, and if nobody is signed in nothing changes.

* Undo is greyed out until there is something to undo. On a clean install it was offered like any other row, and tapping it said the settings could not be restored, which reads as a breakage rather than as an empty drawer. If it does somehow run with nothing saved it now says there is nothing to undo yet.

* Saving a gate configuration writes what is on the screen. Rotating the phone, changing the text size or theme, or coming back from a deeper screen rebuilt the page and kept the fields from every earlier version of it, so a save could collect text from boxes nobody could see. Those pages are also released now instead of being held for the life of the app, and a custom value box left open when the screen goes is closed with it.

## 0.25.0 (2026-09-08)

* A Lab change that fails halfway no longer erases what the Lab had recorded. Saving a set of overrides, resetting them, undoing that, or restoring a backup puts the previous configuration back when the write fails, and the record of which gates had actually fired was thrown away with it, so the detail screen reported "not triggered" for gates that were.

* An override profile written somewhere other than the Lab's own export applies on a Turkish phone. Turkish capitalises i to a dotted letter, so a lowercase `int` in the file folded to a different word than the catalogue's, and the rule was refused as a type mismatch on that phone and no other.

* A gate override that replaces a whole configuration object is worked out once instead of on every read. TikTok reads some of these constantly, and each read used to parse the stored value from scratch, up to 64 KB of it, on the thread asking for the gate. A value nested past a sane limit is also refused now with a message saying so; the check that appeared to do that sat on a method that never recurses and so could never fire.

* Comment translation stops doing work for batches it never asked for. The hook that notices a finished translation sits on TikTok's own completion path, so it ran for every batch in the app, and with the feature switched off it still walked the fields of two objects and took a lock on that thread each time. A request already in flight when the switch goes off is still finished properly.

* Turning clear display on by itself no longer looks to TikTok like you asked for it. The patch stops the events its own code sends when clear display changes, and two of the three it was written to stop had not matched anything in this version of TikTok for some time. Both were looked up in a way that gave no sign when they were missing, so the patch reported success and sent the events anyway. The patched app now silences four of those events where it silenced one.

* A video reached through TikTok's translated-video path now gets the same treatment as any other. The hook that prepares a video for download was installed on the last way out of the method and there are two, so one route returned a video this project had never seen. That is fixed, along with three more hooks that covered a single exit and would have missed the others on a build that returns from more than one place.

* The download path redirect checks the four instructions it replaces before replacing them. It looked at two of them and deleted four, which on a build that lays that run out differently would have removed unrelated code with nothing said. Writing the check found that the five places it runs are not identical after all: four append "/Camera/" and the fifth appends "/Camera".

* A patch that cannot apply to a future TikTok build now says what it was looking for. Fourteen checks threw an error naming nothing, so a failure read as a crash in the patcher rather than as the patch reporting a missing anchor. The telemetry description also promised to stop location uploads that the supported build does not contain.

* Five more injections and eight register checks stop assuming the shape of TikTok's own methods. Every register is now read off the instruction it belongs to, and the settings row this project adds took three working registers on trust: one of them was still in use, which a check now catches. A parameter that holds a long or a double occupies two registers and was being counted as one, so eight checks meant to prove a spare register existed could pass on a method that had none.

* Follow diagnostics keeps working when TikTok's own code moves. Eight registers were written out by hand, and every anchor it looks for was optional, so a build that renamed one would have left the patch reporting that it applied while logging the wrong thing, or crashing the app's own network layer. Each register is now read off the instruction it belongs to, and a missing anchor fails the build with a message naming it.

* A gate override whose type the catalogue disagrees with is no longer handed to TikTok. It only mattered on one path, where TikTok holds no cached value and so there is no type to check the rule against: a text rule on a key the app reads as a number came back as text, and the app crashed in its own code rather than in anything this project added. The Lab's detail screen says why the rule was refused. The catalogue has to have been loaded for this to bite, which today means the Lab screen has been opened.

## 0.24.0 (2026-09-08)

* The Save button on a sticker is in your language. It was the one piece of text this project adds to TikTok that never went through the translations, and it could not simply be translated: the button's own English label was also how the code recognised its own button, so a German one would have been added a second time on every sheet. It carries a marker now, and reads "Medien speichern" or "Simpan media" where it should.

* The daily hold works with a screen reader. It stopped touches and nothing else: it went up without being announced, "Open the feed anyway" was read as ordinary text rather than as a button, and the feed's like, comment and share controls behind it could still be swiped to, which is the one thing the hold is there to stop. The hold announces itself now, its way out is offered as a button, and what it covers is out of the way until it lifts.

* The Feature Gate Lab no longer freezes while it saves. Turning overrides on, and saving or resetting one gate, wrote to storage on the thread that draws the screen, so the tap sat there until the write finished. If a settings restore was running at the same time it sat there until the restore finished. All three now work the way the Lab's other changes already did: the write happens in the background and the screen catches up.

* Comment translation stops rebuilding one of TikTok's own services over and over. Working out which language you read in, and which languages you asked not to be translated, meant building that service and looking for the right method. The answer was only remembered when the method was found, so on a build that does not have one it was built again for every comment in view, while holding the lock that TikTok needs to hand a finished batch back. It is asked once now, and once is enough either way.

* Every row in a settings dialog list keeps Hushfeed's check mark. The list was restyled once, just after it opened, so any row you had to scroll to reach had never been touched and came up with Android's own check mark on the wrong side and TikTok's text color. The eight row "Included diagnostics" picker scrolls on a small screen and on every screen at large text. Rows are styled as they appear now.

* The patches keep applying when TikTok's own methods grow. A call Hushfeed injects can only name sixteen registers, and a method with enough locals pushes its arguments past that, which fails the patch with an error that says nothing about registers. Thirty five injections were written the short way and would have broken on the first TikTok build that crossed the line. They now use the long form only where they have to, so nothing about the current build changes, and a frame that cannot be patched at all says so in those words.

* A sticker save no longer keeps the screen it started from in memory. The job held the Save button, and a button holds the whole screen behind it, so closing the sheet freed nothing until the save finished, up to two minutes later with eight more saves queued behind it. It holds the button weakly now and simply skips handing it back if the sheet has gone.

* Saving an animated sticker as a video can be given up on. If the phone's encoder stopped producing frames partway, the save sat in a loop that neither the cancel nor the two minute limit could reach, and one of the three background workers that save media was gone until the app was killed. Two more stickers after that and saving stopped working entirely, with nothing said. The loop now gives up the moment the job is cancelled or runs out of time.

* Translators can work in Weblate. The settings strings were one tab separated file per language, a shape Weblate cannot host, so translating meant editing a file in a pull request. A language table can now be either that file or the comma form Weblate exports, and the generator writes the list of source strings a Weblate project translates from. A table that has been through a spreadsheet is read as well, byte order mark and all. Nothing changes for anyone already editing the tab form.

## 0.23.0 (2026-09-08)

* Back keeps working on the settings screen when TikTok moves to the newer back gesture. The screen's Back rode entirely on a method Android stops calling once an app opts into predictive back, which TikTok has not done yet and will. The Feature Gate Lab already handled it; the settings screen does now too, through the same code.

* The patch bundle is byte reproducible. Two builds of the same commit used to differ, because the manifest recorded the moment it was built, so nobody could rebuild it and check the published checksum against their own. That field is pinned to the commit now, and a rebuild produces the same file down to the byte.

* The README says which Morphe Manager you need. Manager refuses a bundle built against a patcher newer than its own, so on 1.28.0 and older this one simply would not load, and nothing said so. It also now says in plain terms that everything Hushfeed adds runs inside TikTok with TikTok's permissions and data, and that this repository and its GitHub releases are the only official source.

* Comment translation notices every batch finishing, not half of them. TikTok signs off a finished batch from two different places, and Hushfeed was only listening to one, so batches that finished the other way were never marked done or failed. Depending on which way TikTok went, those comments were either never translated or asked for again on every scroll.

* A very wide animated sticker no longer saves as a black video. The converter checked how many pixels a frame held but not how big a picture the phone's graphics chip will take, which on a lot of Android phones stops at 4096 a side. A frame past that failed to upload, nothing was reading the failure, and the file came out black. It is refused now, and the sticker is saved in its original form instead.

* The blocked word lists take two operators as well as plain phrases. Put two phrases in quotes and join them: "cat" & "dog" hides only what has both, and "cat" !& "dog" hides what has the first and not the second. It works on blocked caption words and blocked comment words. Plain phrases mean exactly what they always did, a comma inside quotes is part of the phrase rather than a separator, and a line you started and did not finish is refused while the box is still open instead of quietly matching nothing.

* A settings box with a long explanation no longer squeezes the field it explains. At twice the system text size the explanation could take the whole dialog. It scrolls and gives way now, and the box keeps its full height.

* Turning "Thumbs down blocks the commenter" off now takes effect on comment sheets you had already opened. The takeover only went one way, so a comment row TikTok had kept in memory went on blocking, and a screen reader went on offering to block, until that memory was reused. Every row hands the control back the next time it is filled in.

* "Start today over" can be taken back. It ends a running hold and forgets what has been counted, and it used to leave nothing at all behind, so a mis-tap cost you the rest of the day. The row now says "Tap again to put the counts back", the same bargain the seen video history row already made. The offer lasts until the day turns over, because after that the counts belong to a day that is finished.

* The rows that do something no longer look like the rows that open a page. Reset settings, Undo, Start today over, Clear the seen video history and Clear diagnostic data all wore the same ">" as a row that opens a screen. They have dropped it. Back up and Restore keep it, because those really do open a file picker.

* A new switch turns the daily budget from advice into a commitment. Leave "Lock today's budget" off and nothing changes. Turn it on, and when today's budget runs out the hold has no "Open the feed anyway", "Start today over" is refused, and the budgets, the reset hour and the switch itself cannot be edited again until the day starts over at your chosen hour. You can turn it off freely any time before the budget runs out, and turning it on after the budget has already gone locks the rest of that day too. The lock lets go on its own when the day turns, and only then: moving the phone to another timezone does not end it early. It survives the app being killed, and messages, profiles and search keep working the whole time.

* The settings screen no longer draws its first row under the status bar and its last under the navigation bar. TikTok targets a recent enough Android that every window is edge to edge whether the app asks for it or not, and the two calls that used to color the bars stopped doing anything at the same time. The screen now measures the bars and the display cutout and moves its content clear of both, with its own background reaching behind them.

* Comment translation stops hammering TikTok when a batch fails. A comment list binds its cells many times a second, and every one of those binds asked for the same failed batch again, with an exception logged each time. It now waits two seconds, then eight, then thirty, and after a fourth failure leaves that batch alone until the comment list loads again. A batch the service is working through a few comments at a time is not counted as failing.

* A comment batch that only half translates is asked for again. If the service came back with ten of thirty comments, the batch was marked done and the other twenty were never retried.

* If a TikTok update moves the field the translated comments arrive in, comment translation switches itself off for the session and says so in the log, instead of reading every batch as a failure and retrying each one three times.

* A settings restore from a backup made for another TikTok version could be quietly undone the next time you opened TikTok. The restore worked, and then the startup check that exists to finish interrupted changes read it as unfinished and put the old settings back. It now leaves a finished restore alone.

* A settings backup that only half downloaded says so. It used to come back as the same unexplained refusal as a photograph or a file from a newer Hushfeed. Files that are unreadable or too large reach you with their own wording too, which they never did before, because the check that produced the wording ran after the point where those files were already rejected.

* Undoing a restore tells you when it left the Feature Gate Lab rules out, the same way importing already did.

* Searching the settings finds the rows that do something, not just the switches. Back up, Restore, Reset, Undo, Hook status, Export diagnostic report, Clear diagnostic data, Included diagnostics, Clear the seen video history and Start today over all answered "No matching settings", which are exactly the rows people go looking for when something has gone wrong.

* A settings backup keeps working when Hushfeed moves to a new TikTok version. The file carries a note of which TikTok build it was made for, and that note used to refuse the whole file, so on the day this project retargets every backup anyone held would have stopped restoring. Only the Feature Gate Lab rules in it depend on the TikTok build, so those are left out and the toast says so; your settings come back either way. And a refused file now says which way it was wrong, so a download that was cut short reads differently from a backup written by a newer Hushfeed, instead of both saying only that it was rejected.

* A Feature Gate Lab rule saved at the wrong moment could do nothing at all. If TikTok happened to be reading its configuration on another thread while you saved, the rules it had already read were written back over your change, and the change stayed invisible until the next one. Reads made before TikTok has finished starting no longer queue up behind each other either.

* The Feature Gate Lab was making the whole app slower even with nothing switched on. TikTok asks itself hundreds of configuration questions a second, from every thread, and the Lab sits on the answer to each one. It was taking a single lock on every one of those before checking whether it had anything to record, which it does not unless you selected the Feature Gate Recorder, so every thread in the app queued behind every other. It checks first now and takes the lock only when there is something to write down.

* With either feed button on, the app was laying its whole screen out again on every frame, on the feed and everywhere else, for as long as it was open. Putting the buttons in place asked for a fresh layout even when nothing had moved, and the thing that puts them in place runs on every layout, so each one asked for the next. They are placed only when a position actually changes now, and not at all while the feed is off screen.

* On Android 6 the app could go down where a caption was resized, where the feed filters emptied a batch and said so, and where a creator pattern ran too long to finish, and the Hook status row quietly recorded nothing at all. Several calls and three types in the code that ships inside TikTok only exist from Android 7 onward, and both the compiler and the tests run on a desktop Java where all of them exist, so nothing ever said so. They are replaced with equivalents that work on every version the app installs on, and the build now runs Android's own API level check over both payloads, so the next one of these stops the build here rather than on a phone.

* Two more things a long press can do: copy the link to the video, or copy the link to the sound it was made with. The video link gets the same cleaning a shared link gets, so the parameters that say who sent it do not travel to the clipboard.

* New patch, Enable voice comments. TikTok builds the recording and publishing entry points behind a gate that not every account is on. It ships off, so selecting it in the patcher is the switch, and nobody here has been able to try it on a real account yet. Ported from icysymmetra's Metra patches.

* New patch, Comment sort controls. TikTok has a full comment sort sheet with hot, newest, media and creator options, and decides who gets it with a rollout gate and a per-post check. With the switch on you get the sheet TikTok already builds, on every post. Ported from icysymmetra's Metra patches.

* Automatic video advance now also shows TikTok's own Auto scroll action in the video actions panel. That entry hangs off a second flag, so accounts outside TikTok's rollout never saw it however the feed gate answered.


* Every patch in the bundle is now verified against a real TikTok 46.2.3 APK rather than a stripped fixture. All 70 apply, checked again on 8 September 2026, and the README records the exact build and its checksum so anyone can reproduce the same run.

* A hold no longer argues with a phone call over the sound. It asks once as the panel goes up, and again only when you come back to the feed, instead of asking every second for as long as the hold lasts.

* The diagnostic report names the exit of the app itself rather than whichever of TikTok's background processes the system happened to reap last, and it carries the exit status and importance alongside the reason.

* A feed filter that emptied a single batch says "one batch" rather than "1 batches".

* A settings backup and a diagnostics report made in the same second are now named with the same timestamp. The backup used local time and the report used UTC.

* Three search boxes read back what you typed instead of their own label. A content description on an editable field replaces its contents for a screen reader, so typing "cats" came back as "Search settings".

* The tab picker rows say whether they are on, and say so again after you tap one. The check box in each row is not the thing you press, so a screen reader had no state to read at all.

* A second undo banner within six seconds of the first now gets its own six seconds. The first banner's timer was still queued and took the new one away early, along with its Undo.

* The published patch list names what each patch actually depends on instead of saying "BytecodePatch" for all of them. Every patch that adds a setting now requires the Settings patch too, so the patcher cannot leave you with switches on a screen that was never built.

* The Long-press controls description in the patcher now mentions saving the original sound, which it has done since 0.21.0 while the description still listed three actions.

* The README says why saving works the way it does. It reads the addresses the app already fetched, on the session you are already signed in with, so there is nothing pretending to be a browser and nothing to keep in step with the site.

* Wording fixes across the settings and the messages the app shows you. A budget of one no longer says "That is 1 videos today". The hour the day starts at reads as a clock time rather than "13 o'clock". The confirm-a-tap message is a whole sentence in German and Indonesian instead of a translated phrase with an English verb dropped into it. A settings backup is named with a date and time you can read rather than a run of digits.

* Seven defects in the translation tables, including a placeholder that only worked while there was one value to fill it, five German summaries missing the full stop the rest of their screen has, and a quote that opened in German and closed in English. A new check refuses all three shapes from now on.

* Blocking someone from a comment now updates every comment of theirs on screen, not only the one you pressed. A screen reader was told the others were not blocked, and following that told it to unblock instead.

* A hold really does quiet the feed. It gives the sound back when you leave the feed for messages or search, and if a call takes the sound away it asks for it again rather than giving up for the rest of the hold. A video finishing behind the hold no longer counts against the automatic advance limit or puts a notice over the panel.

* Two settings pages stop offering rows for patches that are not in the bundle. The download destinations and filename templates need the downloader, and the operator code and name need the SIM patch.

* Clear all in the inbox reads as something you can press rather than as another heading.

* Two patches that could be selected on their own put their switches somewhere nobody could reach them. Hide comment popup ads built a switch on a page that never appeared, and the offline videos limit sat below an early return belonging to the Downloads patch, so selecting it alone gave a page without it. Every settings page now keeps each patch's rows behind that patch's own flag.

* Clear all in the inbox is readable in both themes. It was picking its color from a flag the settings screen sets, which away from that screen answers for the system theme rather than TikTok's own, so it could draw dark red on a dark sheet.

* The feature gate report says more precisely what it replaces, instead of implying every value is redacted.

* A hold now actually holds. The panel covered the feed and swallowed touches, but the video underneath kept playing with sound, the feed kept advancing if automatic advance was on, and every video that went by behind the panel was counted against the day. The hold asks for the audio focus so the player stops, automatic advance stands down until the hold ends, and nothing is counted while the feed is out of sight.

* The daily budget really is free when it is switched off. The hold check ran from the player's progress callback several times a second and took a lock and built a calendar every time, whether or not a budget was set. Now the off case is two field reads, and with a budget set the day is worked out once a day instead of once per callback.

* The release check now fetches the address in the bundle index every time it runs, instead of only when the checkout happens to hold a freshly built bundle. Pointing the index at a release that does not exist yet is caught before the push rather than by someone whose Manager cannot fetch it.

* The four feed buttons work in a right-to-left layout. Their positions are pixels worked out from where you drag them, and a mirrored layout was throwing those away, so the buttons piled up on each other and would not move sideways.

* The countdown on the hold panel is readable again. The panel is always a near-black scrim, so the countdown no longer follows the settings theme onto it.

* Two patches no longer depend on another patch being selected to be usable. Custom offline videos limit sets its own flag, so its two switches appear when it is selected and stay away when it is not, instead of following the Downloads patch. Hide BdTuring CAPTCHA popups now brings Hide CAPTCHA popups with it, because that is the patch that owns the switch it reads.

* The feature gate report says in the file that its values are redacted, so a gate marked changed showing the same text twice reads as the redaction rather than a mistake. The bundle description no longer claims more redaction than ships: the Lab own value export is a file you import back, so it keeps what it read.

* Every settings page with something on it has a row into it. The page and the row used to keep separate copies of the same condition and two of them had drifted, so a bundle with the block author patch but none of the four playback patches could reach the daily budget only through search, and Hide comment popup ads on its own had a switch no page would show. Each row now asks the page itself. The Playback row also counts a set budget as an active setting.

* The feature gate recording is redacted before it leaves the app. It is the one file the issue templates ask people to attach, and gate values are server configuration, so addresses and per-install identifiers were going out in it while every other export here was already cleaned. The values are redacted and the structure is not, so it is still a readable report, and the Lab itself still shows what it actually read.

## 0.22.0 (2026-09-07)

* The block button, the sound and Not interested buttons, the undo banner and the daily budget hold come back after TikTok rebuilds its main screen. The extension kept the first activity it was handed for the life of the process, so anything drawn over the feed went to a window that was no longer on screen, and nothing noticed because a rebuilt screen is destroyed rather than finishing.

* An AAC sound is saved as AAC. It shares its frame sync with MP3, so the reader that tells containers apart called it an MP3, which left a file the gallery would not play. The two layer bits separate them.

* Saving the original sound on Android 6 to 9 says what is wrong. Those versions write a real file, and without storage permission the save failed only after the sound had already been fetched, with nothing to act on. It is asked before anything is downloaded now, the way every other save here asks it.

* The original sound and animated stickers are fetched over TLS only. Both read their addresses straight out of a server response and took whatever scheme was in them, while every other saver here already required https. A cleartext mirror is a body anyone on the network can choose, and the sticker one is handed to a decoder written in C.

* Leaving the Feature Gate Lab while a reset, an undo or an import is still running no longer breaks it. The change finishes on the main thread and put the switch back without checking the screen was still there, so it crashed, and because that happened before the busy flag was released, every later Lab change was refused with a message about one already running until TikTok was restarted.

* A settings backup can no longer take the app down when it is restored. A Lab rule holds its structured value as a string, and the depth check on the file around it said nothing about what that string contained, so a deeply nested one overflowed the stack. That is an Error rather than an exception, so it walked past every catch on the restore path and killed the process. The value now goes through the same bounded reader the rest of the file does and is refused as invalid instead.

* Saving the original sound works at all. The fetch only ever accepted an MP4 container, and TikTok hands back an MP3 for many sound addresses, so every one of those was refused as an unsupported format and the long press said the sound could not be saved. What arrived is now read from its own header, and the file is named and typed to match, so an MP3 lands as .mp3 and plays. Ogg, WAV and FLAC are recognised too.

## 0.21.0 (2026-09-07)

* Long press can save the original sound. That is a different file from the video's own track, which is the finished mix cut to the length of the post: the sound entry is the whole thing, as it appears on its own page. It is named after the sound rather than the post, so the same song saved from two videos is one file, and it goes to Music beside your other sounds. A video with no sound entry says so instead of doing nothing.

* The hold on the feed stops above the row of tabs. It covered the whole screen, which took the tab bar with it, so messages and search were not reachable after all. It measures the bar rather than guessing at it, and covers everything on a build where it cannot find one.

* A short animated sticker with a single frame saves as a GIF again. Whether a WebP moves is settled by the flag in the file rather than by counting its frames, which cannot tell a still from a one-frame animation.

* Playback has a Start today over row, for a budget you set and immediately regret. It clears what has been counted today and ends any hold, and leaves the budgets themselves alone.

* Saving a sticker tells you where it went, not where it asked to go. The gallery renames a duplicate, so saving the same sticker twice used to report a path with nothing at it.

* The daily feed budget no longer costs anything when it is switched off, which is how it ships. It counted and wrote to storage on every player report whether or not a budget was set, several times a second. Nothing is counted now until a number goes in, the record is written on a background thread, and the watched time is committed in steps rather than on every report.

* Moving the hour the day starts at, or crossing a timezone, no longer hands back a budget that has been spent. Raising a budget now also lifts a hold that was running under the old one, and a hold no longer charges you for the videos playing behind it.

* The way out of a hold is on the hold itself. It was on a banner drawn underneath it, which meant it could be neither seen nor tapped.

* The budget settings only appear where the hook that feeds them was applied. They used to show on any build with a Playback patch, take a number and count nothing.

* The settings screens are checked at twice the text size and in a mirrored layout, on every page a reader opens rather than one of them, in both themes.

* The five feed count filters take a number the way the feed writes it. Type 20K, 1.5M or 2B instead of counting zeroes, and the row reads the range back in the same form. Nothing is rounded: 1.234M is exactly 1234000, and anything the field cannot read is refused with a message rather than saved as a number nobody meant.

* A download can no longer come out as name_2 when nothing of that name was in the folder it was saved to. The check that produced the suffix was looking in TikTok's private staging directory, which has nothing to do with where the file ends up, so it could only ever be wrong. The gallery settles a name that is already taken, and it does that without a race.

* Saving a still sticker as a GIF is refused rather than written out as a one-frame animation. The model calls anything whose type merely contains "webp" animated, and the decoder reports a still picture as one frame, so between them a plain picture could reach the animation path. The bytes now decide it, and the converter refuses anything with fewer than two frames.

* The Hook status row names the surfaces that are missing something instead of saying only that something is. It reads correctly when one surface has reported, its report is redacted and cleared along with the rest of the diagnostic data, and it follows the "Included diagnostics" choice like every other section. A surface that has stopped counting says so. None of this costs the feed anything: a lookup whose answer is already known no longer takes a lock while you scroll.

* A comment without a thumbs down no longer makes Diagnostics report the whole build as broken.

* There is a daily budget for the feed, off unless you set one. Give it a number of videos or a number of minutes and it says so once when the day is used up. Give it a hold as well and the feed goes behind a countdown for that long, while messages, profiles and search carry on working and nothing in the feed is thrown away. The day starts at four in the morning by default, and you can move that. Both counts and any running hold survive the app being killed. This is separate from the auto-advance limit, which only ever counted videos Hushfeed itself advanced past.

* The converter behind "save an animated sticker as a GIF" is covered by tests for the first time. It now has checks that the frame count and every frame delay survive the conversion, that a patch which replaces what is under it really clears that area first, that a frame asking to be cleared afterwards is, and that a still picture is refused rather than written out as a one-frame animation.

* Diagnostics has a Hook status row. Patches attach to code TikTok renames on every release, and until now a hook that lost its anchor failed quietly while the switch above it still read on. The row shows one line per surface: how many of the things it looks for are in this build, how many are not, and the first one that went missing. The exported diagnostic report carries the same table.

* Two settings-backup messages are translated again. Their wording gained a full stop at some point and the tables kept the older version, so a failed backup or restore spoke English on a German or Indonesian phone.

* The shared payload is 18,032 bytes smaller. It carried an About screen that nothing ever opened, which came with a browser view that ran scripts and loaded a page over the network, and two keep rules for libraries this project does not use.

* Undo on the seen video history now answers even when a newer clear has taken over, instead of leaving the row waiting on a reply that was never coming, and it says so. Watching videos also stops running a whole-table cleanup after every single one.

* Thirty-three translations for wording the app no longer uses have been removed, and the backup screen's undo row is translated again after its wording changed and left its translation behind.

* A caption file that is nested unreasonably deeply is now refused with a reason instead of killing the download in progress, and saving a video whose frames are unusually large no longer fails on Android 8 and older. Ordinary captions and downloads are unchanged.

* Settings search no longer treats an accent typed on its own as a match for everything, and it folds each setting's words once when the page opens rather than on every letter you type. Diagnostics also stop filling with a line for every page of search results when logging is off, which was pushing out the events around a crash.

* Choosing a download folder now sticks. The folder picker is its own screen, so Android often rebuilds the settings screen behind it, and the rebuilt one had forgotten which setting was waiting. It took the folder you chose and did nothing, without saying so. The waiting setting is now remembered by name across the rebuild, and a folder that arrives with nothing waiting says so instead of vanishing.

* The player's block, hide and Not interested buttons now say what they are in your own language. They are drawn as glyphs, so their spoken labels are all a reader using TalkBack gets, and those three still read English on a German or Indonesian phone. A build check now covers every spoken label the way it already covered messages.

* A saved subtitle no longer takes the whole download down with it. The gallery decides the video's filename and can hand back one with no extension, and cutting that name at its dot threw, which the download path reports as the save having failed even though the video was already on disk. The subtitle now keeps the whole name.

* A diagnostic report no longer carries the videos and comments you were looking at. Reports already hid addresses and credentials, but the id of a video, comment or message went through untouched, and each of those opens a post anybody can read. Both the named ids and the bare lists the feed probe prints are now removed before a report is copied or saved. The counts and timings that make a report worth reading are kept.

* The thumbs down on a comment blocks only the account you pressed. Where a press started was kept on a single object shared by every comment on screen, so a second finger, or the list reusing a row between the press and the release, could let a release act on a comment it never belonged to. Each control now keeps its own press, and a release with no press behind it does nothing.

* Saving a slideshow posted by an account with a very long name no longer stalls. Each photo's name is cut down to fit the filesystem, and the counter that tells one photo from the next was the part being cut, so every photo after the first landed on a name that was already taken and the search for a free one never moved on. A shortened name now carries its counter on the end, and the search gives up and keeps the original name rather than counting upwards forever.

## 0.20.0 (2026-09-07)

* An interrupted Feature Gate recording is discarded before the next baseline is taken, so a session stopped by its setting cannot make later reads look changed. The isolated boundary test now passes on its own as well as in the full suite.

* Automatic advance now has an optional per-session video limit. It counts only visible completions from Hushfeed-owned scrolling, keeps manual and native-only advance independent, stops with a brief notice, and resets when the feed component is recreated. Runtime coverage is 460 tests.

* Advanced downloads can hand a sanitized link to YTDLnis with its documented audio or video type and optional background mode. The profile controls activate only for `com.deniscerri.ytdl`; generic package names still receive a plain link, and an unavailable target leaves TikTok's save in place. Runtime coverage is 458 tests.

* Feature Gate Lab boundary tests now cover malformed persisted scalars, disabled profile imports, master and reset cycles, recorder enablement and concurrent observation limits. Translation retry state expires cleanly, and SIM preset matching keeps null current values and unsupported region fallbacks safe. Runtime coverage is 454 tests.

* Deep feed and account checks now cover repeated response caching, late and final follow delivery, cached and offline fallback policy, hard-filter preservation, bounded probe rotation and malformed verdicts. Every supported account-write route keeps its challenge visible, and the 160-event diagnostics cap is reserved atomically when callbacks arrive together. Non-finite or malformed status codes remain unconfirmed. Runtime coverage is 446 tests.

* Worker-backed settings and Feature Gate Lab tests now drain their owned executors before asserting, reset per-sandbox state before each case, and keep the region semantics check separate from the API ICU cross-check. Runtime coverage is 412 tests.

* Native boundary coverage now exercises structured numeric coercion and overflow, URL scheme refusal, destination roots, media fallback and frame bounds, plus direct navigation, share, LIVE, sound and translation policy shapes. Codec playback and final container behavior remain native-device checks. Runtime coverage is 434 tests.

* Global-layout hooks now detach a previous root when a replacement activity has no content view or resolvable author identifiers. Author decorations are restored when installation cannot continue.

* Video overlay layout passes now reuse their id, visibility and match buffers instead of allocating traversal containers each time. A synthetic 200-pass trace over 80 cells measured 57.68 ms before the change and 56.09 ms after it.

* Feed, inbox, share and sticker helpers now share resource lookup, global-layout ownership, reflection caching and publication cleanup. Replaced roots detach their listeners, dynamic-module misses keep retrying, and legacy sticker saves keep unique filenames. Runtime coverage is 409 tests.

* The extension payload no longer carries unreachable APNG conversion, retired language-editor or Lab preference code. Declaration-only fingerprints and unused compatibility metadata are gone, and the keep rule now covers only extension classes while preserving injected and reflective entry points. The shared payload fell from 229,024 to 221,720 bytes and the TikTok payload from 1,377,012 to 1,361,300 bytes.

* Release checks can now fetch the indexed Morphe bundle and its SHA256SUMS entry, comparing both with the locally built artifact before an index is promoted.

* Repeated fully filtered feed batches now explain the top rejection reasons without exposing post data and offer a direct link back to Feed filter settings. Empty server responses do not trigger the notice.

* Share sheet settings now discover observed video actions and show readable labels with stable identifiers. The checklist keeps unknown manually saved identifiers, updates the same hidden-action list, and leaves native share delivery and target identity unchanged.

* Feed filtering can now hide posts older than a chosen number of days. The switch is off at zero, and posts with missing, zero, future or overflowing timestamps stay visible. Quality fallback never restores an age-rejected post.

* The player now has a local creator-hide action. It records the current stable creator id without calling TikTok, skips that creator on later feed batches, and offers a searchable one-entry-at-a-time list with undo.

* Settings now have a translated search page. It matches titles, descriptions and category names, hides controls from unselected or unavailable patches, and opens the existing section at the matching preference without creating duplicate editors.

* Settings headers, captions and editor labels now keep Android's font padding, so large text has room for its full glyphs instead of clipping at narrow widths. Preference rows and native editors remain content-sized for 1.3x and 2x text.

* Native settings lists now use one selection indicator. Single-choice rows draw a radio at the leading edge and multi-choice rows draw a checkbox there, while the platform list adapter still owns checked state, selection and dismissal.

* Numeric settings now label their values as seconds, days or views per like where those units apply, with singular and plural wording in English, German and Indonesian. Existing stored values and unitless controls keep their behavior.

* Support forms now capture the TikTok package and version, Morphe and Hushfeed versions, selected patches, affected surface and ordered settings changes. `validate-release-facts.ps1` checks those public release facts and the runtime test count before an index is published, rejects failed, errored or skipped test cases, and the bundle description explains that diagnostic exports redact signed URLs and credentials.

* Release dependency resolution now disables `mavenLocal()` after the Morphe settings plugin adds its own repository, unless `-PallowMavenLocal=true` is supplied. The reviewed graph is recorded in Gradle verification metadata with SHA-256 checksums, and the wrapper distribution checksum now matches Gradle's published 9.7.1 binary while the smali and Morphe patcher pins remain intact.

* Comment translation checks the switch again before a delayed native call, reserves one request per loaded batch, retries failed completions and remembers only successful ones. Expiration uses elapsed time, generation allocation is serialized with reservations, and cleanup resolves a late failure or completion against the retired request before it can clear a newer retry.

* Diagnostic file exports now build and publish on the shared worker pool. The save reports null streams and failed publication, returns the provider's actual destination, and uses unique app-document files on Android 9 and earlier so repeated reports remain available.

* Interrupted media work now lives in an extension-owned cache namespace. Startup reconciliation removes stale temporary files and only pending MediaStore rows recorded by Hushfeed, while completed media and unrelated TikTok cache stay alone.

* Media saves now share a bounded worker queue. Transfers have byte, deadline and free-space budgets, transient mirrors retry with capped backoff, request data is snapshotted before enqueueing, and cancellation removes unpublished work without falling back to the UI thread.

* Media downloads keep trying later mirrors when an earlier URL is malformed. Each mirror owns its parsing, connection and transfer errors, aggregate failures omit signed query data, and a failed run removes a partial temporary file.

* Media retries now treat socket timeouts as recoverable, keep one deadline across every part of a queued save, and cap unusually large Retry-After values. Sticker saves try every supplied mirror and cap both downloaded bytes and decoded image pixels. Pending gallery inserts are journaled before insertion, and failed cleanup stays recorded until the provider confirms deletion.

* The settings journal now survives an AtomicFile backup left by a crash, compares Lab rules without depending on their display order, and covers edits made from the Lab detail pages. Seen-history loading can retry after a clear races a failed open, reset takes its journal lock before capturing defaults, and detached exports still clean up the selected document.

* Feature Gate Lab imports are now bounded while they are decoded. Raw JSON and gzip exports use strict UTF-8 and duplicate-key checks with depth, node, string, array and rule limits, and a failed export only removes the selected new document while reporting cleanup failures.

* Settings and Feature Gate Lab changes now share an on-disk operation journal. An interrupted write is reconciled at startup to the prior or committed state, the private Undo copy is retained, and malformed recovery records produce a visible notice.

* Seen-history undo stays available until its SQLite transaction commits. Rejected inserts and write errors report failure on the settings row, while a failed first database open clears its in-memory load gate so the next read can retry.

* Patch verification now compares names with ordinal matching, accepts only JSON booleans, fixes the TikTok target in the script, and treats an out of memory process as a failed measurement when the CLI did not exit cleanly. Block status parsing also rejects fractional values that only round to an integer.

* The extension payload now keeps its Android 23 promise. Download workers, history, feed state, Lab sorting and language selection use APIs available on the declared floor, and the TikTok module declares that floor explicitly.

* Patch verification now treats the desktop process, result report, requested patch set, target version and saved APK as one result. Heap measurements use the same checks, keep expected out of memory runs visible, isolate concurrent runs, and never remove a path outside the work directory.

* Blocking only shows the undo action after TikTok returns an exact status of zero. A missing, malformed or uncertain response leaves the current view alone and reports that the result could not be confirmed. The same rule applies when undoing a block from a comment.

* Diagnostic exports scrub ordinary selected events as well as crash reports. Signed URLs, token assignments and credential-bearing exception text are removed before copy or file export, and copied reports are marked sensitive for Android versions that support the clipboard flag.

* Settings restore reports whether the two preference stores returned to their prior state. Rejected backups, complete rollback and recovery-required failures have separate feedback, and a verified Undo copy remains available when recovery is needed.

* Persistent settings and Feature Gate Lab data now accept writes only from the package's main process. Secondary processes can still read current values, but stale snapshots cannot overwrite newer settings or consume migration state.

* Incorrect settings text was fixed. The thumbs down block claimed it needed a restart, which it never did. The two region switches claimed one and never asked for it, and now they do, because TikTok reads the country at startup. A dozen summaries that talked about secure window flags, native seekbars, candidates and pages now say what actually happens.

* Every message the patches show you is now in your own language, not just the settings screens. Blocking, saving, seeking, the confirm taps and the backup actions all spoke English on a German or Indonesian phone. The ones that name something, a handle or a file, are built so the translation decides the word order rather than having English word order with the name dropped in.

* German and Indonesian corrections. The German CAPTCHA message told you to turn off a switch by a name that is not on the screen, the speed list said to use commas as decimal points when the field only takes dots, and shares were translated as arithmetic division. Indonesian had the Custom offline videos row reading as its own limit row, and For You left in English where TikTok's own Indonesian build says Untuk Kamu. Six German titles that were long enough to be cut short have been shortened.

* Three things about the settings screens. The comment search box follows your phone's theme, has a border so it looks like a field you can type in, gets a search key rather than a newline, and is a proper size to tap. Each section says the same thing on the home page as it does at the top of its own page, where the two used to disagree. And the Diagnostics page keeps the backup actions together at the end instead of scattering them between the logging switches.

* The undo on the block banner is a real target now, announces itself to a screen reader, and says Undo in your own language. Clear all on the suggested accounts row is translated too, and readable on a light inbox rather than washed out.

* Turning off the profile picture or story save gives TikTok its own long press back. Both took over the gesture while switched on and then kept it after being switched off, answering that they had not handled it, which is not the same as handing it back. Holding a story is how TikTok pauses it, so that one was worth getting right.

* Four bounds on what a download will accept from the server. A sticker is read with a ceiling instead of until the phone runs out of memory, a mirror that is not an HTTP address is skipped rather than abandoning the ones after it, a file over 2 GB has its length checked properly, and a filename built from a very long name is cut to what a filesystem takes without splitting a character in half.

* Handing a video's link to another downloader now strips the tracking from it, the same way sharing a link does. TikTok's own link carries parameters that say who sent it, and those were going out with the hand-off even with Sanitize sharing links turned on.

* The Friends tab gets filtered like the rest of the feed. It arrives as its own kind of response, so none of the existing hooks ever saw it and sponsored posts kept turning up there with every filter switched on. Ads, and LIVE cards when you have livestreams hidden, are dropped from it now.

* The Save button on a sticker saves the sticker you are looking at. TikTok reuses the preview sheet for whatever sticker you open next, and the button was holding the one it was built for, so opening a second sticker and saving it could write the first one instead.

* Settings only shows switches for patches you actually selected. Show seekbar and the two sharing-link controls were drawn whatever you picked in the patcher, so a bundle without them offered three switches that did nothing and the App behavior row claimed two were on before you had touched anything. The count beside each section is also more honest now: it was ignoring the mobile-data quality cap and three of the comment switches.

* Crash reports stop carrying addresses and session tokens. The reports TikTok's own crash handler produced were already scrubbed, but the ones from the patch's Java handler were not, and a network exception puts the whole request URL in its message. Those reports go to shared storage and to the clipboard so they can be attached to a bug report, so anything in them travels. Both paths now go through the same scrub.

* Saving a video no longer falls over when one of its captions names no language. TikTok sends the language as free text, and a value that cleans up to nothing but separators used to slip past the unknown-language fallback and then crash the save outright. It is treated as unknown now, like an empty one always was.

* Clearing the seen video history keeps its way back when you tap twice quickly. The record is read off the database on a background thread, and a second tap that arrived before that finished used up the offer and left nothing to put back, which on a cold database is exactly the window the toast invites you into. The offer now stands until the copy is really there, and the row says so. Putting the record back also keeps a video you watched again in the meantime at its newer time instead of the older one.

* The box above the comments now actually turns up. It was being added from the callback that fills a comment row in, and a list fills a row in before it puts it on screen, so the code went looking for the comment sheet from a row that was not in it yet and found nothing. It waits for the row to land now. It also looks a little further up for something to sit above, because the list is not always a direct child of the column that stacks the sheet, and a search you typed on one video no longer follows you to the next one.

## 0.19.0 (2026-09-06)

* A box above the comments that narrows them to what you are looking for, by what a comment says or who said it. Nothing is taken out of TikTok's list: comments that do not match are collapsed where they sit, so clearing the box brings them all back and paging, replies and counts never know anything happened.

* Review pass over the last three switches. The refresh rate one was overwriting the register TikTok stores its own record of the rate in, so it now replaces the store outright and leaves the value alone; it also only declines a request that is slower than the screen, because not every one of the six places that asks is asking for less. Duet and Stitch was skipping the commercial refusal as well as the creator's, which is the one most likely to get a post taken down, so only the creator's is answered now and its description is accurate again. A muted save no longer downloads a sound it will not use, no longer fails outright when that download fails, no longer quietly saves with sound when the stream is missing, and on Automatic keeps the file TikTok would have saved rather than jumping to the largest one. Saving a story asks the other app too.

* A switch that ignores the creator's Duet and Stitch setting, so the entries appear on videos that closed them. Only that one check is skipped. A photo post still cannot be duetted, a private video still cannot, and the app's other reasons for refusing all still stand. Whether the upload is accepted is the server's call and not something a patch can decide, so treat this as making the button available rather than a promise the post will stay up.

* Videos can be saved without their sound, and the save button can hand the link to a downloader you already use instead of saving anything here. Put that app's package name in the box and the button opens it with the video's link; leave it empty and nothing changes. Saving the sound as its own .m4a still works alongside the muted save, so you can have the picture and the sound in separate files if that is what you wanted.

* A switch to stop TikTok pulling the screen down to the frame rate of the video. When a video starts, the app asks the window to run at that video's rate, so a 30 fps clip puts a 120 Hz phone at 30 Hz for everything, scrolling included. With the switch on the window says it has no preference and the phone decides. It does not raise anything, it only stops the asking.

* Review pass over the three new switches. The edge seek was moving whatever the player last reported, which after scrolling on to a photo post is the video before it, so a press did nothing visible and swallowed TikTok's own hold as well: the seek now names the video it means. Its zones were also measured across the display rather than across TikTok's window, which in a side by side split view made the whole screen a forward-seek. A video fitted to the screen says it sits in the middle, because one large enough to fill did not have to. Fitting also measures the window TikTok has rather than the whole display, which is the case the switch exists for.

* The whole of a video, on screens that are not 9:16. TikTok picks a size for the video that fills the window, which on a folding phone opened up, a squarer screen or a split view means the sides or the ends are cut off. The switch takes the same arithmetic and the smaller scale, so the video sits inside the window whole. A tall phone looks exactly as it did, because the video already fits there.

* Two notifications TikTok gives you no way to turn off. One switch drops the "somebody started following you" notification before Android is asked to post it, which is the usual complaint when a wave of empty accounts follows you overnight. The follower still turns up in the Inbox and nothing else in the drawer changes, because the app tags each notification with the channel it belongs on and only that one is dropped. The other switch takes away message streaks: the streak button on a chat and the reminder that goes with it.

* Press and hold the left or right third of the screen to jump back or forward. How far is up to you, five seconds to start with, and the middle third still does whatever Long press is set to. It rides on the Long-press controls patch and is off until you turn it on, because holding a video is also how TikTok starts playing it at double speed.

## 0.18.0 (2026-09-06)

* Review pass over the story save, the search suggestions and the share host. Hiding the suggestions was guarding two methods that build the request rather than the two that make it and show it, so the page fetched exactly as before and only the display was dropped: it now guards the request and the hand-off to the screen, which is what the switch said it did. A story is kept with the play area that bound it, because the viewer binds the pages either side of the one you are looking at and a single last-seen story would be the neighbour's by the time you pressed. The story save also runs the quality, sound and subtitle settings the same way a feed download does, says what it did when a photo story stops part way, and hands the press back to TikTok when it is not going to save anything. The host box refuses anything that is not a host, since a "?" in it would have left every shared link pointing at a front page. The search switch was also unreachable unless another Interface patch happened to be installed.

* Shared and copied links can go through a host of your choosing. Put one in the box under Sanitize sharing links and tiktok.com is swapped for it, which is how you get a link that shows a preview where TikTok's own does not. Only TikTok's own hosts are swapped, and only the host: the rest of the link is untouched and nothing is sent anywhere.

* A switch for the searches TikTok puts on the search page before you type. It stops the app asking for them as well as showing them, so the rows are not fetched and then hidden. What you have searched for yourself is a different list and is left alone.

* Stories can be saved. They are ordinary posts with no save button anywhere on them, so press and hold one and it goes to your usual video or photo destination, photo posts and all. Holding a story is also how TikTok pauses it, so the switch is off until you ask for it.

## 0.17.0 (2026-09-06)

* Review pass over the sticker formats and the profile picture save. The profile hook was reading the user through the very method it had been added to, so every profile open burned a stack and swallowed the overflow. It reads the field now. The long press is only taken when the feature is on, so TikTok's own is left alone otherwise, and a picture is refused rather than saved when the handle on screen belongs to somebody else. A sticker with more colors than a palette can hold no longer counts every one of them: 64 frames of noise went from running out of memory to under a second.

* Press and hold a profile picture to save it. TikTok never puts the full size avatar on screen, so the file comes from the profile the app loaded rather than from what is drawn, which means you get the original rather than a display crop. It lands in your photo destination, named after the account.

* Animated stickers save in the format you pick. The old behaviour turned every one into an MP4, which messaging apps that take animated stickers reject. WebP now writes the file TikTok sent, byte for byte, and GIF is written here rather than handed to a converter app. If a conversion fails the sticker is still saved as the WebP it arrived as, so a save never comes back empty handed.

* Review pass over the settings lookup and the sound save. A phone set to two languages reads them in order again, so French and then German shows German rather than English: the new table lookup was only reading the first language, which is not what Android does with resources. Saving the sound no longer downloads the same bytes a second time; it takes them from the file the video download already has, which also means the .m4a and the video carry the same audio stream.

* Advanced downloads can keep the sound on its own. Turn on Save the sound as well and every video you download also writes an .m4a named the same way, copied out of the track TikTok already serves rather than re-encoded. Android 10 and later file audio separately from video, so it goes to Music under whatever folder name your videos use.

* The settings screen speaks Indonesian. All 404 strings are translated, and the tests now walk every screen under the Indonesian locale the same way they do under German, so a missing line fails the build rather than showing up as English on a phone.

* Patching fits the memory Morphe Manager gives by default. The settings text used to be merged into TikTok's own resources, which meant decoding a resource table of 74,765 strings and needing 768 MB to do it. The translations now travel in the extension's code instead, and screen capture detection, which only wanted the manifest, no longer asks for resources at all. The default set of patches finishes in 512 MB. AMOLED dark theme still rewrites colors, so picking it still means raising the limit to 768 MB.

* Review pass over the new filters and the history clear. Clearing the seen video history now copies the rows off the database rather than out of memory, which could be empty when the feature has never run in that session: the clear deleted everything and offered nothing back. A blocked creator entry that opens a pattern and never closes it no longer swallows the names after it, patterns stop at the end of their line, and each pattern keeps its own compiled form, so two of them no longer take turns handing each other the wrong one.

* A switch hides the numbers under the like, comment, favourite and share buttons while leaving the buttons themselves.

* Clearing the seen video history happens on the tap, with no dialog first. The row says what it cleared and a second tap puts it all back, in the database as well as in memory.

* The install steps say what to do about an out of memory error while patching. The same work needs more than Morphe Manager's 640 MB default on a desktop, and 1024 MB is comfortable.

* Comment tools can hide comments that are a picture or a sticker instead of words, replies included. It works on its own, without the keyword filter.

* Clear display now hides the tab strip by asking whether the controls are actually hidden, rather than reading a stored setting the automatic path never writes. The strip stayed up in exactly the case the change was meant to fix.
* The search filter leaves a page alone when every card on it looks like an advert. A whole page of adverts is less likely than one of the card shapes being wrong, and an empty grid tells the user nothing.

* Two more feed filter lists: only from these countries, and never from these countries. They read the same value the author row shows, and a video TikTok sends without one is always kept.

* A blocked creator entry between slashes, like /^news_/, is a pattern instead of one handle. It is matched against the @name and the display name, and a pattern that will not compile is dropped and said once rather than quietly doing nothing.

* Feed filter takes ranges for comments, favourites and shares as well as views and likes. They read the same statistics the app already sends with every video.

* Each of the six buttons in the right column has its own switch: the avatar and follow button, like, comments, favourite, the music disc and share. Hiding the whole column is still one switch.

* Clear display keeps the top tab strip away. TikTok hid it when the mode started and brought it back on the first swipe; it now stays gone until the tap that ends the mode.

* Show the handle instead of the name puts the creator's @username beside a video in place of the display name they chose. It works alongside the country switch, which still follows whichever of the two is showing.

* Sponsored cards are gone from the search Top and Videos grids. Search results are not videos but cards, so the card's own ad flag decides, along with the multi-ad, AI and brand zone shapes and the video it wraps.

* Review pass over the CAPTCHA gate and the follow verdict. The request recorder is its own dependency now, so selecting only the BdTuring patch cannot leave the gate blind and hiding every check. A verification request whose scene cannot be read is shown rather than hidden. Follow paths on a relation route count as follows. The verdict reader no longer keeps a context per request when diagnostic logging is off, and cannot throw into TikTok's network stack. A status code nested under `data` no longer answers for the whole response, a static getter is not read as this response's verdict, and 0, "0" and "0.0" all read as accepted. Both windows use the monotonic clock, so a corrected system clock cannot open or close them.

* New patch: Hide comment popup ads. Commenting with a word or emoji an advertiser has bought sets off a full brand animation over the comment sheet. The switch stops it.

* Playback quality has a second choice for mobile data. It is a ceiling, so it lowers what plays on a metered connection and never raises it.

* Ads no longer come back in the profile video viewer. Opening a video from a profile was filtered, but scrolling past it refilled the viewer through the profile detail panel's own two delivery methods, which nothing was watching.

* Follow diagnostics ships. The patch was in the tree but hidden, so nothing built it, which is why nobody could attribute a follow that quietly failed. It now reads the server's `status_code` and `status_msg` off the answer, says once per session when TikTok refused a follow and why, notes whether a puzzle was hidden just before, and writes the whole exchange to the diagnostic report when logging is on.

* Hide CAPTCHA popups no longer hides a puzzle the server raised over a follow, like, comment, repost or story action. Those puzzles gate the action behind them, so hiding one made the action fail with nothing on screen. Every risk check is now classified by the request it belongs to, in one place shared by all five hooks, and a hidden check is logged with its id and says so once per session.

## 0.16.0 (2026-09-06)

* Settings now use AMOLED backgrounds, grouped rows and larger page headings. Each section has its own icon, with active counts on the home page.
* Feature Gate Lab, gate details and recording reports follow the same layout. Switches, value pickers and long labels stay readable in both themes.
* Native preference actions and saved values stay intact. English and German labels wrap with the phone's text size.
* Updated the settings screenshots and added navigation, value-saving and theme coverage to the local runtime tests.

## 0.15.1 (2026-09-06)

* The repository is public. Morphe Manager can add it as a source straight from the project page.
* Build tooling refreshed: Gradle 9.7.1, guava 33.7.1 and androidx annotation 1.10.0. The Android Gradle plugin and Kotlin come from the Morphe patches plugin (AGP 9.1.0, Kotlin 2.4.10), and the patcher stays at 1.12.0 because that is what the stable manager ships. Unused version pins were removed from the catalog.
* The bundle is otherwise the same as 0.15.0.

## 0.15.0 (2026-09-06)

* The project has its own name. The bundle, the entry in TikTok's settings and the settings screen now say Hushfeed. The repository moved to SysAdminDoc/hushfeed, the source index points at its releases, and the about row links to the project page instead of a donation link.
* Settings backups are written with the hushfeed-settings tag. Backups and the undo copy made under the old tag still restore.
* Everything listed under 0.14.1 ships for the first time in this release.

## 0.14.1 (2026-09-05)

* The settings screen follows the phone's language. German ships with this release, and a translation table plus a generator make the next language a single file. Falls back to English for anything untranslated.

* New Long-press controls patch. A long press on a video can keep TikTok's own action, do nothing, or open the comments. Off by default.

* Hide video overlays gained switches for the caption, the music line, the action column on the right, the survey cards and the status bar. Each puts its element back when the switch goes off.

* New Hide content warnings patch plays videos TikTok has classified without the overlay asking to be tapped through first. Off by default.

* New Show author region patch puts the country a video was posted from next to the creator's name on the feed. Off by default.

* Not interested, the follow and like confirmations, double tap to open comments and subtitle tracking keep working when the block button is switched off. They all read which video is on screen, and that reading was tied to the block button's own switch.

* The block button now blocks the creator of the video you are watching. It was following the feed's prefetch instead, so it usually targeted the account one video ahead. The same fix reaches Not interested, the follow and like confirmations, double tap to open comments, the sound button and caption tracking, which all read the same thing.

## 0.14.0 (2026-09-05)

* Preserve exact numeric tokens in settings imports and reject hidden trailing data. Backup restore and Lab undo use the same parser.

* Feature Gate Lab applies its master switch, resets and loaded-value imports without confirmations. Reset works while overrides are off, and the menu can undo the last reset or import. Migration and restart guidance use notifications.

* Keep inbox category models available so disabling a hide switch restores the row and its height on the next layout, including Archive and Shop.

* Reject incomplete settings backups using their saved key inventory. Recovery attempts both preference stores independently when a save fails.

* Fixed the shared text importer rejecting complete JSON and partially applying malformed profiles. Fractional or overflowing whole numbers are rejected before preferences change.

* Added settings backup, restore, reset and undo in Diagnostics. Backups include Feature Gate Lab rules and switches. Files are validated before changes, and failed saves attempt to restore the prior values.

* Added feed filter regression tests for content labels, paid content, verified authors and blocked sounds. They cover empty metadata, independent switches, exact sound ids and case-insensitive sound phrases.

* Inbox system switches now use bound category data in every language, including rows already on screen. Recycled rows recover their original height, and conversation titles do not trigger system filters.

* Added persistent automatic video advance using TikTok's native completion handler, with pause and dialog checks preserved. Disabling the option stops the scrolling it started.

* Added a default playback speed for each new video and custom speed menu choices through 3x. Manual choices remain active for the current video, and the native menu state follows the player.

* Reject malformed country input and preserve locale scripts and extensions when a legacy variant needs fallback handling.

* Settings that need a restart now save immediately and show a notification instead of a restart dialog.

* Keep all subtitle languages when native metadata supplies a Unicode language name or no language code. Distinct names get distinct filenames.

* Added locale, timezone and native region overrides using the SIM preset. Store-region overrides are separately opt-in. SIM hooks now handle high registers and ignored return values safely.

* Added an optional side-by-side comment layout for wider windows, with a configurable width threshold.

* Added SRT subtitle saves with language selection and matching video filenames. Caption size, background and visibility in clear display are configurable.

* Cancel automatic clear display immediately when focus or its settings change. Save large feature gate reports as JSON with a bounded preview and clipboard error handling.

* Added an option to allow screenshots and Circle to Search by removing secure window flags and disabling the native search block.

* Added Feature Gate Recorder with Start and Stop controls, a gate-read diff and a copyable report.

* Added automatic clear display with a configurable delay. Manual restoration cancels the timer until the next video.

* Added playback quality choices for regular and adaptive video streams. Playback limits leave the full set of download variants available.

* Selected-quality saves now pair adaptive video with its matching audio track before writing the final MP4.

* Added download quality choices and direct Photo Mode image saving. Separate video and audio tracks are combined without re-encoding. Original photos keep their source bytes and format, with fallback URLs tried when a server fails.

* Fixed stale confirmation rings after a video change and removed old ownership when a comment control is recycled.

* Added a double-tap choice for the feed: normal behavior, no action, or comments for the current video.

* Optional second-tap protection now guards the feed Follow button and like heart with a red ring and a four-second timeout.

* Feed rules now support caption phrases, exact creator handles or ids, maximum length, promotional music, LIVE replays and views per like. If quality limits reject a whole page, retain its closest eligible video.

* Share sheet tools can hide sharing apps, video actions and the complete Send to row before the panel is built. Hidden names also accept stable action keys.

* Prevent a rapid feedback tap from racing the completion of the previous request.

* Feed overlay controls now follow the detail page lifecycle and disappear when a grid video is closed.

* AMOLED dark theme adds an optional black background palette with a patcher color picker.

* **feed:** add a Not interested button beside the block control. It uses TikTok's own service and reports success only when the response says the feedback was accepted.

* **privacy:** require all story, profile and typing hooks. Remove the unsupported online-status claim and describe the Firebase screen hook precisely. Seen history now clears reliably, retains at most 10,000 videos and rejects the video just watched on refreshed pages.

* **build:** reject bundles missing a DEX payload or containing a stale patch list. The build instructions now put the Android task last.

## 0.13.0 (2026-09-05)

### Features

* **feed:** four upstream patches for the feed toolbar: hide the LIVE button, the search button, the follow plus under the avatar, and the save button. The LIVE one shares the existing Live entrance switch and stops the button before it is built

* **build:** move to Morphe patcher 1.12.0 and patches plugin 1.3.4, which is what Morphe Manager 1.29 ships. Typed patch options, sliders and color pickers are available to patches from here on
* **feed:** a Hide already seen videos patch. Watched video ids go into a local database and are dropped from later feed pages, with a retention setting and a clear button. Nothing leaves the device
* **feed:** switches for the playlist bar, the floating event badge and the cards TikTok inserts between videos, plus the countdown lock on short drama adverts, which now releases when ads are being removed
* **captcha:** a second CAPTCHA patch for TikTok's risk control dialog, answering the existing switch. Off by default, it never touches SMS or two factor verification, and it logs every suppression
* **privacy:** a Ghost mode patch that stops the reports telling other people what you looked at: story views, profile views, the typing indicator. Online status is unchanged
* **privacy:** a Disable telemetry patch that stops ByteDance AppLog, AppsFlyer, explicit Firebase screen reports and crash reporting at their SDK entry points. Off by default, and it silences TikTok's own diagnostics too
* **inbox:** the Archive and TikTok Shop rows are now stopped at their widget injectors, so they never lay out
* **inbox:** three patches that work on TikTok's widgets instead of the finished views: suggested accounts and the stories tray are never built (and suggested accounts is now covered on Activity and New followers too), and the Activity and New followers lists can show in full instead of stopping at View all

### Bug Fixes

* **block button:** draw the block symbol instead of setting it as text, so a font without U+2298 cannot leave a tofu box on the button

* **feed:** close the ad delivery gaps upstream found: profile grid videos, the detail page, late insertions, the cache delivery chain, play-lag inserts and reach-bottom cache all run through the filters now
* **feed:** the cached video switch is now "Filter offline fallback videos" and applies to the videos TikTok falls back on when the feed cannot load enough new items

## 0.12.0 (2026-09-05)

### Features

* **comments:** the thumbs down on each comment now blocks the commenter instead of disliking. The icon stays, the row dims and the icon tints while the account is blocked, a second tap unblocks, and the overlay block button is gone

## 0.11.0 (2026-09-05)

### Features

* **share:** new Share sheet tools patch: a second tap is needed before a video goes to a friend, and people, share targets or actions can be hidden by name, or the whole Send to row

### Bug Fixes

* **comments:** the block button never appeared because a comment cell is bound before it is attached, so its root view was not the window. The button layer now attaches once the cell is in a window

## 0.10.0 (2026-09-05)

### Features

* **interface:** hide the "Search this image" prompt over videos and the top left Live entrance, each with its own switch
* **comments:** replace the two finger hold with a one tap block button drawn beside each comment

### Bug Fixes

* **comments:** draw the dimmed row and the undo banner in the comment panel's own window, so blocking a commenter is visibly confirmed

## 0.9.0 (2026-09-05)

### Features

* **feed-filter:** skip videos by sound, with a block-sound button on the player and a name list for re-uploads
* **feed-filter:** switches for paid partnerships, AI generated videos, verified accounts, Series and playlist videos
* **comments:** hide comments by keyword or by account, and block a commenter with a two finger hold

### Bug Fixes

* **comments:** watch the two finger hold at the window rather than on the comment cell, whose clickable children swallowed every touch

## 0.8.0 (2026-09-05)

### Features

* Add a one-tap block button to the video player, with an undo banner and a drag-to-move position that is remembered
* Add a switch for each Inbox row and header control, and a Clear all control for suggested accounts

### Bug Fixes

* **block-button:** hide the button off the video feed, and keep it available on videos longer than thirty seconds
* **block-button:** keep the button on a video opened from a profile or search, hide it over a profile page, and drop it on cards that have no account to block
* **block-button:** treat a block reply with a non-zero status code as a refusal instead of a success
* **inbox:** stop hiding every conversation when only message requests are switched off
* **inbox:** match the suggested accounts section, which uses none of the row title ids
* **inbox:** resolve view ids once instead of on every layout pass

Everything below this line is the release history of icysymmetra/tiktok-patches-for-morphe, which Hushfeed was forked from.

## [0.7.0](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.6.1...v0.7.0) (2026-08-23)

### Bug Fixes

* **build:** complete feed model stubs ([053ce6c](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/053ce6cd064c16c1a06e87e10b76896da7c00a83))
* **clear-display:** preserve state across feed transitions ([a433fe0](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/a433fe03b98ecee8814a83f94aaef760222e538f))
* Merge branch `dev` to `main` ([#95](https://github.com/icysymmetra/tiktok-patches-for-morphe/issues/95)) ([1ba91a3](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/1ba91a3d45ffdd8ee237105b8dd3ad8853a7b7fe))
* merge dev into main ([3c81835](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/3c8183512dfb9dbe7b7e93979e5a419e428ff605))
* **playback:** persist explicit speed selections ([0f785fc](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/0f785fc8685c30793bf7ffea028d1223613f52c9))
* **settings:** make custom dialogs fit device screens ([7592339](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/75923397520ff45fde1b5f618c1de2010de422e0))
* Consume download filename mappings ([864fc15](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/864fc1526d51f819daea8e0730716d62a4c6b662))
* Cover direct Turing CAPTCHA dialogs ([27b2639](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/27b263920ffadaf2e27777c703c225f2e4f3ce40))
* Expand startup and runtime hook coverage ([bac0ba8](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/bac0ba8d2697a60d2c66d723fba75e211ca48a49))
* Filter cached feed insertions ([d30a6dd](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/d30a6dd37f9eaa1c1faecdf2b30b047707170860))
* Harden bytecode hook resolution ([95e0a3f](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/95e0a3f8d6c45e97eb44c3066bd201e2d9ab1843))
* Preserve swipe-lock playback speed ([dfbe2a5](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/dfbe2a55aaced183f97a457b494893c31cebf596))
* Prevent settings crash and expand crash reports ([08186e7](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/08186e77ba89d92debfcd319fe8fcc745e2a363b))

### Features

* **downloads:** support separate media destinations ([f4580c9](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/f4580c94b3b2c0d2d79c2bb0bfa6a544abeaedb3))
* Add repost and cached feed controls ([446ee90](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/446ee90123b118642fe3c50f5da9221d984667c2))
* Expand offline video limits ([35eff0e](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/35eff0e4f84ea69925bbddc71eb04c6d0bf5e66d))

## [0.7.0-dev.8](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.7.0-dev.7...v0.7.0-dev.8) (2026-08-22)

### Bug Fixes

* Preserve swipe-lock playback speed ([dfbe2a5](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/dfbe2a55aaced183f97a457b494893c31cebf596))

## [0.7.0-dev.7](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.7.0-dev.6...v0.7.0-dev.7) (2026-08-20)

### Bug Fixes

* Consume download filename mappings ([864fc15](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/864fc1526d51f819daea8e0730716d62a4c6b662))
* Harden bytecode hook resolution ([95e0a3f](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/95e0a3f8d6c45e97eb44c3066bd201e2d9ab1843))

### Features

* Add repost and cached feed controls ([446ee90](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/446ee90123b118642fe3c50f5da9221d984667c2))

## [0.7.0-dev.6](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.7.0-dev.5...v0.7.0-dev.6) (2026-08-20)

### Features

* Expand offline video limits ([35eff0e](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/35eff0e4f84ea69925bbddc71eb04c6d0bf5e66d))

## [0.7.0-dev.5](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.7.0-dev.4...v0.7.0-dev.5) (2026-08-16)

### Bug Fixes

* **build:** complete feed model stubs ([053ce6c](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/053ce6cd064c16c1a06e87e10b76896da7c00a83))
* Filter cached feed insertions ([d30a6dd](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/d30a6dd37f9eaa1c1faecdf2b30b047707170860))

## [0.7.0-dev.4](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.7.0-dev.3...v0.7.0-dev.4) (2026-08-13)

### Bug Fixes

* **clear-display:** preserve state across feed transitions ([a433fe0](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/a433fe03b98ecee8814a83f94aaef760222e538f))

## [0.7.0-dev.3](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.7.0-dev.2...v0.7.0-dev.3) (2026-08-11)

### Bug Fixes

* **playback:** persist explicit speed selections ([0f785fc](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/0f785fc8685c30793bf7ffea028d1223613f52c9))
* **settings:** make custom dialogs fit device screens ([7592339](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/75923397520ff45fde1b5f618c1de2010de422e0))
* Expand startup and runtime hook coverage ([bac0ba8](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/bac0ba8d2697a60d2c66d723fba75e211ca48a49))

## [0.7.0-dev.2](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.7.0-dev.1...v0.7.0-dev.2) (2026-08-11)

### Bug Fixes

* Prevent settings crash and expand crash reports ([08186e7](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/08186e77ba89d92debfcd319fe8fcc745e2a363b))

## [0.7.0-dev.1](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.6.2-dev.1...v0.7.0-dev.1) (2026-08-10)

### Features

* **downloads:** support separate media destinations ([f4580c9](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/f4580c94b3b2c0d2d79c2bb0bfa6a544abeaedb3))

## [0.6.2-dev.1](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.6.1...v0.6.2-dev.1) (2026-08-10)

### Bug Fixes

* Cover direct Turing CAPTCHA dialogs ([27b2639](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/27b263920ffadaf2e27777c703c225f2e4f3ce40))

## [0.6.1](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.6.0...v0.6.1) (2026-08-09)

### Bug Fixes

* **morphe:** support patching on older Android versions ([01463a0](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/01463a04e2a64a2a1400391778576779cfb2b211)), closes [#85](https://github.com/icysymmetra/tiktok-patches-for-morphe/issues/85)

## [0.6.0](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.5.0...v0.6.0) (2026-08-09)

### Features

* Restore download templates and sticker formats ([91d158c](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/91d158ca3da1126a2d2ca9f4c2330e81d3ea96f9))

## [0.5.0](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.4.1...v0.5.0) (2026-08-09)

### Bug Fixes

* **build:** select current bundle for patch catalog ([69bd1e9](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/69bd1e93194825b7af567e8456de4f29831fd9a8))
* Filter following ads at cached feed reads ([13d74f0](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/13d74f00b1d076aa22b7a4ab8bbe92bfaf2c4b6b))
* Filter late following feed ads ([a232cba](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/a232cbaeb3725f0c1361d20a99e9a6fd31a0be53))
* Hook native video looping boundary ([2721f01](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/2721f010b670842f9776b2afb34486de418f29d9))
* Preserve account verification CAPTCHA flows ([dd35d89](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/dd35d8948b002f0d098ed1f83a3f64cddc5f7904))
* Preserve native download addresses ([61da3c6](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/61da3c6413ed75cdb04f5eb1cb4b7292dfd06089))
* Repair automatic comment translation ([636ef64](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/636ef648c18be2610c6ee48beed7270e37ffce41))
* Reset completed video resume state ([100cab5](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/100cab58fc178f360c2e727308e161e3e3e2f9ad))
* Skip same-language automatic translations ([3415710](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/3415710facfc60db19943599112b9bc47cf82647))
* Use native video loop control ([f508adb](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/f508adbdbf6229e7a993a42616ed00cc0feadcd2))

### Features

* Add native search and seekbar controls ([c36bfaf](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/c36bfaf51d6e8d30fbef6e5c6ba99bfdeae283e2))
* Add playback completion controls ([9a51c2f](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/9a51c2f614145250177600144abd61eb30cf0841))
* Add quick-action controls ([fe29a24](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/fe29a249e42620d53dc6224c347c74aadc291c08))
* Port core patches to TikTok 46.2.3 ([2c52b6a](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/2c52b6aa1362a3a9ccbcdd8dad2e16ec4b9a06cc))
* Port Feature Gate Lab to TikTok 46.2.3 ([4bdbdee](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/4bdbdeed1649bdc6177ea6a2c62bd2d9300ac8d6))
* Redesign patch settings navigation ([a479bdb](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/a479bdb09a4e01584f9d683cdfda1c65d3ab6dff))
* Separate optional diagnostics from settings entry ([aad18c3](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/aad18c3e4b301366685174b0faa5a23a8a2850de))

## [0.4.1](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.4.0...v0.4.1) (2026-07-28)

### Bug Fixes

* Prevent seekbar recursion on stories ([9d2c0bc](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/9d2c0bc823ce661b385fff12945ac5c2ace0223f))

## [0.4.0](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.3.1...v0.4.0) (2026-07-26)

### Features

* Add feature gate lab and UI suppressors ([72bf32a](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/72bf32aa6991257ace0bab91d3a8767617cbd802))
* Add translation language exclusions ([8f60185](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/8f60185434a3cbb13653438a6561e2d7fc45f4dd))
* Enable Feature Gate Lab by default ([a164b70](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/a164b70cf046a738d3b0a817a57b1fedf515ef2e))
* Enable hold-and-slide 2x lock ([a2fd626](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/a2fd626ecb1fb116461b760445128bfdd8980f29))
* Improve feature gate lab search ([ffc19de](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/ffc19dece888a6ef814d20401d0bc4b9ba93858d))
* Port external browser patch from lyyako ([7a517c2](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/7a517c218a35508ac4f284450ff6d6c4d3ea05d8))
* Port publish date patch from lyyako ([1b6c386](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/1b6c386611239c39242bc813fca9614c8de3d3d1))
* Redesign support row ([cc39469](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/cc39469c98eabc0ccdea40fc423e94639c34703f))

## [0.4.0-dev.1](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.3.1...v0.4.0-dev.1) (2026-07-26)

### Features

* Add feature gate lab and UI suppressors ([72bf32a](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/72bf32aa6991257ace0bab91d3a8767617cbd802))
* Add translation language exclusions ([8f60185](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/8f60185434a3cbb13653438a6561e2d7fc45f4dd))
* Enable Feature Gate Lab by default ([a164b70](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/a164b70cf046a738d3b0a817a57b1fedf515ef2e))
* Enable hold-and-slide 2x lock ([a2fd626](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/a2fd626ecb1fb116461b760445128bfdd8980f29))
* Improve feature gate lab search ([ffc19de](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/ffc19dece888a6ef814d20401d0bc4b9ba93858d))
* Port external browser patch from lyyako ([7a517c2](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/7a517c218a35508ac4f284450ff6d6c4d3ea05d8))
* Port publish date patch from lyyako ([1b6c386](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/1b6c386611239c39242bc813fca9614c8de3d3d1))
* Redesign support row ([cc39469](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/cc39469c98eabc0ccdea40fc423e94639c34703f))

## [0.3.1](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.3.0...v0.3.1) (2026-06-17)

### Bug Fixes

* avoid concurrent feed list iteration crash ([275e8d5](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/275e8d5f3ad273b24a5bd592b0da86bfe7dc3ee4))

## [0.3.0](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.2.0...v0.3.0) (2026-06-17)

### Bug Fixes

* improve settings menu dark mode layout ([2aa837b](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/2aa837b165e16c3bf435b385f15160c0ad6c41d1))
* prefer largest clean download source ([4f63b8a](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/4f63b8aab765373041cbce77135efd55f34623c0))
* reduce repeated feed filter scans ([d161ef2](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/d161ef20c8d9648fb4e48d84655f062c9be99813))
* restore downloads fallback for restricted videos ([32cfafe](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/32cfafeaf10ad1bcf87d72a38927977f76000ec5))

### Features

* add navigation translation and settings controls ([72ad5de](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/72ad5de04b8f7c670f25ca718d219d06124fe553))
* add SIM spoof country presets ([bb73b3d](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/bb73b3dfebdcbbf9f612a7716e408a8928b56568))
* copy comments without username ([ac01d5f](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/ac01d5f8f2e673d6b72a38a6abf5d5da27330208))
* filter bottom navigation tabs ([e1f01b2](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/e1f01b25e35bb6d284691c273ae4b0b4778a57dc))
* save comment media downloads ([77b4dab](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/77b4dabcd6f327a7b9f06e5646193a0d7e54a52f))
* Add custom offline videos limit ([bfcb717](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/bfcb717d9e6fdcfb69ec7d0b30016352ed6d6c90))
* Add focused debug diagnostics ([878d0f4](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/878d0f44b4b1bc1846ecb888ca3f9536fcf4db11))

### Performance Improvements

* reduce feed filter scanning overhead ([ac13277](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/ac13277743e2c5f4022a4e1bafea1caf067520fe))

## [0.2.0](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.1.5...v0.2.0) (2026-06-06)

### Bug Fixes

* improve settings menu dark mode layout ([4da9d87](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/4da9d8785f0e6ad97f8c9ad7e4e3cf5655f2e0f4))
* reduce repeated feed filter scans ([370b806](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/370b806cc1c64574d767b397d612e79a58ed6896))
* restore downloads fallback for restricted videos ([277f400](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/277f4003643b35045b62f9f95f63ed2d8bb889bf))

### Features

* add SIM spoof country presets ([7f8fb32](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/7f8fb32dd7bc1f0b34078482216c087914b8ff4c))

### Performance Improvements

* reduce feed filter scanning overhead ([007d1be](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/007d1be0a93393a7ca1935cea8740cb167b5e6f9))

## [0.1.5](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.1.4...v0.1.5) (2026-06-01)

### Bug Fixes

* limit TikTok compatibility to global package ([49806ad](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/49806ad5a1c75bc2d7f052abf227b7d055879935))
* sanitize TikTok sharing links before shortening ([53a3558](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/53a3558f7e1921ccd2636fe2d322a4b7c1ca3d04))

## [0.1.4](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.1.3...v0.1.4) (2026-05-30)

### Bug Fixes

* improve settings readability and debug logging ([f4f4bc4](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/f4f4bc4dc9104182c1a419878ddf837057555340))

## [0.1.3](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.1.2...v0.1.3) (2026-05-29)

### Bug Fixes

* support global settings top row insertion ([c38f1b6](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/c38f1b63d32b3d7218de1f5c46243f728c6c5868))

## [0.1.2](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.1.1...v0.1.2) (2026-05-29)

### Bug Fixes

* fallback open debug settings insertion ([e201d53](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/e201d533d19504f4e32001d6985cad7ee9804b15))

## [0.1.1](https://github.com/icysymmetra/tiktok-patches-for-morphe/compare/v0.1.0...v0.1.1) (2026-05-29)

### Bug Fixes

* add release changelog script ([74fa14e](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/74fa14ebe975509816a9344031dd176a76595407))
* distinguish global and jp tiktok packages ([7e1f7df](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/7e1f7dfd23d79346529715854a9b1840af210d47))
* soften support preference copy ([5cbfd26](https://github.com/icysymmetra/tiktok-patches-for-morphe/commit/5cbfd26030b35d5b2996ead5073b2ffd7df166a5))
