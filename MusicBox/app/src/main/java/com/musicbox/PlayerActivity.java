package com.musicbox;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import com.musicbox.lyric.LrcParser;
import com.musicbox.model.LyricLine;
import com.musicbox.model.Song;
import com.musicbox.source.MusicSource;
import com.musicbox.source.SourceRegistry;
import com.musicbox.util.Downloader;
import com.musicbox.util.Ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PlayerActivity extends Activity implements PlaybackService.Listener {

    private static final Map<String, String> LYRIC_CACHE = new HashMap<String, String>();

    private PlaybackService service;
    private TextView tvTitle;
    private TextView tvArtist;
    private TextView tvState;
    private TextView tvPos;
    private TextView tvDur;
    private TextView tvLyric;
    private ScrollView scrollLyric;
    private SeekBar seek;
    private Button btnPlay;

    private List<LyricLine> lines = new ArrayList<LyricLine>();
    private String lyricText = "";
    private int lastLine = -2;
    private int lastDuration = -1;
    private boolean dragging;
    private Song lastSong;

    private final Handler ticker = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        public void run() {
            refresh();
            ticker.postDelayed(this, 500);
        }
    };

    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);

        tvTitle = (TextView) findViewById(R.id.tvTitle);
        tvArtist = (TextView) findViewById(R.id.tvArtist);
        tvState = (TextView) findViewById(R.id.tvState);
        tvPos = (TextView) findViewById(R.id.tvPos);
        tvDur = (TextView) findViewById(R.id.tvDur);
        tvLyric = (TextView) findViewById(R.id.tvLyric);
        scrollLyric = (ScrollView) findViewById(R.id.scrollLyric);
        seek = (SeekBar) findViewById(R.id.seek);
        btnPlay = (Button) findViewById(R.id.btnPlay);

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });

        findViewById(R.id.btnLockLyric).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (service == null || service.current() == null) {
                    Ui.toast(PlayerActivity.this, "还没有正在播放的歌曲");
                    return;
                }
                startActivity(new android.content.Intent(PlayerActivity.this, LockScreenActivity.class));
            }
        });

        btnPlay.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (service == null) service = PlaybackService.get();
                if (service != null) service.toggle();
                refresh();
            }
        });

        findViewById(R.id.btnPrev).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (service != null) service.prev();
                refresh();
            }
        });

        findViewById(R.id.btnNext).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (service != null) service.next();
                refresh();
            }
        });

        findViewById(R.id.btnDownload).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                downloadCurrentSong();
            }
        });

        findViewById(R.id.btnSaveLyric).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                saveCurrentLyric();
            }
        });

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) tvPos.setText(Ui.time(progress));
            }

            public void onStartTrackingTouch(SeekBar bar) {
                dragging = true;
            }

            public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                if (service != null) service.seekTo(bar.getProgress());
            }
        });
    }

    protected void onResume() {
        super.onResume();
        service = PlaybackService.get();
        if (service != null) {
            service.setListener(this);
            bindSong(service.current());
        }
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

    private void refresh() {
        if (service == null) {
            service = PlaybackService.get();
            if (service != null) {
                service.setListener(this);
                bindSong(service.current());
            }
            return;
        }

        if (lastSong == null && service.current() != null) bindSong(service.current());

        long position = service.position();
        long duration = service.duration();

        if (!dragging) {
            if ((int) duration != lastDuration) {
                lastDuration = (int) duration;
                seek.setMax(duration > 0 ? (int) duration : 1);
            }
            seek.setProgress((int) position);
        }

        tvPos.setText(Ui.time(position));
        tvDur.setText(Ui.time(duration));
        btnPlay.setText(service.isPlaying() ? "暂停" : "播放");

        if (service.error() != null) tvState.setText(service.error());
        else if (service.isPreparing()) tvState.setText("缓冲中...");
        else tvState.setText("");

        if (lines.size() > 0) {
            int index = LrcParser.indexAt(lines, position);
            if (index != lastLine) {
                lastLine = index;
                rebuildLyric(index);
            }
        }
    }

    private void bindSong(Song song) {
        if (song == null) {
            lastSong = null;
            tvTitle.setText("未在播放");
            tvArtist.setText("");
            tvLyric.setText("");
            lines.clear();
            return;
        }
        lastSong = song;
        tvTitle.setText(song.title);
        tvArtist.setText(song.subtitle());
        tvState.setText("");
        lines.clear();
        lyricText = "";
        lastLine = -2;

        String cached = LYRIC_CACHE.get(song.uniqueKey());
        if (cached != null) {
            applyLyric(cached);
        } else {
            tvLyric.setText("正在加载歌词...");
            loadLyric(song);
        }
    }

    private void loadLyric(final Song song) {
        new Thread(new Runnable() {
            public void run() {
                String text = null;
                String failure = null;
                try {
                    MusicSource source = SourceRegistry.create(PlayerActivity.this, song.source);
                    if (source == null) throw new IllegalStateException("未知音源");
                    text = source.lyric(song);
                } catch (Exception e) {
                    failure = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                }
                final String lyric = text;
                final String error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (lastSong == null || !lastSong.uniqueKey().equals(song.uniqueKey())) return;
                        if (lyric == null) {
                            tvLyric.setText("暂无歌词（" + error + "）");
                            return;
                        }
                        LYRIC_CACHE.put(song.uniqueKey(), lyric);
                        applyLyric(lyric);
                    }
                });
            }
        }).start();
    }

    private void applyLyric(String text) {
        lyricText = text;
        lines = LrcParser.parse(text);
        if (lines.isEmpty()) {
            tvLyric.setText("暂无歌词");
            return;
        }
        lastLine = -2;
        rebuildLyric(-1);
    }

    private void rebuildLyric(int active) {
        SpannableStringBuilder builder = new SpannableStringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            int start = builder.length();
            String text = lines.get(i).text;
            builder.append(text).append("\n");
            if (i == active) {
                builder.setSpan(new ForegroundColorSpan(getResources().getColor(R.color.accent)),
                        start, start + text.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                builder.setSpan(new StyleSpan(Typeface.BOLD),
                        start, start + text.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        tvLyric.setText(builder);

        if (active >= 0) {
            int lineHeight = tvLyric.getLineHeight();
            int y = active * lineHeight - scrollLyric.getHeight() / 3;
            scrollLyric.scrollTo(0, Math.max(0, y));
        }
    }

    private void downloadCurrentSong() {
        Song song = service == null ? null : service.current();
        if (song == null) {
            Ui.toast(this, "还没有正在播放的歌曲");
            return;
        }
        if (!Ui.ensureStorage(this)) return;

        Ui.toast(this, "开始下载：" + song.title);
        Downloader.downloadSong(this, song, new Downloader.Callback() {
            public void onProgress(final int percent) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        tvState.setText("下载中 " + percent + "%");
                    }
                });
            }

            public void onDone(final String path) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        tvState.setText("已保存");
                        Ui.toastLong(PlayerActivity.this, "下载完成：" + path);
                    }
                });
            }

            public void onError(final String message) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        tvState.setText("下载失败");
                        Ui.toast(PlayerActivity.this, "下载失败：" + message);
                    }
                });
            }
        });
    }

    private void saveCurrentLyric() {
        Song song = service == null ? null : service.current();
        if (song == null) {
            Ui.toast(this, "还没有正在播放的歌曲");
            return;
        }
        if (lyricText.length() == 0) {
            Ui.toast(this, "歌词还没加载好，请稍后再试");
            return;
        }
        if (!Ui.ensureStorage(this)) return;

        Downloader.downloadLyric(this, song, new Downloader.Callback() {
            public void onProgress(int percent) {
            }

            public void onDone(final String path) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        Ui.toastLong(PlayerActivity.this, "歌词已保存：" + path);
                    }
                });
            }

            public void onError(final String message) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        Ui.toast(PlayerActivity.this, "歌词保存失败：" + message);
                    }
                });
            }
        });
    }
}
