package com.musicbox.source;

import android.content.Context;

import com.musicbox.api.MiguApi;
import com.musicbox.model.Song;

import java.util.List;

/** 咪咕：移植签名搜索、资源信息、播放和歌词接口。 */
public class MiguSource extends MusicSource {

    private final MiguApi api = new MiguApi();

    public MiguSource(Context context) {
    }

    public String key() {
        return "migu";
    }

    public String name() {
        return "咪咕";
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
