// SPDX-License-Identifier: GPL-3.0-only
import com.hchen.superlyricx.plugin.api.*;
import com.hchen.superlyricx.plugin.format.SlxpArchiveValidator;
import com.hchen.superlyricx.plugin.loader.SlxpClassLoaderFactory;
import dalvik.system.PathClassLoader;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import io.github.libxposed.api.XposedInterface;

/** Isolated Android shell tests. No connection to a live session, no Xposed hook installed. */
public class Device {
 static final String QQ="com.tencent.qqmusic", PKG="io.github.whitemoon319.slx.yinli.";
 static ClassLoader plugin;
 static Class<?> type(String name)throws Exception{return plugin.loadClass(PKG+name);}
 static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);System.out.println("PASS "+msg);}
 static Object make(Class<?> cls,Class<?>[] p,Object... args)throws Exception{var c=cls.getDeclaredConstructor(p);c.setAccessible(true);return c.newInstance(args);}
 static Method method(Class<?> cls,String name,Class<?>... p)throws Exception{var m=cls.getDeclaredMethod(name,p);m.setAccessible(true);return m;}
 static <T>T mock(Class<T> t,InvocationHandler h){return t.cast(Proxy.newProxyInstance(Device.class.getClassLoader(),new Class[]{t},h));}
 static class Word{long a,b;String c; Word(String v,long start,long len){c=v;a=start;b=len;}}
 static class Line{String t;long x,y;List<Word> z=new ArrayList<>();Line(String s,long ms){t=s;x=ms;}}
 static class Doc{List<Line> lines=new ArrayList<>();}
 public static void main(String[] args){try{run(args);System.exit(0);}catch(Throwable ex){ex.printStackTrace();System.exit(1);}}
 static void framework(XposedInterface xp)throws Exception {
  // Only in app_process with the mock backend. No LSPosed process or real hook.
  var wrapper=new io.github.libxposed.api.XposedInterfaceWrapper();
  wrapper.attachFramework(xp,()->{});
  method(Class.forName("com.hchen.hooktool.entry.ModuleData"),"setWrapper",io.github.libxposed.api.XposedInterfaceWrapper.class).invoke(null,wrapper);
 }
 static Object fakeHandle(){return mock(XposedInterface.HookHandle.class,(p,m,a)->m.getName().equals("hashCode")?System.identityHashCode(p):null);}
 static void run(String[] args)throws Throwable{
  if(android.os.Process.myUid()!=2000)throw new AssertionError("shell only");
  File archive=new File(args[0]);
  var result=SlxpArchiveValidator.INSTANCE.validateFile(archive,100,null);
  if(!(result instanceof SlxpArchiveValidator.ValidationResult.Valid))throw new AssertionError(result.toString());
  byte[] icon=((SlxpArchiveValidator.ValidationResult.Valid)result).getArchive().getIconBytes();
  check(icon!=null && icon.length>1000 && icon.length<=256*1024 && (icon[0]&255)==137 && icon[1]==80 && icon[2]==78 && icon[3]==71 && ((icon[16]&255)<<24 | (icon[17]&255)<<16 | (icon[18]&255)<<8 | (icon[19]&255))==512 && ((icon[20]&255)<<24 | (icon[21]&255)<<16 | (icon[22]&255)<<8 | (icon[23]&255))==512,"official archive validation + 512px icon.png captured");
  plugin=SlxpClassLoaderFactory.INSTANCE.loadFromFile(archive,Device.class.getClassLoader()).getClassLoader();
  LyricResolverPlugin resolver=(LyricResolverPlugin)type("LocalFirst").getConstructor().newInstance();
  AppHookPlugin app=(AppHookPlugin)type("QqLyrics").getConstructor().newInstance();
  check(app.getClass().getClassLoader()==plugin,"both entries through official filtered loader");
  var snap=new TrackSnapshot(QQ,"abc","test A","artist","",66000L);
  var track=new AtomicReference<>(snap);
  var fallback=new AtomicBoolean(false);
  PluginConfig config=mock(PluginConfig.class,(p,m,a)->m.getName().equals("getInt")?(Object)3500:fallback.get());
  TrackResolveContext ctx=mock(TrackResolveContext.class,(p,m,a)->{
   switch(m.getName()){case "getTrack":return track.get();case "isCancelled":return false;case "getConfig":return config;default:throw new AssertionError(m);}
  });
  var hold=(ResolveResult.Hold)resolver.resolve(ctx);
  check(hold.getTimeoutPolicy()==TimeoutPolicy.STAY_SILENT && hold.getTimeoutMs()==3500,"default silent timeout, no HTTP or core fetch");
  fallback.set(true);check(((ResolveResult.Hold)resolver.resolve(ctx)).getTimeoutPolicy()==TimeoutPolicy.FALLBACK_TO_CORE,"optional core fallback");
  track.set(new TrackSnapshot("other"));check(resolver.resolve(ctx) instanceof ResolveResult.Proceed,"other packages untouched");
  var gate=method(type("QqLyrics"),"matches",TrackSnapshot.class,String.class,String.class,long.class);
  check((Boolean)gate.invoke(null,snap,"test A","artist",66500L),"active track accepted");
  check(!(Boolean)gate.invoke(null,snap,"test B","artist",66000L) && !(Boolean)gate.invoke(null,snap,"test A","other",66000L) && !(Boolean)gate.invoke(null,snap,"test A","artist",78000L),"reject stale song / artist / duration");
  var estimate=method(type("WordTiming"),"estimate",List.class,long.class);
  var phrase=new PluginLyricLine(10000,15000,"风吹过的山谷","translation","phonetic",Collections.emptyList());
  var timed=(PluginLyricLine)((List<?>)estimate.invoke(null,Collections.singletonList(phrase),66000L)).get(0);
  var tokens=timed.getWords();
  check(tokens.size()==6 && tokens.get(3).getEndMs()-tokens.get(3).getStartMs()==603 && tokens.get(5).getEndMs()==15000 && "translation".equals(timed.getTranslation()) && "phonetic".equals(timed.getPhonetic()),"5 s / 6 tokens, particle, translation and phonetic preserved");
  var mixed=Arrays.asList(timed,phrase);
  check(estimate.invoke(null,mixed,66000L)==mixed,"mixed true word and line document left intact");
  var last=Collections.singletonList(new PluginLyricLine(145450,Integer.MAX_VALUE,"风吹过的山谷"));
  var bounded=(PluginLyricLine)((List<?>)estimate.invoke(null,last,173609L)).get(0);
  check(bounded.getEndMs()==147420 && bounded.getWords().get(5).getEndMs()==147420,"open LRC tail does not stretch through outro");
  bounded=(PluginLyricLine)((List<?>)estimate.invoke(null,last,150450L)).get(0);
  check(bounded.getEndMs()==150450 && bounded.getWords().get(5).getEndMs()==150450,"nearby track end closes last row");
  Class<?> dc=type("Documents"); Object documents=make(dc,new Class[]{});
  var lines=method(dc,"lines",Object.class,long.class);var fit=method(dc,"fit",List.class,TrackSnapshot.class);
  Doc d=new Doc();Line one=new Line("甲乙",1000);one.z.add(new Word("甲",1000,330));one.z.add(new Word("乙",1330,440));d.lines.add(one);d.lines.add(new Line("丙",2100));
  PluginLyricDoc out=(PluginLyricDoc)fit.invoke(null,lines.invoke(documents,d,66000L),snap);
  check(out.getLines().size()==2 && out.getLines().get(0).getWords().get(1).getEndMs()==1770 && out.getLines().get(0).getEndMs()==2100,"word and line timing, JSON serialization");
  one.z.get(1).c="x";out=(PluginLyricDoc)fit.invoke(null,lines.invoke(documents,d,66000L),snap);
  check(out.getLines().get(0).getWords().isEmpty(),"malformed words degrade to timed line");
  d.lines.clear();d.lines.add(new Line("暂无歌词",0));check(((List<?>)lines.invoke(documents,d,66000L)).isEmpty(),"no placeholder submission");
  for (int i=1;i<args.length;i++){
   var cl=new PathClassLoader(args[i],ClassLoader.getSystemClassLoader().getParent());
   Class<?> discovery=type("Discovery"),binding=type("Binding");
   Object discovered=method(discovery,"scan",String[].class).invoke(null,(Object)new String[]{args[i]});
   String cache=(String)method(binding,"pack",discovery).invoke(null,discovered);
   Object restored=method(binding,"unpack",String.class).invoke(null,cache);
   var bound=make(binding,new Class[]{ClassLoader.class,discovery},cl,restored);
   check(bound!=null,"actual APK binding + cache roundtrip "+discovered);
   check((Boolean)method(binding,"canReadPlaying").invoke(bound),"playback song reader");
   if(i==1){
    android.content.pm.ApplicationInfo info=new android.content.pm.ApplicationInfo();info.sourceDir=args[i];
    var ready=new CountDownLatch(1);var intercepted=new AtomicBoolean();
    var logger=mock(PluginLogger.class,(p,m,a)->{System.out.println(a[0]);if(a.length>1&&a[1]!=null)((Throwable)a[1]).printStackTrace();ready.countDown();return null;});
    var store=mock(PluginDexCache.class,(p,m,a)->m.getName().equals("getString")?cache:null);
    var provider=mock(PluginDexKitProvider.class,(p,m,a)->store);
    var builder=mock(XposedInterface.HookBuilder.class,(p,m,a)->{if(m.getName().equals("intercept")){intercepted.set(true);return fakeHandle();}return p;});
    var xp=mock(XposedInterface.class,(p,m,a)->{if(m.getName().equals("hook"))return builder;return null;});
    AppHookContext hook=mock(AppHookContext.class,(p,m,a)->{
      switch(m.getName()){
       case "getPackageName":case "getProcessName":return QQ;
       case "getApplicationInfo":return info;case "getAppClassLoader":return cl;
       case "getBridge":return mock(AppPluginBridge.class,(o,call,params)->null);case "getLogger":return logger;case "getXposed":throw new NoSuchMethodError("getXposed");case "getDexKit":return provider;
       default:throw new AssertionError(m);
      }
    });
    framework(xp);app.onHookPackage(hook);check(ready.await(5,TimeUnit.SECONDS)&&intercepted.get(),"mock registration against QQ method");
   }
  }
  plugin=SlxpClassLoaderFactory.INSTANCE.loadFromFile(archive,Device.class.getClassLoader()).getClassLoader();
  Playback.verify(args[0],false);
  plugin=SlxpClassLoaderFactory.INSTANCE.loadFromFile(archive,Device.class.getClassLoader()).getClassLoader();
  Playback.verify(args[0],true);
 }
}
