// SPDX-License-Identifier: GPL-3.0-only
import com.hchen.superlyricx.plugin.api.*;
import com.tencent.qqmusicplayerprocess.songinfo.SongInfo;
import io.github.libxposed.api.XposedInterface;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

class Playback extends Device {
    static abstract class Loader {
        SongInfo model;
        Doc doc=new Doc();
        int phase=70;
        abstract void publish(int state);
    }
    static class Player extends Loader {
        Player(String name){model=new SongInfo(name);doc.lines.add(new Line("测试",1000));}
        void publish(int state){}
    }
    static class Owner {
        static final Owner self=new Owner();
        volatile Player current;
    }
    static void event(XposedInterface.Hooker listener,Player instance)throws Throwable {
        AtomicInteger proceeded=new AtomicInteger();
        Object result=listener.intercept(mock(XposedInterface.Chain.class,(p,m,a)->{
            switch(m.getName()){
                case "proceed":proceeded.incrementAndGet();return null;
                case "getThisObject":return instance;
                case "getArg":return instance.phase;
                case "getArgs":return java.util.Collections.singletonList(instance.phase);
                case "getExecutable":return Player.class.getDeclaredMethod("publish",int.class);
                default:throw new AssertionError(m);
            }
        }));
        if (result!=null || proceeded.get()!=1) throw new AssertionError("original dispatch altered");
    }
    static void verify(String archive,boolean fallback)throws Throwable {
        var received=new LinkedBlockingQueue<PluginLyricDoc>();
        var source=new AtomicReference<TrackSnapshot>();
        var listener=new AtomicReference<XposedInterface.Hooker>();
        var registered=new CountDownLatch(1);
        String cache=String.join("|",Loader.class.getName(),Player.class.getName(),Owner.class.getName(),"current","model","doc","publish","label","band","length",Doc.class.getName(),"phase","uid","-","-","-");
        var store=mock(PluginDexCache.class,(p,m,a)->cache);
        var provider=mock(PluginDexKitProvider.class,(p,m,a)->store);
        var logger=mock(PluginLogger.class,(p,m,a)->{System.out.println(a[0]);if (!fallback&&a.length>1 && a[1]!=null)((Throwable)a[1]).printStackTrace();return null;});
        var builder=mock(XposedInterface.HookBuilder.class,(p,m,a)->{
            if(m.getName().equals("intercept")){listener.set((XposedInterface.Hooker)a[0]);registered.countDown();return fakeHandle();}
            return p;
        });
        var xp=mock(XposedInterface.class,(p,m,a)->{
            if(!m.getName().equals("hook")) return null;
            if (fallback)throw new NoSuchMethodError("test missing hook");
            return builder;
        });
        var bridge=mock(AppPluginBridge.class,(p,m,a)->{
            if (m.getName().equals("currentTrack"))return source.get();
            if (m.getName().equals("submitLyric") && QQ.equals(a[0]))return received.offer((PluginLyricDoc)a[1]);
            throw new AssertionError("unexpected bridge action: "+m);
        });
        var info=new android.content.pm.ApplicationInfo();info.sourceDir=archive;
        info.dataDir=new java.io.File(archive).getParent()+"/sample";
        var estimates=new AtomicBoolean(true);
        var opts=mock(PluginConfig.class,(p,m,a)->!"estimate_words".equals(a[0]) || estimates.get());
        var parser=mock(PluginLyricParser.class,(p,m,a)->{
            if (!m.getName().equals("parse") || !"[00:00.00]sample".equals(a[0])) throw new AssertionError(m);
            return new PluginLyricDoc(java.util.Collections.singletonList(new PluginLyricLine(42530,46230,"测试这行的时间分配好")));
        });
        AppHookContext hook=mock(AppHookContext.class,(p,m,a)->{
            switch(m.getName()) {
                case "getPackageName":case "getProcessName":return QQ;
                case "getApplicationInfo":return info;case "getAppClassLoader":return Device.class.getClassLoader();
                case "getLogger":return logger;case "getXposed":throw new NoSuchMethodError("getXposed");case "getDexKit":return provider;
                case "getConfig":return opts;case "getParser":return parser;case "getBridge":return bridge;
                default:throw new AssertionError(m);
            }
        });
        AppHookPlugin app=(AppHookPlugin)type("QqLyrics").getConstructor().newInstance();
        framework(xp);
        if (fallback) {
            Owner.self.current=new Player("test C");
            source.set(new TrackSnapshot(QQ,"c","test C","artist","",66000L));
            app.onHookPackage(hook);
            var doc=received.poll(4,TimeUnit.SECONDS);
            check(doc!=null && doc.getTitle().equals("test C"),"registration failure still delivers local document");
            return;
        }
        app.onHookPackage(hook);
        check(registered.await(4,TimeUnit.SECONDS),"synthetic callback installed");
        var a=new Player("test A");var b=new Player("test B");
        Owner.self.current=a;
        event(listener.get(),a);
        Thread.sleep(160);
        source.set(new TrackSnapshot(QQ,"a","test A","artist","",66000L));
        var accepted=received.poll(3,TimeUnit.SECONDS);
        check(accepted!=null && accepted.getTitle().equals("test A"),"delayed metadata reached mock bridge");
        check(accepted.getLines().get(0).getWords().size()==2,"QQ line-only document gets word timing");
        estimates.set(false);
        event(listener.get(),a);Owner.self.current=b;event(listener.get(),b);
        source.set(new TrackSnapshot(QQ,"b","test B","artist","",66000L));
        accepted=received.poll(3,TimeUnit.SECONDS);
        check(accepted!=null && accepted.getTitle().equals("test B") && received.isEmpty(),"rapid switch publishes only the current track");
        check(accepted.getLines().get(0).getWords().isEmpty(),"estimate switch keeps line-only timing");
        estimates.set(true);
        source.set(new TrackSnapshot(QQ,"b","test B","artist","",66130L));
        accepted=received.poll(3,TimeUnit.SECONDS);
        check(accepted!=null && accepted.getDurationMs()==66130L,"resubmit after metadata duration settles without second lyric event");
        check(received.poll(850,TimeUnit.MILLISECONDS)==null,"unchanged metadata is not repeatedly submitted");
        var d=new Player("test D"); Owner.self.current=d;
        source.set(new TrackSnapshot(QQ,"d","test D","artist","",43000L));
        check(received.poll(650,TimeUnit.MILLISECONDS)==null,"ignore previous duration");
        source.set(new TrackSnapshot(QQ,"d","test D","artist","",66000L));
        accepted=received.poll(4,TimeUnit.SECONDS);
        check(accepted!=null && accepted.getTitle().equals("test D"),"recover missing callback by current-track observation");
        var e=new Player("test E");e.doc=null;Owner.self.current=e;
        String key=(String)method(type("YinliCache"),"key",String.class).invoke(null,"song:777:test E:artist");
        var root=new java.io.File(info.dataDir,"files/yinli/lyrics");root.mkdirs();
        java.nio.file.Files.write(new java.io.File(root,key).toPath(),"{\"lrc\":\"[00:00.00]sample\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        source.set(new TrackSnapshot(QQ,"e","test E","artist","",66000L));
        accepted=received.poll(4,TimeUnit.SECONDS);
        check(accepted!=null && accepted.getTitle().equals("test E") && accepted.getLines().get(0).getText().equals("测试这行的时间分配好"),"exact local cache hit without loader document");
        var row=accepted.getLines().get(0);
        long cursor=42530;
        StringBuilder joined=new StringBuilder();
        for (var word:row.getWords()) {
            if (word.getStartMs()!=cursor || word.getEndMs()<=cursor) throw new AssertionError("word boundary");
            cursor=word.getEndMs(); joined.append(word.getText());
        }
        check(row.getWords().size()==10 && cursor==46230 && row.getText().contentEquals(joined),"cache: ten words fill 42530..46230 ms");
        e.doc=new Doc();
        var real=new Line("甲乙",42530);real.y=3700;
        real.z.add(new Word("甲",42530,1100));real.z.add(new Word("乙",43630,2600));
        e.doc.lines.add(real);event(listener.get(),e);
        accepted=received.poll(3,TimeUnit.SECONDS);
        check(accepted!=null && accepted.getLines().get(0).getWords().get(1).getStartMs()==43630,"late real QQ words replace cache estimates");
        b.doc.lines.clear();Owner.self.current=b;source.set(new TrackSnapshot(QQ,"b","test B","artist","",66000L));event(listener.get(),b);
        check(received.poll(850,TimeUnit.MILLISECONDS)==null,"missing lines submit nothing");
    }
}
