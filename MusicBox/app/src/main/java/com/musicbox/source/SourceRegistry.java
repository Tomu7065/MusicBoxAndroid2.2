package com.musicbox.source;

import android.content.Context;

public final class SourceRegistry {

    private SourceRegistry() {
    }

    public static MusicSource create(Context context, String key) {
        if ("netease".equals(key)) return new NeteaseSource(context);
        if ("kugou".equals(key)) return new KugouSource(context);
        if ("qq".equals(key)) return new QqSource(context);
        if ("kuwo".equals(key)) return new KuwoSource(context);
        if ("migu".equals(key)) return new MiguSource(context);
        return null;
    }

}
