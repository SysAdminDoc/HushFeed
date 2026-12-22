package app.morphe.extension.tiktok.notinterested;

import static org.junit.Assert.*;
import org.junit.Test;

public class NotInterestedTest {
    @Test public void acceptsOnlyAnExplicitSuccessStatus() throws Exception {
        assertTrue(NotInterested.succeeded(new Response(new Body(0))));
        assertFalse(NotInterested.succeeded(new Response(new Body(1))));
        assertFalse(NotInterested.succeeded(new Response(null)));
        assertFalse(NotInterested.succeeded(new Object()));
        assertFalse(NotInterested.succeeded(null));
    }
    /**
     * #731: the fields TikTok 48.3.3's own Not interested sends. The creator's id is the post's
     * author's (a post has no author id of its own, so it went missing), the feed is TikTok's
     * number for it, and the sound id belongs to the reason TikTok asks for afterwards.
     */
    @Test public void sendsTheFieldsTikToksOwnNotInterestedSends() {
        Post post = new Post(new Author("6800000000000000001"), new Music("7100000000000000002"));
        assertEquals(java.util.Map.of("author_id", "6800000000000000001", "channel_id", "0"),
                NotInterested.requestFields(post, "homepage_hot"));
        assertEquals("1", NotInterested.requestFields(post, "homepage_follow").get("channel_id"));
        assertEquals("3", NotInterested.requestFields(post, "others_homepage").get("channel_id"));
        assertEquals("a feed TikTok doesn't number", "-1", NotInterested.requestFields(post, "somewhere_new").get("channel_id"));
        assertEquals("-1", NotInterested.requestFields(post, null).get("channel_id"));
        assertFalse("no author, no id", NotInterested.requestFields(new Post(null, null), "homepage_hot").containsKey("author_id"));
    }
    public static final class Post {
        private final Author author;
        private final Music music;
        Post(Author author, Music music) { this.author = author; this.music = music; }
        public Author getAuthor() { return author; }
        public Music getMusic() { return music; }
    }
    public static final class Author {
        private final String uid;
        Author(String uid) { this.uid = uid; }
        public String getUid() { return uid; }
    }
    public static final class Music {
        private final String mid;
        Music(String mid) { this.mid = mid; }
        public String getMid() { return mid; }
    }
    private static final class Response {
        public final Object data;
        Response(Object data) { this.data = data; }
    }
    private static final class Body {
        public final int status_code;
        Body(int status) { status_code = status; }
    }
}
