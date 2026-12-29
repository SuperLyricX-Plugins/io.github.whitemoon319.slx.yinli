/*
 * Copyright (c) 2026 WhiteMoon319
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.whitemoon319.slx.yinli;

import com.hchen.superlyricx.plugin.api.*;
import java.io.File;
import java.lang.reflect.*;
import java.util.*;

/** Signature validation is identical for cached and newly discovered results. */
final class Binding {
    final Method dispatch,title,artist,duration;
    final Field song,document,state,active,singleton;
    final Class<?> player;
    private Method environment,playing,id,path;
    Object playingSong() {
        if (environment==null || playing==null) return null;
        try { Object api=environment.invoke(null); return api==null?null:playing.invoke(api); }
        catch (Exception | LinkageError ignored) { return null; }
    }
    String recordKey(Object current) throws Exception {
        if (id==null || current==null) return null;
        String p=path==null?null:(String)path.invoke(current);
        if (p!=null && !p.isEmpty() && new File(p).isFile()) return "file:"+p;
        return "song:"+id.invoke(current)+":"+title.invoke(current)+":"+artist.invoke(current);
    }
    private static Field field(Class<?> c,String name,Class<?> type) throws ReflectiveOperationException {
        Field f=c.getDeclaredField(name);
        if (Modifier.isStatic(f.getModifiers()) || f.getType()!=type) throw new NoSuchFieldException();
        f.setAccessible(true); return f;
    }
    private static Method getter(Class<?> c,String name,Class<?> ret) throws ReflectiveOperationException {
        Method m=c.getMethod(name);
        if (Modifier.isStatic(m.getModifiers()) || m.getReturnType()!=ret) throw new NoSuchMethodException();
        return m;
    }
    Binding(ClassLoader cl, Discovery d) throws ReflectiveOperationException {
        Class<?> loader=cl.loadClass(d.base), owner=cl.loadClass(d.manager), model=cl.loadClass(DexScan.dot(Discovery.SONG));
        player=cl.loadClass(d.player);
        if (player.getSuperclass()!=loader || !Modifier.isAbstract(loader.getDeclaredMethod(d.dispatch,int.class).getModifiers()))
            throw new NoSuchMethodException();
        dispatch=player.getDeclaredMethod(d.dispatch,int.class);
        if (Modifier.isStatic(dispatch.getModifiers()) || Modifier.isAbstract(dispatch.getModifiers()) || dispatch.getReturnType()!=void.class)
            throw new NoSuchMethodException();
        Field instance=null;
        for (Field f:owner.getDeclaredFields()) if (Modifier.isStatic(f.getModifiers()) && f.getType()==owner) {
            if (instance!=null) throw new NoSuchFieldException("ambiguous manager");
            instance=f;
        }
        singleton=Objects.requireNonNull(instance); singleton.setAccessible(true);
        active=field(owner,d.active,player);
        song=field(loader,d.song,model); state=field(loader,d.stateField,int.class);
        document=field(loader,d.document,cl.loadClass(d.lyricType));
        title=getter(model,d.title,String.class); artist=getter(model,d.artist,String.class); duration=getter(model,d.duration,long.class);
        try {
            if (!"-".equals(d.songId)) id=getter(model,d.songId,long.class);
            if (!"-".equals(d.path)) path=getter(model,d.path,String.class);
        } catch (ReflectiveOperationException ignored) { id=null; }
        if (!"-".equals(d.envOwner)) try {
            Method method=cl.loadClass(d.envOwner).getMethod(d.envMethod);
            if (Modifier.isStatic(method.getModifiers()) && method.getReturnType().isInterface()) {
                playing=getter(method.getReturnType(),"getPlaySong",model);
                environment=method;
            }
        } catch (ReflectiveOperationException | LinkageError ignored) { environment=null; }
    }
    boolean canReadPlaying(){return environment!=null;
    }
    Object current() throws ReflectiveOperationException {
        Object manager=singleton.get(null);
        return manager==null ? null : active.get(manager);
    }
    static String pack(Discovery d) {
        return String.join("|",d.base,d.player,d.manager,d.active,d.song,d.document,d.dispatch,d.title,d.artist,d.duration,d.lyricType,d.stateField,d.songId,d.path,d.envOwner,d.envMethod);
    }
    static Discovery unpack(String value) {
        String[] p=value.split("\\|",-1);
        if (p.length!=16 || Arrays.asList(p).contains("")) throw new IllegalArgumentException();
        Discovery d=new Discovery();
        d.base=p[0]; d.player=p[1]; d.manager=p[2]; d.active=p[3]; d.song=p[4]; d.document=p[5];
        d.dispatch=p[6]; d.title=p[7]; d.artist=p[8]; d.duration=p[9]; d.lyricType=p[10]; d.stateField=p[11]; d.songId=p[12]; d.path=p[13]; d.envOwner=p[14]; d.envMethod=p[15];
        return d;
    }
    static Binding resolve(AppHookContext ctx) throws Exception {
        List<String> paths=new ArrayList<>();
        paths.add(ctx.getApplicationInfo().sourceDir);
        String[] splits=ctx.getApplicationInfo().splitSourceDirs;
        if (splits!=null) Collections.addAll(paths,splits);
        long stamp=1;
        for (String path:paths) {
            File f=new File(path);
            if (!f.isFile()) throw new java.io.IOException("missing APK");
            stamp=31*(31*stamp+path.hashCode())+f.lastModified()+f.length();
        }
        String key="lyric_3";
        PluginDexCache cache=null;
        try {
            cache=ctx.getDexKit().cacheFor(LocalFirst.QQ,stamp & Long.MAX_VALUE);
            String stored=cache.getString(key);
            if (stored!=null) return new Binding(ctx.getAppClassLoader(),unpack(stored));
        } catch (Exception | LinkageError ignored) { /* Rescan if no cache or invalid symbols. */ }
        Discovery found=Discovery.scan(paths.toArray(new String[0]));
        Binding binding=new Binding(ctx.getAppClassLoader(),found);
        if (cache!=null) try { cache.putString(key,pack(found)); } catch (RuntimeException ignored) {}
        return binding;
    }
}
