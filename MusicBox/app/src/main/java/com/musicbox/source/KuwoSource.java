package com.musicbox.source;

import android.content.Context;

import com.musicbox.api.KuwoApi;
import com.musicbox.model.Song;

import java.util.List;

/** 酷我：移植 lx-music-mobile 的搜索、播放和歌词接口。 */
public class KuwoSource extends MusicSource {

    private final KuwoApi api = new KuwoApi();

    public KuwoSource(Context context) {
    }

    public String key() {
        return "kuwo";
    }

    public String name() {
        return "酷我";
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
