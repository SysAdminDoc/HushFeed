/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.tiktok.blockauthor.Reflect;
import com.ss.android.ugc.aweme.base.model.UrlModel;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The watermarked file TikTok's own Save video asks for first (#873). {@code Video.miscDownloadAddrs}
 * is a JSON map of scenes to addresses, and the save takes {@code suffix_scene} from it before it
 * falls back to {@code downloadAddr} (LX/1GyK on 48.4.2).
 */
final class MarkedCopy extends UrlModel {
    private static final String SCENE = "suffix_scene";
    private final String uri;
    private final List<String> urls;

    private MarkedCopy(String uri, List<String> urls) {
        this.uri = uri;
        this.urls = urls;
    }

    /** The scene's address, or null when this video lists none that can be fetched. */
    static MarkedCopy of(Object video) {
        String scenes = Reflect.string(video, "getMiscDownloadAddrs", "miscDownloadAddrs");
        if (scenes == null || scenes.isEmpty()) return null;
        try {
            JSONObject scene = new JSONObject(scenes).optJSONObject(SCENE);
            JSONArray listed = scene == null ? null : scene.optJSONArray("url_list");
            if (listed == null) return null;
            List<String> urls = new ArrayList<>();
            for (int i = 0; i < listed.length(); i++) urls.add(listed.optString(i));
            MarkedCopy copy = new MarkedCopy(scene.optString("uri"), urls);
            return VideoDownloads.urls(copy).isEmpty() ? null : copy;
        } catch (JSONException unreadable) {
            Logger.printInfo(() -> "The video's other download addresses can't be read: " + unreadable);
            return null;
        }
    }

    @Override public String getUri() { return uri; }
    @Override public String getUrlKey() { return null; }
    @Override public List<String> getUrlList() { return new ArrayList<>(urls); }
    @Override public long getSize() { return 0; }
}
