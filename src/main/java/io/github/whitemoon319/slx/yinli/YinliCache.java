/*
 * Copyright (c) 2026 WhiteMoon319
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.whitemoon319.slx.yinli;

import com.hchen.superlyricx.plugin.api.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import org.json.JSONObject;

/** Read a single exact song key. No directory listing, audio, account or network access. */
final class YinliCache {
    static String key(String track) throws Exception {
        byte[] hash=MessageDigest.getInstance("SHA-256").digest(track.getBytes(StandardCharsets.UTF_8));
        StringBuilder result=new StringBuilder();
        for (int i=0;i<20;i++) result.append(Integer.toHexString(256+(hash[i]&255)).substring(1));
        return result.toString();
    }
    static List<PluginLyricLine> read(File root,String identity,TrackSnapshot track,PluginLyricParser parser) throws Exception {
        if (root==null || identity==null || parser==null) return Collections.emptyList();
        String id=key(identity);
        File base=root.getCanonicalFile();
        for (String kind:new String[]{"manual","lyrics"}) {
            File f=new File(base,"files/yinli/"+kind+"/"+id);
            if (!f.isFile() || !f.equals(f.getCanonicalFile())) continue;
            long size=f.length();
            if (size<=0 || size>420000) continue;
            byte[] body=new byte[(int)size];
            try (DataInputStream input=new DataInputStream(Files.newInputStream(f.toPath(),LinkOption.NOFOLLOW_LINKS))) {
                input.readFully(body);
                if (input.read()!=-1) continue;
            }
            JSONObject stored=new JSONObject(new String(body,StandardCharsets.UTF_8));
            for (LyricFormatHint format:new LyricFormatHint[]{LyricFormatHint.YRC,LyricFormatHint.LRC}) {
                String raw=stored.optString(format==LyricFormatHint.YRC?"yrc":"lrc", "");
                if (raw.isEmpty() || raw.equals("null")) continue;
                PluginLyricDoc parsed=parser.parse(raw,format,track.getTitle(),track.getArtist(),track.getAlbum(),track.getDurationMs(),"yinli-slx:"+id);
                if (parsed==null || parsed.getLines().isEmpty() || parsed.getLines().size()>2500) continue;
                List<PluginLyricLine> clean=new ArrayList<>();
                for (PluginLyricLine line:parsed.getLines()) {
                    if (line.getText().trim().isEmpty() || Documents.placeholder(line.getText().trim()) || line.getStartMs()<0 || line.getEndMs()<=line.getStartMs()) continue;
                    if (track.getDurationMs()>0 && line.getStartMs()>=track.getDurationMs()) continue;
                    clean.add(line);
                }
                if (!clean.isEmpty()) return clean;
            }
        }
        return Collections.emptyList();
    }
}
