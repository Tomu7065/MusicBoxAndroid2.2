package com.musicbox;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.musicbox.lyric.LrcParser;
import com.musicbox.model.LyricLine;
import com.musicbox.model.Song;
import com.musicbox.source.MusicSource;
import com.musicbox.source.SourceRegistry;
import com.musicbox.util.Ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Android 2.x 锁屏歌词：显示在系统锁屏之上，不替换系统解锁流程。 */
public class LockScreenActivity extends Activity implements PlaybackService.Listener {

    private static final Map<String, String> LYRIC_CACHE = new HashMap<String, String>();

    private PlaybackService service;
    private Song song;
    private TextView tvTitle;
    private TextView tvArtist;
    private TextView tvPrev;
    private TextView tvCurrent;
    private TextView tvNext;
    private TextView tvTime;
    private ProgressBar progress;
    private Button btnPlay;
    private List<LyricLine> lines = new ArrayList<LyricLine>();
    private int lastLine = -2;

    private final Handler ticker = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        public void run() {
            refresh();
            ticker.postDelayed(this, 500);
        }
    };

    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        setContentView(R.layout.activity_lock_screen);

        tvTitle = (TextView) findViewById(R.id.tvLockTitle);
        tvArtist = (TextView) findViewById(R.id.tvLockArtist);
        tvPrev = (TextView) findViewById(R.id.tvLockPrev);
        tvCurrent = (TextView) findViewById(R.id.tvLockCurrent);
        tvNext = (TextView) findViewById(R.id.tvLockNext);
        tvTime = (TextView) findViewById(R.id.tvLockTime);
        progress = (ProgressBar) findViewById(R.id.lockProgress);
        btnPlay = (Button) findViewById(R.id.btnLockPlay);

        btnPlay.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (service != null) service.toggle();
                refresh();
            }
        });
        findViewById(R.id.btnLockPrev).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (service != null) service.prev();
            }
        });
        findViewById(R.id.btnLockNext).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (service != null) service.next();
            }
        });
        findViewById(R.id.btnLockClose).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
    }

    protected void onResume() {
        super.onResume();
        service = PlaybackService.get();
        if (service == null || service.current() == null) {
            finish();
            return;
        }
        service.setListener(this);
        bindSong(service.current());
        ticker.removeCallbacks(tick);
        ticker.post(tick);
    }

    protected void onPause() {
        super.onPause();
        ticker.removeCallbacks(tick);
        if (service != null) service.setListener(null);
    }

    public void onPlaybackChanged() {
        refresh();
    }

    public void onSongChanged(Song song) {
        bindSong(song);
    }

    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void refresh() {
        if (service == null) service = PlaybackService.get();
        if (service == null || service.current() == null) return;
        if (song == null || !song.uniqueKey().equals(service.current().uniqueKey())) {
            bindSong(service.current());
        }

        long position = service.position();
        long duration = service.duration();
        tvTime.setText(Ui.time(position) + " / " + Ui.time(duration));
        if (duration > 0) {
            progress.setMax((int) duration);
            progress.setProgress((int) position);
        }
        btnPlay.setText(service.isPlaying() ? R.string.pause : R.string.play);

        int active = LrcParser.indexAt(lines, position);
        if (active != lastLine) {
            lastLine = active;
            renderLines(active);
        }
    }

    private void bindSong(Song current) {
        if (current == null) return;
        if (song != null && song.uniqueKey().equals(current.uniqueKey())) return;
        song = current;
        tvTitle.setText(current.title);
        tvArtist.setText(current.subtitle());
        lines = new ArrayList<LyricLine>();
        lastLine = -2;
        tvPrev.setText("");
        tvNext.setText("");
        tvCurrent.setText("正在加载歌词...");

        String cached = LYRIC_CACHE.get(current.uniqueKey());
        if (cached != null) applyLyric(cached);
        else loadLyric(current);
    }

    private void loadLyric(final Song target) {
        new Thread(new Runnable() {
            public void run() {
                String text = null;
                try {
                    MusicSource source = SourceRegistry.create(LockScreenActivity.this, target.source);
                    if (source != null) text = source.lyric(target);
                } catch (Exception ignored) {
                }
                final String lyric = text;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (song == null || !song.uniqueKey().equals(target.uniqueKey())) return;
                        if (lyric == null) {
                            tvCurrent.setText("暂无歌词");
                            return;
                        }
                        LYRIC_CACHE.put(target.uniqueKey(), lyric);
                        applyLyric(lyric);
                    }
                });
            }
        }).start();
    }

    private void applyLyric(String text) {
        lines = LrcParser.parse(text);
        lastLine = -2;
        if (lines.isEmpty()) tvCurrent.setText("暂无歌词");
        else renderLines(LrcParser.indexAt(lines, service == null ? 0 : service.position()));
    }

    private void renderLines(int active) {
        if (lines.isEmpty()) {
            tvPrev.setText("");
            tvCurrent.setText("暂无歌词");
            tvNext.setText("");
            return;
        }
        tvPrev.setText(active > 0 ? lines.get(active - 1).text : "");
        tvCurrent.setText(active >= 0 ? lines.get(active).text : "歌词尚未开始");
        int next = active + 1;
        tvNext.setText(next >= 0 && next < lines.size() ? lines.get(next).text : "");
    }
}
