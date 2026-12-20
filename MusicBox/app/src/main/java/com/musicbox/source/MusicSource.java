package com.musicbox.source;

import com.musicbox.model.Song;

import java.io.IOException;
import java.util.List;

/**
 * 音源基类。直连模式下各源自行请求官方接口，不再依赖外部服务地址。
 */
public abstract class MusicSource {

    public abstract String key();

    public abstract String name();

    public abstract List<Song> search(String keyword, int limit) throws Exception;

    public List<Song> recommend(int limit) throws Exception {
        throw new IOException("该音源暂不支持推荐");
    }

    public abstract String playUrl(Song song) throws Exception;

    public abstract String lyric(Song song) throws Exception;
}
