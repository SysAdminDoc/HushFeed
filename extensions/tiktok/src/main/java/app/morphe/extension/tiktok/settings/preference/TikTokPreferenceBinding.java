/*
 * Forked from:
 * https://github.com/ReVanced/revanced-patches/blob/377d4e15016296b45d809697f7f69bce74badd3a/extensions/tiktok/src/main/java/app/revanced/extension/tiktok/settings/preference/TikTokPreferenceFragment.java
 * Mirror, since GitHub blocks the original: https://gitlab.com/ReVanced/revanced-patches/-/blob/main/extensions/tiktok/src/main/java/app/revanced/extension/tiktok/settings/preference/TikTokPreferenceFragment.java
 */

package app.morphe.extension.tiktok.settings.preference;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.Preference;

import androidx.annotation.NonNull;

import app.morphe.extension.shared.settings.BaseSettings;
import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment;
import app.morphe.extension.tiktok.blockauthor.BlockAuthorOverlay;
import app.morphe.extension.tiktok.captions.CaptionTools;
import app.morphe.extension.tiktok.comment.CommentSearch;
import app.morphe.extension.tiktok.inbox.StreakPicker;
import app.morphe.extension.tiktok.playback.FeedMute;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;

/** Synchronizes the custom TikTok rows and their availability with the shared settings store. */
@SuppressWarnings("deprecation")
abstract class TikTokPreferenceBinding extends AbstractPreferenceFragment {
    /** Summaries a parent's reason was appended to, so it can be taken off again. */
    final java.util.Map<Preference, String> reasonSummaries = new java.util.IdentityHashMap<>();

    @Override
    protected void syncPreferenceWithStoredValue(@NonNull Preference pref,
                                                @NonNull Setting<?> setting,
                                                @NonNull SharedPreferences preferences) {
        if (pref instanceof NumberInputPreference) {
            NumberInputPreference numberPref = (NumberInputPreference) pref;
            numberPref.setValueWithoutPersisting(preferences.getString(setting.key, setting.defaultValue.toString()));
        } else if (pref instanceof CreatorListPreference) {
            CreatorListPreference creatorPref = (CreatorListPreference) pref;
            creatorPref.setValue(preferences.getString(setting.key, setting.defaultValue.toString()));
        } else if (pref instanceof RangeValuePreference) {
            RangeValuePreference rangePref = (RangeValuePreference) pref;
            rangePref.setValue(preferences.getString(setting.key, setting.defaultValue.toString()));
        } else if (pref instanceof DownloadPathPreference) {
            DownloadPathPreference pathPref = (DownloadPathPreference) pref;
            pathPref.setValue(preferences.getString(setting.key, setting.defaultValue.toString()));
        } else if (pref instanceof TabSelectionPreference) {
            TabSelectionPreference tabsPref = (TabSelectionPreference) pref;
            tabsPref.setValue(preferences.getString(setting.key, setting.defaultValue.toString()));
        } else {
            super.syncPreferenceWithStoredValue(pref, setting, preferences);
        }
    }

    @Override
    protected void syncSettingWithPreference(
            @NonNull Preference pref,
            @NonNull Setting setting,
            boolean applySettingToPreference
    ) {
        if (pref instanceof NumberInputPreference) {
            NumberInputPreference numberInputPreference = (NumberInputPreference) pref;
            if (applySettingToPreference) {
                numberInputPreference.setValueWithoutPersisting(setting.savedValue().toString());
            } else {
                Setting.privateSetValueFromString(setting, numberInputPreference.getValue());
            }
        } else if (pref instanceof CreatorListPreference) {
            CreatorListPreference creatorListPreference = (CreatorListPreference) pref;
            if (applySettingToPreference) {
                creatorListPreference.setValue(setting.savedValue().toString());
            } else {
                Setting.privateSetValueFromString(setting, creatorListPreference.getValue());
            }
        } else if (pref instanceof RangeValuePreference) {
            RangeValuePreference rangeValuePref = (RangeValuePreference) pref;
            if (applySettingToPreference) {
                rangeValuePref.setValue(setting.savedValue().toString());
            } else {
                Setting.privateSetValueFromString(setting, rangeValuePref.getValue());
            }
        } else if (pref instanceof DownloadPathPreference) {
            DownloadPathPreference downloadPathPref = (DownloadPathPreference) pref;
            if (applySettingToPreference) {
                downloadPathPref.setValue(setting.savedValue().toString());
            } else {
                Setting.privateSetValueFromString(setting, downloadPathPref.getValue());
            }
        } else if (pref instanceof TabSelectionPreference) {
            TabSelectionPreference tabSelectionPref = (TabSelectionPreference) pref;
            if (applySettingToPreference) {
                tabSelectionPref.setValue(setting.savedValue().toString());
            } else {
                Setting.privateSetValueFromString(setting, tabSelectionPref.getValue());
            }
        } else if (pref instanceof StreakPicker picker) {
            picker.refreshStickerSummary();
        } else if (!(pref instanceof ShareActionChecklistPreference)) {
            // The action lists read the saved layout when opened and commit it themselves.
            // A page refresh must not replace an open dialog's draft.
            super.syncSettingWithPreference(pref, setting, applySettingToPreference);
        }
        if (!applySettingToPreference
                && (setting == Settings.BLOCK_AUTHOR_BUTTON
                || setting == Settings.LOCAL_HIDE_BUTTON
                || setting == Settings.BLOCK_SOUND_BUTTON
                || setting == Settings.NOT_INTERESTED_BUTTON
                || setting == Settings.FEED_MUTE_BUTTON
                || setting == Settings.DOWNLOAD_BUTTON
                || setting == Settings.VIDEO_BUTTON_SIZE
                || setting == Settings.VIDEO_BUTTONS_OVER_RAIL)) {
            BlockAuthorOverlay.refresh();
        }
        if (!applySettingToPreference && setting == Settings.FEED_MUTED) {
            FeedMute.refresh();
            BlockAuthorOverlay.refresh();
        }
        if (!applySettingToPreference && (setting == Settings.COMMENT_SEARCH || setting == Settings.COMMENT_EXPORT
                || setting == Settings.COMMENT_SEARCH_FOLDED || setting == Settings.FIND_COMMENTER)) {
            CommentSearch.onSettingChanged();
        }
        if (!applySettingToPreference && setting == Settings.HIGHLIGHTED_COMMENTERS) {
            app.morphe.extension.tiktok.comment.CommentHighlight.refresh();
        }
        if (!applySettingToPreference && (setting == Settings.HIDE_FOLLOWING_STORY_COUNT
                || setting == Settings.HIDE_VIDEO_PROGRESS_BAR || setting == Settings.HIDE_LOADING_LINE
                || setting == Settings.SEE_THROUGH_SEARCH_BAR || setting == Settings.HIDE_BOTTOM_BAR_LINE
                || setting == Settings.HIDE_STATUS_BAR_IN_CLEAR_DISPLAY)) {
            app.morphe.extension.tiktok.feed.VideoOverlayHider.refresh();
        }
        if (!applySettingToPreference && setting == Settings.HIDE_MY_PROFILE_PHOTO) {
            app.morphe.extension.tiktok.profile.LocalOtherProfiles.refreshMyPhoto();
        }
        if (!applySettingToPreference && setting == Settings.HIDE_PROFILE_PHOTO_PLUS) {
            app.morphe.extension.tiktok.profile.ProfilePhotoPlus.refresh();
        }
        if (!applySettingToPreference && (setting == Settings.KEEP_CAPTIONS_CLEAR_DISPLAY
                || setting == Settings.AUTO_CAPTIONS_SILENT || setting == Settings.AUTO_CAPTIONS_LOW_VOLUME
                || setting == Settings.AUTO_CAPTIONS_VOLUME_PERCENT
                || setting == Settings.CAPTION_CLEAR_DISPLAY_SPOT || setting == Settings.CAPTION_CLEAR_DISPLAY_OFFSET)) {
            CaptionTools.onSettingChanged();
        }
        if (!applySettingToPreference && setting == Settings.COMMENT_BATCH_TRANSLATION) {
            app.morphe.extension.tiktok.translation.CommentTranslateButton.onAutoTranslateChanged();
        }
        if (!applySettingToPreference && (setting == Settings.SHOW_COMMENTER_HANDLE
                || setting == Settings.SHOW_COMMENTER_REGION || setting == Settings.COLOR_COMMENTER_NAMES
                || setting == Settings.COLOR_COMMENT_NAMES
                || setting == Settings.REGION_AS_FLAG || setting == Settings.REGION_FLAG_WITH_CODE
                || setting == Settings.REGION_CODE_LETTERS || setting == Settings.REGION_CODE_KEEP_TWO
                || setting == BaseSettings.PAUSED
                || setting == Settings.PUBLISH_DATE_EVERYWHERE || setting == Settings.PUBLISH_DATE_DAY_FIRST
                || setting == Settings.PUBLISH_DATE_MONTH_NAME || setting == Settings.PUBLISH_DATE_INSTEAD_OF_AGE)) {
            app.morphe.extension.tiktok.comment.CommenterDetails.onSettingChanged();
        }
        if (!applySettingToPreference && (setting == Settings.FEED_DESCRIPTION_TEXT_SIZE
                || setting == Settings.FEED_AUTHOR_TEXT_SIZE || setting == Settings.HIDE_FEED_AUTHOR
                || setting == Settings.FEED_TEXT_COLOR
                || setting == Settings.HIDE_CAPTION_SEARCH_WORDS || setting == Settings.HIDE_CAPTION_HASHTAGS
                || setting == Settings.HIDE_CAPTION_TRANSLATE_LINK
                || setting == Settings.FEED_TEXT_BACKDROP || setting == BaseSettings.PAUSED)) {
            app.morphe.extension.tiktok.feed.FeedTextSize.onSettingChanged();
        }
        if (!applySettingToPreference && (setting == Settings.GRID_SEARCH || setting == BaseSettings.PAUSED)) {
            app.morphe.extension.tiktok.feed.GridSearch.onSettingChanged();
        }
        if (!applySettingToPreference && setting == BaseSettings.PAUSED) {
            refreshStatusCard();
        }
    }

    @Override
    protected boolean prefIsSetToDefault(Preference pref, Setting<?> setting) {
        String defaultValue = setting.defaultValue.toString();
        if (pref instanceof NumberInputPreference) {
            return defaultValue.equals(((NumberInputPreference) pref).getValue());
        }
        if (pref instanceof CreatorListPreference) {
            return defaultValue.equals(((CreatorListPreference) pref).getValue());
        }
        if (pref instanceof RangeValuePreference) {
            return defaultValue.equals(((RangeValuePreference) pref).getValue());
        }
        if (pref instanceof DownloadPathPreference) {
            return defaultValue.equals(((DownloadPathPreference) pref).getValue());
        }
        if (pref instanceof TabSelectionPreference) {
            return defaultValue.equals(((TabSelectionPreference) pref).getValue());
        }
        if (pref instanceof StreakPicker || pref instanceof ShareActionChecklistPreference) {
            return setting.isSetToDefault();
        }
        return super.prefIsSetToDefault(pref, setting);
    }

    @Override
    protected boolean preferenceShowsSettingValue(@NonNull Preference pref,
                                                  @NonNull Setting<?> setting) {
        String expected = setting.savedValue() instanceof Enum<?>
                ? ((Enum<?>) setting.savedValue()).name() : String.valueOf(setting.savedValue());
        if (pref instanceof NumberInputPreference) {
            return expected.equals(((NumberInputPreference) pref).getValue());
        }
        if (pref instanceof CreatorListPreference) {
            return expected.equals(((CreatorListPreference) pref).getValue());
        }
        if (pref instanceof RangeValuePreference) {
            return expected.equals(((RangeValuePreference) pref).getValue());
        }
        if (pref instanceof DownloadPathPreference) {
            return expected.equals(((DownloadPathPreference) pref).getValue());
        }
        if (pref instanceof TabSelectionPreference) {
            return expected.equals(((TabSelectionPreference) pref).getValue());
        }
        return super.preferenceShowsSettingValue(pref, setting);
    }

    @Override protected CharSequence initializationErrorTitle(Context context) {
        return L10n.t(context, "Settings couldn't open");
    }

    @Override protected CharSequence initializationErrorSummary(Context context) {
        return L10n.t(context, "Try again, or go back to TikTok.");
    }

    @Override protected CharSequence initializationBackLabel(Context context) {
        return L10n.t(context, "Back");
    }

    @Override protected CharSequence initializationRetryLabel(Context context) {
        return L10n.t(context, "Retry");
    }

    /**
     * Draws Retry as the way forward and Back as the way out.
     *
     * <p>Both were plain rows in the same weight and colour, so the page that opens when settings
     * will not load offered two identical looking choices and no sense of which one to take.
     */
    @Override protected ErrorActionStyler errorActionStyler() {
        // SettingsListAdapter styles the rows again after this, so it applies the same helper.
        return SettingsUi::styleErrorAction;
    }

    @Override protected CharSequence preferenceChangeRecoveredMessage(Context context) {
        return L10n.t(context, "The setting couldn't finish updating. Its saved value is shown.");
    }

    @Override protected CharSequence preferenceChangeRecoveryFailedMessage(Context context) {
        return L10n.t(context,
                "Settings couldn't refresh completely. Reopen settings and try again.");
    }

    /**
     * A choice row keeps its own summary, the chosen label with the restart note under it when
     * its setting needs one. The shared sync writes the bare label over that, which is how the
     * Proxy type and Store installer rows lost the note. A value the row has no label for still
     * takes the shared path, which shows the raw value.
     */
    @Override
    protected void updateListPreferenceSummary(android.preference.ListPreference list,
                                               Setting<?> setting) {
        if (list instanceof ChoicePreference
                && list.findIndexOfValue(setting.savedValue().toString()) >= 0) {
            ((ChoicePreference) list).showValue();
            return;
        }
        super.updateListPreferenceSummary(list, setting);
    }

    /**
     * A row its parent has greyed says which switch would turn it on.
     *
     * <p>Four rows grey out when their parent is off and said nothing about it, so the row read
     * as broken and a screen reader announced only "dimmed". The parent's own title is read off
     * its row rather than kept in a second list, because both rows are always on the same page
     * and a title kept twice is a title that drifts.
     */
    @Override
    protected void updatePreferenceAvailability(Preference pref, Setting<?> setting) {
        super.updatePreferenceAvailability(pref, setting);
        Context context = getActivity();
        if (context == null || pref.getKey() == null) return;
        String appended = reasonSummaries.remove(pref);
        if (appended != null) {
            RowMarks.noteWaiting(pref, null);
            CharSequence current = pref.getSummary();
            if (current != null && current.toString().endsWith(appended)) {
                pref.setSummary(current.toString().substring(0, current.length() - appended.length()));
            }
        }
        if (setting.isAvailable()) return;
        String note = waitingNote(context, setting, key -> {
            Preference row = findPreference(key);
            return row == null ? null : row.getTitle();
        });
        if (note == null) return;
        CharSequence summary = pref.getSummary();
        String body = summary == null ? "" : summary.toString();
        // A number row's summary is lines ("0 to 1,000 videos", "Current: Off"), and a space ran
        // the note into the last of them; it gets a line of its own there, and follows the
        // sentence on a prose row. A choice row's summary is its value, "1.5x" or "Video", which
        // read as "Video Turn on ... first." run on, so it gets its own line there too.
        boolean ownLine = body.contains("\n") || pref instanceof android.preference.ListPreference;
        String reason = body.isEmpty() ? note : (ownLine ? "\n" : " ") + note;
        // The page keeps only this line in sight under a greyed row; its description waits behind "?".
        RowMarks.noteWaiting(pref, note);
        if (body.endsWith(reason)) return;
        pref.setSummary(body + reason);
        reasonSummaries.put(pref, reason);
    }

    /**
     * What a row its parent holds back says: the switch to turn on first, or off, or the field to
     * fill, named by the title {@code titleOf} gives that parent's key. Null when no parent has a
     * title to name.
     */
    static String waitingNote(Context context, Setting<?> setting, TitleOf titleOf) {
        String parentTitle = null;
        Setting<?> named = null;
        boolean turnOff = false;
        for (Setting<?> parent : setting.getParentSettings()) {
            CharSequence title = titleOf.of(parent.key);
            if (title == null || title.length() == 0) continue;
            // A switch that's on can only hold the row back by being on (Setting.parentNot, as
            // Double tap waits on Double tap by corner), so it's named with "Turn off". "Turn on"
            // sent the reader to a switch already on (#555). A switch that's off goes first.
            boolean on = parent instanceof app.morphe.extension.shared.settings.BooleanSetting
                    && Boolean.TRUE.equals(parent.savedValue());
            if (parentTitle == null || turnOff && !on) {
                parentTitle = title.toString();
                named = parent;
                turnOff = on;
            }
            if (!on) break;
        }
        if (parentTitle == null) return null;
        // The translation service's rows wait on a choice, not a switch (#852).
        if (named == Settings.COMMENT_TRANSLATION_SERVICE) {
            return setting == Settings.COMMENT_TRANSLATION_KEY
                    ? L10n.f(context, "Pick a service other than TikTok in %1$s first.", parentTitle)
                    : L10n.f(context, "Pick %1$s in %2$s first.", L10n.t(context, "OpenAI-compatible"), parentTitle);
        }
        // The YTDLnis rows wait on a text field holding one app's package, not on a switch, so
        // "Turn on" sent the reader looking for a toggle that isn't there.
        return named == Settings.EXTERNAL_DOWNLOADER_PACKAGE
                ? L10n.f(context, "Put %1$s in %2$s first.", Settings.YTDLNIS_PACKAGE_NAME, parentTitle)
                : turnOff ? L10n.f(context, "Turn off %1$s first.", parentTitle)
                : L10n.f(context, "Turn on %1$s first.", parentTitle);
    }

    /** A setting key's row title, from the page shown or from the search index. */
    interface TitleOf {
        CharSequence of(String key);
    }

    /** The paused status card's action: safe mode, the switch and the marker file all go. */
    final void turnHushfeedBackOn() {
        Context context = getActivity();
        if (context == null) return;
        boolean pausedBefore = BaseSettings.PAUSED.savedValue();
        boolean safeModeBefore = BaseSettings.SAFE_MODE.savedValue();
        // What this process runs with goes on record before the save. The store's listener
        // reaches this page as soon as the save lands and reads the value "before" the change
        // from the setting, which by then already holds the new one, so it would record the
        // switch as never having changed and the restart it owes would go unsaid.
        noteRestartPending(BaseSettings.PAUSED, pausedBefore);
        noteRestartPending(BaseSettings.SAFE_MODE, safeModeBefore);
        boolean turnedOn = HushfeedPause.turnBackOn(context);
        // A save that didn't land leaves the switch where it was, and the row says so.
        boolean notSaved = BaseSettings.SAFE_MODE.savedValue() || BaseSettings.PAUSED.savedValue();
        Preference row = findPreference(BaseSettings.PAUSED.key);
        if (row instanceof TogglePreference) ((TogglePreference) row).setChecked(BaseSettings.PAUSED.savedValue());
        noteRestartPending(BaseSettings.PAUSED, pausedBefore);
        noteRestartPending(BaseSettings.SAFE_MODE, safeModeBefore);
        if (turnedOn && HushfeedPause.reason() == HushfeedPause.Reason.MARKER_FILE) {
            // The file is no setting, but the start it paused owes a restart all the same.
            AbstractPreferenceFragment.restartPending.add(HushfeedPause.MARKER_FILE_NAME);
            onRestartPendingChanged();
        }
        refreshStatusCard();
        if (turnedOn) {
            SettingsActionBanner.showRestart(context,
                    L10n.t(context, "Hushfeed turns back on when TikTok restarts."));
        } else if (notSaved) {
            SettingsActionBanner.showNotice(context, L10n.t(context, "Couldn't save the change. Try again."));
        } else {
            SettingsActionBanner.showNotice(context, L10n.t(context,
                    "The file hushfeed-safe-mode couldn't be removed. Delete it from TikTok's folder under Android/data to turn Hushfeed back on."));
        }
    }

    /** The status card says again whether the next start still runs paused. */
    final void refreshStatusCard() {
        Preference status = findPreference(SettingsStatusPreference.KEY);
        if (status instanceof SettingsStatusPreference) ((SettingsStatusPreference) status).refresh();
    }
}
