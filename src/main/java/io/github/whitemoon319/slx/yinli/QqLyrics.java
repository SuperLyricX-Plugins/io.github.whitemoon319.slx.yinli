/*
 * Copyright (c) 2026 WhiteMoon319
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.whitemoon319.slx.yinli;

import com.hchen.superlyricx.plugin.api.*;
import com.hchen.hooktool.kt.HookGroup;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class QqLyrics implements AppHookPlugin {
    private static final AtomicBoolean started=new AtomicBoolean();
    private static final int READY=70;
    private final AtomicLong sequence=new AtomicLong();
    private final Documents documents=new Documents();
    private final ScheduledThreadPoolExecutor worker=new ScheduledThreadPoolExecutor(1, r->{
        Thread t=new Thread(r,"Yinli-local-lyrics"); t.setDaemon(true); return t;
    });
    private AppHookContext context;
    private volatile Binding binding;
    private HookGroup group;

    private String lastId;
    @Override public void onHookPackage(AppHookContext ctx) {
        if (!LocalFirst.QQ.equals(ctx.getPackageName())) return;
        // ApplicationInfo.processName can name the main process in every service.
        String process=android.app.Application.getProcessName();
        if (process==null || process.isEmpty()) process=ctx.getProcessName();
        if (!LocalFirst.QQ.equals(process) || !started.compareAndSet(false,true)) return;
        context=ctx;
        worker.setRemoveOnCancelPolicy(true);
        worker.setKeepAliveTime(10,TimeUnit.SECONDS);
        worker.allowCoreThreadTimeOut(true);
        worker.execute(this::install);
    }
    private void install() {
        try {
            binding=Binding.resolve(context);
        } catch (Throwable error) {
            context.getLogger().w("QQ lyric discovery unavailable",error);
            return;
        }
        try {
            // Use the host's HookTool entry. Do not link the plugin to a particular Xposed ABI.
            group=HookEntry.listen(binding.dispatch,(loader,state)->signal(loader,state==READY));
            if (group==null || group.handles().isEmpty()) throw new IllegalStateException("No registered listener");
            context.getLogger().i("QQ lyric listener ready (HookTool 4)");
        } catch (Throwable error) {
            context.getLogger().w("QQ lyric registration failed, using local snapshots",error);
        }
        worker.schedule(this::observe,250,TimeUnit.MILLISECONDS);
    }
    // Serialized on worker. The bridge may report a track several times as duration, artwork
    // and media ID arrive. A new resolution clears the previous full frame in SuperLyricX.
    private String session, reason;
    private long position=-1, changeTime;
    private int idle, misses;
    private Object submittedDoc;
    private boolean delivered;
    private ScheduledFuture<?> pending;
    private final AtomicBoolean noticeQueued=new AtomicBoolean();
    private void signal(Object loader,boolean ready) {
        if (!ready || !binding.player.isInstance(loader)) return;
        sequence.incrementAndGet();
        if (noticeQueued.compareAndSet(false,true)) worker.schedule(()->{
            noticeQueued.set(false);
            if (pending!=null) pending.cancel(false);
            observe();
        },60,TimeUnit.MILLISECONDS);
    }
    private static String identity(TrackSnapshot t) {
        return t.getMediaId()+"\n"+t.getTitle()+"\n"+t.getArtist()+"\n"+t.getDurationMs()+"\n"+t.getAlbum()+"\n"+t.getArtHash();
    }
    private void observe() {
        long delay=4500;
        try {
            AppPluginBridge bridge=context.getBridge();
            TrackSnapshot t=bridge.currentTrack();
            if (t==null || !LocalFirst.QQ.equals(t.getPackageName())) {
                session=null; submittedDoc=null; delivered=false;
                delay=++idle<4?1500:6000;
                return;
            }
            idle=0;
            String key=identity(t);
            long now=System.nanoTime();
            if (!key.equals(session) || (position>15000 && t.getPositionMs()>=0 && t.getPositionMs()<5000)) {
                session=key; reason=null; misses=0; changeTime=now; submittedDoc=null;
                delivered=false; lastId=null;
            }
            position=t.getPositionMs();
            long age=(now-changeTime)/1000000;
            delay=age<3000 ? 450 : t.isPlaying()?1800:4500;
            if (t.getTitle().trim().isEmpty()) return;
            Object loader=binding.current();
            Object doc=loader!=null && binding.state.getInt(loader)==READY ? binding.document.get(loader) : null;
            if (delivered && (doc==null || doc==submittedDoc)) return;
            if (!delivered && age>14000 && doc==null && ++misses%4!=0) return;
            deliver(bridge,t,loader,doc,sequence.get());
        } catch (Exception | LinkageError e) {
            logOnce("read failed "+e.getClass().getSimpleName());
        } finally {
            pending=worker.schedule(this::observe,delay,TimeUnit.MILLISECONDS);
        }
    }
    private void logOnce(String status) {
        if (status.equals(reason)) return;
        reason=status;context.getLogger().i("Local lyric: "+status);
    }
    private static String titleKey(String text) {
        if (text==null) return "";
        return java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFKC).trim()
                .replaceFirst("(?i)\\.(mp3|flac|wav|m4a|aac|ogg|ape|opus)$","")
                .replaceFirst("(?i)^(?:track\\s*)?\\d{1,3}\\s*[-._]\\s*","")
                .replaceFirst("^[♪♫🎵🎶]+\\s*","").replaceAll("\\s+"," ").trim();
    }
    static boolean matches(TrackSnapshot t,String title,String artist,long duration) {
        if (t==null || !LocalFirst.QQ.equals(t.getPackageName())) return false;
        String name=titleKey(title);
        if (name.isEmpty() || !name.equalsIgnoreCase(titleKey(t.getTitle()))) return false;
        boolean known=duration>0 && t.getDurationMs()>0;
        if (known && Math.abs(duration-t.getDurationMs())>2000) return false;
        String a=normalize(artist), b=normalize(t.getArtist());
        if (a.isEmpty() || b.isEmpty()) return known;
        if (a.equalsIgnoreCase(b)) return true;
        return known && Math.abs(duration-t.getDurationMs())<=1000 &&
                (oneOf(artist,b) || oneOf(t.getArtist(),a));
    }
    private static boolean oneOf(String list,String name) {
        for(String part:list.split("[、,，/&；;]")) if (normalize(part).equalsIgnoreCase(name)) return true;
        return false;
    }
    private static String normalize(String artist) {
        return artist==null?"":artist.replaceAll("[\\s、,，/&；;]+","");
    }
    private boolean sameTrack(TrackSnapshot t,Object song) throws Exception {
        return song!=null && matches(t,(String)binding.title.invoke(song),(String)binding.artist.invoke(song),(Long)binding.duration.invoke(song));
    }
    private void deliver(AppPluginBridge bridge,TrackSnapshot t,Object loader,Object doc,long n) throws Exception {
        Object song=loader==null?null:binding.song.get(loader);
        boolean aligned=sameTrack(t,song);
        boolean cache=false;
        List<PluginLyricLine> lines=Collections.emptyList();
        if (aligned && doc!=null) lines=documents.lines(doc,(Long)binding.duration.invoke(song));
        String record=null;
        if (lines.isEmpty()) {
            if (delivered) return;
            Object playing=binding.playingSong();
            if (playing!=null && !sameTrack(t,playing)) { logOnce("waiting for media metadata");return; }
            if (playing!=null) song=playing;
            else if (!aligned) {logOnce(loader==null?"no active loader":"song mismatch");return;}
            String dir=context.getApplicationInfo().dataDir;
            if (dir!=null && context.getConfig().getBoolean("yinli_cache",true)) {
                record=binding.recordKey(song);
                if (record!=null) lines=YinliCache.read(new java.io.File(dir),record,t,context.getParser());
            }
            if (lines.isEmpty()) {logOnce(doc==null?"waiting for local document":"no readable lines");return;}
            cache=true;
        }
        if (context.getConfig().getBoolean("estimate_words",true)) lines=WordTiming.estimate(lines,t.getDurationMs());
        PluginLyricDoc output=Documents.fit(lines,t);
        if (output==null) {logOnce("document too large");return;}
        if (n!=sequence.get()) return;
        if (cache) {
            Object active=binding.playingSong();
            if (active==null && loader!=null && binding.current()==loader) active=binding.song.get(loader);
            if (!sameTrack(t,active) || !record.equals(binding.recordKey(active))) return;
        } else if (binding.current()!=loader || binding.song.get(loader)!=song || binding.document.get(loader)!=doc || binding.state.getInt(loader)!=READY) return;
        TrackSnapshot latest=bridge.currentTrack();
        if (n!=sequence.get() || latest==null || !LocalFirst.QQ.equals(latest.getPackageName()) || !identity(latest).equals(session)) return;
        if (delivered && output.getLyricId().equals(lastId)) { submittedDoc=doc; return; }
        boolean ok=bridge.submitLyric(LocalFirst.QQ,output,new SubmitOptions(0L,false,cache?"音璃 · 本地缓存":"音璃 · QQ 本地歌词"));
        if (ok) {
            lastId=output.getLyricId(); submittedDoc=cache?null:doc; delivered=true; reason=null;
            int timed=0;
            for (PluginLyricLine line:output.getLines()) if (!line.getWords().isEmpty()) timed++;
            context.getLogger().i("Local lyric accepted, lines="+output.getLines().size()+" wordLines="+timed+" source="+(cache?"cache":"qq"));
        } else logOnce("declined by host");
    }
}
