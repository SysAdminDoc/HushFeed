/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.download;

import android.util.Base64;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import javax.net.ssl.HttpsURLConnection;

final class WebDav {
    interface Connection { HttpsURLConnection open(URL url) throws IOException; }
    interface Permit { boolean allowed(); }

    private WebDav() { }

    /** Only a user-entered HTTPS collection. No request or redirect gets to choose the host. */
    static String folder(String input) throws IOException {
        try {
            URI uri = new URI(input);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getRawFragment() != null || uri.getRawQuery() != null
                    || uri.getPort() > 65535 || uri.getPort() == 0 || !uri.normalize().equals(uri)) {
                throw new IOException("Invalid WebDAV folder");
            }
            String folder = uri.toASCIIString();
            return folder.endsWith("/") ? folder : folder + "/";
        } catch (URISyntaxException invalid) {
            // The user's text, even a credential pasted in the wrong field, stays out of logs.
            throw new IOException("Invalid WebDAV folder");
        }
    }

    static String authorization(String user, String password) throws IOException {
        if (user.isEmpty() || user.indexOf(':') >= 0 || password.isEmpty()) throw new IOException("Missing credentials");
        return "Basic " + Base64.encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    static boolean put(String collection, String authorization, FileInputStream source, Connection connections,
            Permit permit) throws IOException {
        long length = source.getChannel().size();
        MediaBudget.checkTransferLength(length);
        if (length == 0) return false;
        URL url = new URL(folder(collection) + UUID.randomUUID() + ".mp4");
        MediaBudget.Deadline deadline = MediaBudget.deadline();
        for (int attempt = 0; attempt < 3; attempt++) {
            if (!permit.allowed() || (SaveNetwork.strict() && !SaveNetwork.unmeteredNow())) return false;
            source.getChannel().position(0);
            HttpsURLConnection request = null;
            String retryAfter = null;
            try {
                request = connections.open(url);
                request.setInstanceFollowRedirects(false);
                request.setUseCaches(false);
                request.setRequestMethod("PUT");
                request.setDoOutput(true);
                request.setConnectTimeout(MediaBudget.timeoutMillis(deadline, 15_000));
                request.setReadTimeout(MediaBudget.timeoutMillis(deadline, 30_000));
                request.setRequestProperty("Authorization", authorization);
                request.setRequestProperty("If-None-Match", "*");
                request.setRequestProperty("Content-Type", "video/mp4");
                request.setFixedLengthStreamingMode(length);
                try (OutputStream output = request.getOutputStream()) {
                    long copied = MediaFileWriter.copy(source, output, length, deadline, null, null, (done, count) -> {
                        if (!permit.allowed() || !SaveNetwork.allowed()) throw new IOException("Upload stopped");
                    });
                    if (copied != length) return false;
                }
                int status = request.getResponseCode();
                if (status == 200 || status == 201 || status == 204) return true;
                if (!MediaBudget.isTransientStatus(status)) return false;
                retryAfter = request.getHeaderField("Retry-After");
            } catch (IOException failure) {
                if (!MediaBudget.isRetryableTransport(failure)) throw failure;
            } finally {
                if (request != null) request.disconnect();
            }
            if (attempt < 2) MediaBudget.waitBeforeRetry(retryAfter, attempt, deadline);
        }
        return false;
    }
}
