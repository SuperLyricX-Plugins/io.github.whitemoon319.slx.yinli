/*
 * Copyright (c) 2026 WhiteMoon319
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.whitemoon319.slx.yinli;

import com.hchen.superlyricx.plugin.api.*;

/** This entry runs before the host starts metadata search or audio recognition. */
public final class LocalFirst implements LyricResolverPlugin {
    static final String QQ = "com.tencent.qqmusic";
    @Override public ResolveResult resolve(TrackResolveContext context) {
        if (context.isCancelled() || !QQ.equals(context.getTrack().getPackageName()))
            return new ResolveResult.Proceed();
        int wait = 3500;
        boolean fallback = false;
        try {
            PluginConfig cfg = context.getConfig();
            wait = Math.max(1000, Math.min(12000, cfg.getInt("wait_ms", wait)));
            fallback = cfg.getBoolean("allow_fallback", false);
        } catch (RuntimeException ignored) { /* Missing preferences must not opt into network usage. */ }
        return new ResolveResult.Hold(wait, fallback ? TimeoutPolicy.FALLBACK_TO_CORE : TimeoutPolicy.STAY_SILENT);
    }
    @Override public void onLoad(ResolverPluginContext context) {}
    @Override public void onUnload() {}
    @Override public void onPlaybackStateChanged(TrackSnapshot snapshot) {}
}
