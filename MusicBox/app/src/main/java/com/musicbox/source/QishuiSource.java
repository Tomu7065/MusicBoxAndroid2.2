package com.musicbox.source;

import android.content.Context;

import com.musicbox.model.Song;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 汽水音乐：暂未接入。
 * 其接口依赖 X-Bogus / X-Gorgon 一类动态反爬签名，移植难以稳定，先保留占位。
 */
public class QishuiSource extends MusicSource {

    private static final String MESSAGE = "汽水音乐暂未接入（反爬签名待实现）";

    public QishuiSource(Context context) {
    }

    public String key() {
        return "qishui";
    }

    public String name() {
        return "汽水";
    }

    public List<Song> search(String keyword, int limit) throws Exception {
        throw new IOException(MESSAGE);
    }

    public String playUrl(Song song) throws Exception {
        throw new IOException(MESSAGE);
    }

    public String lyric(Song song) throws Exception {
        throw new IOException(MESSAGE);
    }
}
