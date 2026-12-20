package com.musicbox.source;

import android.content.Context;

import com.musicbox.api.KugouApi;
import com.musicbox.model.Song;

import java.util.List;

/** 酷狗：直连 gateway。 */
public class KugouSource extends MusicSource {

    private final KugouApi api;

    public KugouSource(Context context) {
        this.api = new KugouApi(context);
    }

    public String key() {
        return "kugou";
    }

    public String name() {
        return "酷狗";
    }

    public List<Song> search(String keyword, int limit) throws Exception {
        return api.search(keyword, limit);
    }

    public String playUrl(Song song) throws Exception {
        return api.playUrl(song);
    }

    public String lyric(Song song) throws Exception {
        return api.lyric(song);
    }
}
