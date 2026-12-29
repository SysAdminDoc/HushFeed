/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package app.morphe.extension.tiktok.translation;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * The one connection comment translation opens itself (#852): a POST to the service the reader
 * picked, with the address and headers {@link TranslationService} built. Only ever started by a
 * comment TikTok is translating while a service other than TikTok's is picked.
 *
 * <p>No redirect is followed, so the key in a header never goes to a host the reader didn't
 * pick, and a reply is read up to {@link #MOST_BYTES} at most.
 */
final class TranslationClient {
    /** A reply longer than this isn't a page of translated comments. */
    static final int MOST_BYTES = 1 << 20;

    /** Sends one request. The real one connects; tests hand in canned replies. */
    interface Transport {
        Reply post(TranslationService.Request request, int timeoutMs) throws IOException;
    }

    /** What came back: the HTTP status and the body as text. */
    static final class Reply {
        final int status;
        final String body;

        Reply(int status, String body) {
            this.status = status;
            this.body = body;
        }
    }

    static final Transport HTTP = new Transport() {
        @Override public Reply post(TranslationService.Request request, int timeoutMs) throws IOException {
            long deadline = System.currentTimeMillis() + timeoutMs;
            HttpURLConnection connection = (HttpURLConnection) new URL(request.url).openConnection();
            try {
                connection.setRequestMethod("POST");
                connection.setInstanceFollowRedirects(false);
                connection.setUseCaches(false);
                connection.setConnectTimeout(timeoutMs);
                connection.setReadTimeout(timeoutMs);
                connection.setDoOutput(true);
                for (Map.Entry<String, String> header : request.headers.entrySet()) {
                    connection.setRequestProperty(header.getKey(), header.getValue());
                }
                byte[] body = request.body.getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(body.length);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body);
                }
                // What's left of the time allowed, so a slow connect and a slow answer don't add up.
                connection.setReadTimeout((int) Math.max(1_000L, deadline - System.currentTimeMillis()));
                int status = connection.getResponseCode();
                InputStream in = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
                return new Reply(status, in == null ? "" : read(in));
            } finally {
                connection.disconnect();
            }
        }
    };

    private TranslationClient() {
    }

    private static String read(InputStream in) throws IOException {
        try (InputStream stream = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = stream.read(buffer)) != -1) {
                if (out.size() + read > MOST_BYTES) throw new IOException("The reply is too long");
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
