/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import static app.morphe.extension.tiktok.blockauthor.Reflect.invoke;
import static app.morphe.extension.tiktok.blockauthor.Reflect.readField;

import app.morphe.extension.tiktok.SignedInUser;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import java.lang.reflect.Method;
import java.util.List;

/** The editor copies the draft key into its edit model, but leaves the owner on the saved draft. */
@SuppressWarnings("unused")
public final class DraftPhotoExport {
    private static volatile DraftPhotoExport restored;
    private final String key;
    private final String owner;

    private DraftPhotoExport(String key, String owner) {
        this.key = key;
        this.owner = owner;
    }

    /** Keep only the current restoration in memory. A new or unreadable draft invalidates it. */
    public static void restore(String key, String owner, boolean published) {
        restored = !published && key != null && !key.trim().isEmpty()
                && owner != null && owner.matches("[1-9][0-9]{0,29}") && owner.equals(SignedInUser.id())
                ? new DraftPhotoExport(key, owner) : null;
    }

    /** Called only in the image compiler's isEditSave branch, including its gallery callback. */
    public static boolean watermark(Object edit, boolean original) {
        DraftPhotoExport draft = restored;
        if (!original || draft == null || !DownloadsPatch.shouldRemoveWatermark()
                || !draft.owner.equals(SignedInUser.id())
                || !draft.key.equals(invoke(edit, "getDraftPrimaryKey"))) return original;

        Object creative = readField(edit, "creativeModel");
        Object info = readField(creative, "draftInfoModel");
        Object local = readField(creative, "editSaveLocalModel");
        Object labels = readField(local, "aigcInfoList");
        if (!Boolean.FALSE.equals(readField(info, "isPublishedDraft"))
                || !"".equals(readField(info, "publishedAwemeId"))
                || !Long.valueOf(0).equals(readField(info, "publishedTime"))
                || !Integer.valueOf(-1).equals(readField(info, "draftAIGCType"))
                || !Boolean.FALSE.equals(readField(local, "forceSaveWithWatermark"))
                || !Boolean.FALSE.equals(readField(local, "isAiSelf"))
                || !Boolean.FALSE.equals(readField(local, "isFromDMPanel"))
                || !(labels instanceof List) || !((List<?>) labels).isEmpty()) {
            return original;
        }
        for (String source : OTHER_SOURCES) {
            if (!Boolean.FALSE.equals(invoke(edit, source))) return original;
        }
        return !emptySource(edit, "getFromItemId") || !emptySource(edit, "getShareId");
    }

    private static final String[] OTHER_SOURCES = {
            "isDuet", "isStitchMode", "isPhotoSwap", "isEnterFromLinkShare",
            "isEnterFromDM", "isCommentReply", "isSilentShare", "isStoryEditMode"
    };

    // TikTok uses both null and "" for these optional IDs. A missing or failing getter is unknown.
    private static boolean emptySource(Object edit, String getter) {
        Method method = Reflect.method(edit.getClass(), getter);
        if (method == null) return false;
        try {
            Object value = method.invoke(edit);
            return value == null || "".equals(value);
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }
}
