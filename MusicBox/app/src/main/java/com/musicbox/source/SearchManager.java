package com.musicbox.source;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.musicbox.model.Song;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 四个音源并行搜索，谁先返回就先展示谁的结果。
 */
public final class SearchManager {

    public interface Listener {
        void onResult(MusicSource source, List<Song> songs, Exception error);

        void onFinished();
    }

    private SearchManager() {
    }

    public static void search(Context context, final String keyword,
                              List<MusicSource> sources, final Listener listener) {
        if (sources == null || sources.isEmpty()) {
            listener.onFinished();
            return;
        }

        final Handler main = new Handler(Looper.getMainLooper());
        final AtomicInteger remaining = new AtomicInteger(sources.size());

        for (int i = 0; i < sources.size(); i++) {
            final MusicSource source = sources.get(i);
            Thread thread = new Thread(new Runnable() {
                public void run() {
                    List<Song> songs = null;
                    Exception error = null;
                    try {
                        songs = source.search(keyword, 30);
                    } catch (Exception e) {
                        error = e;
                    }
                    final List<Song> result = songs;
                    final Exception failure = error;
                    main.post(new Runnable() {
                        public void run() {
                            listener.onResult(source, result, failure);
                            if (remaining.decrementAndGet() == 0) {
                                listener.onFinished();
                            }
                        }
                    });
                }
            });
            thread.start();
        }
    }
}
