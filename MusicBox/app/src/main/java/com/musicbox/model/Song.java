package com.musicbox.model;

/**
 * 统一的歌曲模型：各在线音源共用。
 */
public class Song {

    public String source;      // netease / kugou / qq / kuwo / migu
    public String sourceName;  // 展示名
    public String id;          // 各源主键：songId / FileHash / track_id / songmid
    public String id2;         // 酷狗 album_id；咪咕 copyrightId
    public String id3;         // 酷狗 album_audio_id；咪咕 contentId
    public String title;
    public String artist;
    public String album;
    public long durationMs;
    public String lyricUrl;    // 咪咕普通 LRC 地址
    public String mrcUrl;      // 咪咕逐字歌词地址
    public String trcUrl;      // 咪咕翻译歌词地址

    public String uniqueKey() {
        return source + ":" + id;
    }

    public String subtitle() {
        String a = artist == null ? "" : artist;
        String b = album == null ? "" : album;
        if (a.length() > 0 && b.length() > 0) return a + " · " + b;
        return a + b;
    }
}
