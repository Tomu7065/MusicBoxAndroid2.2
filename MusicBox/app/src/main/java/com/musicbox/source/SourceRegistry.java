package com.musicbox.source;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

public final class SourceRegistry {

    private SourceRegistry() {
    }

    public static MusicSource create(Context context, String key) {
        if ("netease".equals(key)) return new NeteaseSource(context);
        if ("kugou".equals(key)) return new KugouSource(context);
        if ("qishui".equals(key)) return new QishuiSource(context);
        if ("qq".equals(key)) return new QqSource(context);
        return null;
    }

    public static List<MusicSource> build(Context context, boolean netease,
                                          boolean kugou, boolean qishui, boolean qq) {
        List<MusicSource> list = new ArrayList<MusicSource>();
        if (netease) list.add(create(context, "netease"));
        if (kugou) list.add(create(context, "kugou"));
        if (qishui) list.add(create(context, "qishui"));
        if (qq) list.add(create(context, "qq"));
        return list;
    }
}
