/*
 * Copyright 2026 Hushfeed contributors
 * https://github.com/SysAdminDoc/hushfeed
 */
package com.ss.android.ugc.aweme.share;

import com.ss.android.ugc.aweme.services.watermark.WaterMarkBuilder;

/** 48.4.2's share service: one obfuscated method wraps a user for the watermark (LJJIJIL). */
public interface ShareDependService {
    /** Stands for the User the post's author is. */
    final class User {
        public final String name;
        public User(String name) { this.name = name; }
    }
    final class Wrapped implements WaterMarkBuilder.Creator {
        public final User user;
        public Wrapped(User user) { this.user = user; }
    }
    Wrapped LJJIJIL(User user);
    String LJJIJI(User user);
}
