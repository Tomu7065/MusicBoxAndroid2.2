package com.musicbox.source;

import android.content.Context;

import com.musicbox.api.NeteaseApi;
import com.musicbox.model.Song;

import java.util.List;

/** 网易云：直连 weapi。 */
public class NeteaseSource extends MusicSource {

    private final NeteaseApi api;

    public NeteaseSource(Context context) {
        this.api = new NeteaseApi(context);
    }

    public String key() {
        return "netease";
    }

    public String name() {
        return "网易云";
    }

    public List<Song> search(String keyword, int limit) throws Exception {
        return api.search(keyword, limit);
    }

    public List<Song> recommend(int limit) throws Exception {
        return api.recommend(limit);
    }

    public String playUrl(Song song) throws Exception {
        return api.playUrl(song.id);
    }

    public String lyric(Song song) throws Exception {
        return api.lyric(song.id);
    }
}
