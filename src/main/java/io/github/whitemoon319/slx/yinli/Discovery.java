/*
 * Copyright (c) 2026 WhiteMoon319
 * SPDX-License-Identifier: GPL-3.0-only
 */

package io.github.whitemoon319.slx.yinli;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import static io.github.whitemoon319.slx.yinli.DexScan.*;

/** Read only the QQ APKs. Never fall back to the names from a particular build. */
final class Discovery {
    static final String SONG = "Lcom/tencent/qqmusicplayerprocess/songinfo/SongInfo;";
    private static final String STR = "Ljava/lang/String;";
    private static final String[] MARKS = {"LyricLoad#Loader", "LyricLoad#LoadObject",
            "LyricLoad#ParseHelper", "LyricLoad#CurrentLoadManager"};
    private final Map<String,ClassInfo> hits = new HashMap<>();
    String stateField, songId, path;
    String envOwner="-", envMethod="-";
    private int score=-1;
    private void findPlayback(DexScan dex) {
        if (!dex.containsString("getPlaySong") || !dex.containsString("getPlayMode")) return;
        Set<String> api=new HashSet<>();
        for (ClassInfo c:dex.classes()) if (c.isInterface() && c.desc.startsWith("Lcom/tencent/")) {
            int songs=0, modes=0;
            for (MethodInfo m:c.methods()) if (m.isPublic() && !m.isStatic()) {
                if (m.name.equals("getPlaySong") && signature(m,SONG)) songs++;
                if (m.name.equals("getPlayMode") && signature(m,"I")) modes++;
            }
            if (songs==1 && modes==1) api.add(c.desc);
        }
        if (api.isEmpty()) return;
        for (ClassInfo c:dex.classes()) if (c.desc.startsWith("Lcom/tencent/")) for (MethodInfo m:c.methods()) {
            if (!m.isPublic() || !m.isStatic() || m.params.length!=0 || !api.contains(m.ret) || m.codeOff==0) continue;
            int weight=m.name.equals("playEnv")?2:0;
            for (Event e:dex.events(m)) if (e.str!=null) {
                if (e.str.contains("playEnv()")) weight+=4;
                if (e.str.contains("IfConnected")) weight-=5;
            }
            if (weight<0 || weight<score) continue;
            if (weight==score) { envOwner=envMethod="-"; continue; }
            score=weight; envOwner=c.dotted(); envMethod=m.name;
        }
    }
    String base, player, manager, active, song, document, dispatch, title, artist, duration, lyricType;

    static Discovery scan(String... paths) throws IOException {
        Discovery result = new Discovery();
        for (String path : paths) try (ZipFile apk = new ZipFile(path)) {
            for (Enumeration<? extends ZipEntry> entries = apk.entries(); entries.hasMoreElements();) {
                ZipEntry e = entries.nextElement();
                if (!e.getName().matches("classes[0-9]*\\.dex")) continue;
                long size = e.getSize();
                if (size < 112 || size > 64L * 1024 * 1024) throw new IOException("dex size");
                byte[] bytes = new byte[(int)size];
                try (DataInputStream in = new DataInputStream(apk.getInputStream(e))) { in.readFully(bytes); }
                result.visit(new DexScan(bytes));
            }
        }
        result.resolve();
        result.hits.clear(); // release DEX buffers before installing callbacks
        return result;
    }
    private static boolean signature(MethodInfo m,String ret,String... args) {
        return ret.equals(m.ret) && Arrays.equals(m.params,args);
    }
    private void visit(DexScan d) {
        findPlayback(d);
        HashSet<Integer> ids=new HashSet<>();
        for (String mark:MARKS) {
            int index=d.stringIndex(mark);
            if (index>=0) ids.add(index);
        }
        // One pass over candidate code. Confirm the reference at instruction boundaries.
        for (ClassInfo c:d.findClassesReferencing(ids)) {
            if (c.desc.contains("$")) continue;
            boolean hasSong=false, ctor=false, parse=false, managerField=false;
            for (FieldInfo f:c.fields()) if (!f.isStatic) {
                hasSong |= SONG.equals(f.type);
                managerField |= f.type.startsWith(c.desc.substring(0,c.desc.length()-1)+"$");
            }
            Set<String> literals=new HashSet<>();
            for (MethodInfo m:c.methods()) {
                ctor |= m.name.equals("<init>") && signature(m,"V",SONG);
                parse |= m.isStatic() && Arrays.equals(m.params,new String[]{STR,"Z","Z"});
                if (m.codeOff!=0) for (Event e:d.events(m)) if(e.str!=null) literals.add(e.str);
            }
            boolean[] shape={c.isAbstract() && hasSong, hasSong && ctor, parse, managerField};
            for (int i=0;i<MARKS.length;i++) if (shape[i] && literals.contains(MARKS[i])) {
                if (hits.put(MARKS[i],c)!=null) throw new IllegalStateException("ambiguous " + MARKS[i]);
            }
        }
    }
    private static String unique(String previous,String next) {
        if (previous!=null && !previous.equals(next)) throw new IllegalStateException("conflicting targets");
        return next;
    }
    private void resolve() {
        for (String mark:MARKS) if (!hits.containsKey(mark)) throw new IllegalStateException("missing "+mark);
        ClassInfo loader=hits.get(MARKS[0]),task=hits.get(MARKS[1]),helper=hits.get(MARKS[2]),owner=hits.get(MARKS[3]);
        base=loader.dotted(); manager=owner.dotted();
        for (FieldInfo f:owner.fields()) if (!f.isStatic) {
            ClassInfo sub=owner.dex.findClass(f.type);
            if (sub!=null && loader.desc.equals(sub.superDesc)) {
                player=unique(player,sub.dotted()); active=unique(active,f.name);
            }
        }
        for (FieldInfo f:loader.fields()) if (!f.isStatic && SONG.equals(f.type)) song=unique(song,f.name);
        String parser=null, doc=null;
        for (MethodInfo m:helper.methods()) if (m.isStatic() && m.isPublic() && m.ret.startsWith("L") &&
                Arrays.equals(m.params,new String[]{task.desc,"I","Z"})) {
            parser=unique(parser,m.name); doc=unique(doc,m.ret);
        }
        if (doc==null) throw new IllegalStateException("missing parse method");
        lyricType=dot(doc);
        Set<String> callbacks=new HashSet<>();
        String state=null;
        for (MethodInfo m:loader.methods()) {
            if (m.isAbstract() && signature(m,"V","I")) callbacks.add(m.name);
            if (m.codeOff==0 || m.isStatic()) continue;
            List<Event> events=loader.dex.events(m);
            boolean setter=false, parsing=false, main=false;
            for (Event e:events) {
                if ("[setState] state=".equals(e.str)) setter=true;
                if (e.str!=null && e.str.contains("[parse]")) main=true;
            }
            for (Event e:events) {
                if (e.method!=null && helper.desc.equals(e.method.cls) && parser.equals(e.method.name)
                        && doc.equals(e.method.ret)) parsing=true;
                if (e.field==null || !loader.desc.equals(e.field.cls)) continue;
                if (setter && e.op==0x59 && "I".equals(e.field.type)) state=unique(state,e.field.name);
                if (main && parsing && e.op==0x5b && doc.equals(e.field.type)) {
                    document=unique(document,e.field.name); break;
                }
            }
        }
        // The concrete current-track callback receives both QQ's parse result and later replacements.
        for (MethodInfo m:loader.methods()) if (m.codeOff!=0 && !m.isStatic() && signature(m,"V")) {
            boolean read=false; String call=null;
            for (Event e:loader.dex.events(m)) {
                if (e.field!=null && e.op==0x52 && loader.desc.equals(e.field.cls) && e.field.name.equals(state)) read=true;
                if (e.method!=null && loader.desc.equals(e.method.cls) && callbacks.contains(e.method.name)
                        && Arrays.equals(e.method.params,new String[]{"I"})) call=e.method.name;
            }
            if (read && call!=null) dispatch=unique(dispatch,call);
        }
        List<String> names=new ArrayList<>(), numbers=new ArrayList<>();
        for (MethodInfo m:task.methods()) if (m.name.equals("<init>") && signature(m,"V",SONG)) {
            for (Event e:task.dex.events(m)) if (e.method!=null && SONG.equals(e.method.cls) && e.method.params.length==0) {
                if (STR.equals(e.method.ret)) names.add(e.method.name);
                if ("J".equals(e.method.ret)) numbers.add(e.method.name);
            }
        }
        if (names.size()<3 || numbers.size()!=2) throw new IllegalStateException("song readers");
        title=names.get(0); artist=names.get(1); duration=numbers.get(1);
        songId=numbers.get(0); path=names.size()==4 ? names.get(3) : "-";
        stateField=state;
        if (player==null || dispatch==null || document==null || song==null)
            throw new IllegalStateException("partial discovery: "+this);
    }
    public String toString(){return player+"#"+dispatch+" song="+song+" lyric="+document+" readers="+title+","+artist+","+duration+" env="+envOwner+"#"+envMethod;}
}
