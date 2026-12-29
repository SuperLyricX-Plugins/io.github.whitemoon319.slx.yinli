/*
 * Copyright (c) 2026 WhiteMoon319
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.whitemoon319.slx.yinli;

import com.hchen.superlyricx.plugin.api.*;
import java.lang.reflect.*;
import java.util.*;

/** Observes the already parsed objects. Never request a parse, file download or decryption. */
final class Documents {
    private static final long MAX_TIME = 24*60*60*1000L;
    private static final List<PluginLyricWord> NONE = Collections.emptyList();
    private final Map<Class<?>,Shape> shapes = new HashMap<>();
    private static final class Shape {
        final List<Field> lists = new ArrayList<>();
        final List<Field> times = new ArrayList<>();
        final List<Field> texts = new ArrayList<>();
        Shape(Class<?> type) {
            for (Field f : type.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.isSynthetic()) continue;
                if (List.class.isAssignableFrom(f.getType())) lists.add(f);
                else if (f.getType()==long.class) times.add(f);
                else if (f.getType()==String.class) texts.add(f);
                else continue;
                f.setAccessible(true);
            }
        }
        boolean timed() { return times.size()==2 && texts.size()==1; }
        long start(Object o) throws IllegalAccessException { return times.get(0).getLong(o); }
        long duration(Object o) throws IllegalAccessException { return times.get(1).getLong(o); }
        String text(Object o) throws IllegalAccessException { return (String)texts.get(0).get(o); }
    }
    private Shape shape(Object o) { return shapes.computeIfAbsent(o.getClass(),Shape::new); }
    private List<PluginLyricWord> words(Object row,String text,long start,long end) throws IllegalAccessException {
        List<PluginLyricWord> found=NONE;
        for (Field f:shape(row).lists) {
            List<?> items=(List<?>)f.get(row);
            if (items==null || items.isEmpty() || items.size()>512 || items.get(0)==null) continue;
            Shape word=shape(items.get(0));
            if (!word.timed() || !word.lists.isEmpty()) continue;
            List<PluginLyricWord> out=new ArrayList<>();
            StringBuilder joined=new StringBuilder();
            long last=start;
            for (Object item:items) {
                if (item==null || shape(item)!=word) return NONE;
                String value=word.text(item);
                long ms=word.start(item), length=word.duration(item);
                if (value==null || value.isEmpty() || value.length()>text.length() || ms<last || ms>=end || length<=0 || length>MAX_TIME) return NONE;
                joined.append(value);
                if (joined.length()>text.length()) return NONE;
                out.add(new PluginLyricWord(value,ms,Math.min(ms+length,end)));
                last=ms;
            }
            if (!text.contentEquals(joined)) continue;
            if (!found.isEmpty()) return NONE;
            found=out;
        }
        return found;
    }
    static boolean placeholder(String text) {
        return text.contains("音乐来自微云音乐网盘") || text.equals("暂无歌词") || text.equals("歌词加载中") || text.equals("暂无歌词，敬请期待");
    }
    List<PluginLyricLine> lines(Object document,long duration) throws IllegalAccessException {
        if (document==null || shape(document).lists.size()!=1) return Collections.emptyList();
        List<?> raw=(List<?>)shape(document).lists.get(0).get(document);
        if (raw==null || raw.isEmpty() || raw.size()>2500) return Collections.emptyList();
        Object[] rows=raw.toArray();
        List<PluginLyricLine> result=new ArrayList<>();
        int letters=0, remaining=3600;
        long previous=-1;
        for (int i=0;i<rows.length;i++) {
            Object row=rows[i];
            if (row==null || !shape(row).timed()) return Collections.emptyList();
            Shape s=shape(row);
            String text=s.text(row);
            if (text==null || text.trim().isEmpty() || placeholder(text.trim())) continue;
            long ms=s.start(row), len=s.duration(row);
            if (ms<0 || ms>MAX_TIME || (duration>0 && ms>=duration)) continue;
            if (ms<previous || text.length()>2048 || (letters+=text.length())>48000) return Collections.emptyList();
            previous=ms;
            long end=duration>ms ? duration : ms+3000;
            if (i+1<rows.length && rows[i+1]!=null && shape(rows[i+1])==s) {
                long next=s.start(rows[i+1]);
                if (next>ms && next<=MAX_TIME) end=duration>ms ? Math.min(duration,next) : next;
            }
            if (len>0 && len<=MAX_TIME) end=Math.min(end,ms+len);
            List<PluginLyricWord> fragments=remaining>0 ? words(row,text,ms,end) : NONE;
            remaining-=fragments.size();
            result.add(new PluginLyricLine(ms,end,text,null,null,fragments));
        }
        return result;
    }
    static PluginLyricDoc fit(List<PluginLyricLine> lines, TrackSnapshot song) {
        if (lines.isEmpty()) return null;
        String id="yinli-slx:"+Integer.toHexString(Objects.hash(song.getMediaId(),song.getTitle(),song.getArtist(),song.getDurationMs(),lines));
        for (int attempt=0;attempt<2;attempt++) {
            PluginLyricDoc doc=new PluginLyricDoc(lines,song.getTitle(),song.getArtist(),song.getAlbum(),song.getDurationMs(),id);
            if (doc.toJsonString().length()<=180000) return doc;
            if (attempt==0) {
                List<PluginLyricLine> compact=new ArrayList<>();
                for (PluginLyricLine l:lines) compact.add(new PluginLyricLine(l.getStartMs(),l.getEndMs(),l.getText()));
                lines=compact;
            }
        }
        return null;
    }
}
