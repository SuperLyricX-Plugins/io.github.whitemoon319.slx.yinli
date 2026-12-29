package io.github.whitemoon319.slx.yinli;
public class Scan {
 public static void main(String[] args)throws Exception {
  if(args.length<2)throw new IllegalArgumentException("two QQ base APKs required");
  for(String path:args){ Discovery d=Discovery.scan(path); if(d.envOwner.equals("-"))throw new AssertionError(); System.out.println("PASS "+path+" "+d); }
  try{Discovery.scan(args);throw new AssertionError();}catch(IllegalStateException ok){if(!ok.getMessage().startsWith("ambiguous"))throw ok;}
  try{Discovery.scan();throw new AssertionError();}catch(IllegalStateException expected){}
  System.out.println("PASS conflicts and missing APK");
 }
}
