// Fixture in the isolated tests only. No QQ code or music data.
package com.tencent.qqmusicplayerprocess.songinfo;
public class SongInfo {
    public final String name;
    public SongInfo(String name){this.name=name;}
    public String label(){return name;}
    public String band(){return "artist";}
    public long uid(){return 777L;}
    public long length(){return 66000L;}
}
