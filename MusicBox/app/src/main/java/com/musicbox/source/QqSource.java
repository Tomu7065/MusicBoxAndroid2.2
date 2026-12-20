package com.musicbox.source;

import android.content.Context;

import com.musicbox.api.QqApi;
import com.musicbox.model.Song;

import java.util.List;

/** QQ音乐：直连 musicu.fcg。 */
public class QqSource extends MusicSource {

    private final QqApi api = new QqApi();

    public QqSource(Context context) {
    }

    public String key() {
        return "qq";
    }

    public String name() {
        return "QQ音乐";
    }

    public List<Song> search(String keyword, int limit) throws Exception {
        return api.search(keyword, limit);
    }

    public String playUrl(Song song) throws Exception {
        return api.playUrl(song.id);
    }

    public String lyric(Song song) throws Exception {
        return api.lyric(song.id);
    }
}
