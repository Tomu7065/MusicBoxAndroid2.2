package com.musicbox;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.TextView;

import com.musicbox.model.Song;
import com.musicbox.source.MusicSource;
import com.musicbox.source.SearchManager;
import com.musicbox.source.SourceRegistry;
import com.musicbox.ui.SongAdapter;
import com.musicbox.util.Downloader;
import com.musicbox.util.Ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity implements PlaybackService.Listener {

    private EditText etKeyword;
    private ListView lvResults;
    private TextView tvStatus;
    private TextView tvNowTitle;
    private TextView tvNowSub;
    private View statusRow;
    private View nowBar;
    private ProgressBar progressBar;
    private RadioGroup rgSources;
    private Button btnNowPlay;
    private Button btnNowNext;

    private final List<Song> results = new ArrayList<Song>();
    private final Map<String, String> statusMap = new LinkedHashMap<String, String>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private SongAdapter adapter;

    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        etKeyword = (EditText) findViewById(R.id.etKeyword);
        lvResults = (ListView) findViewById(R.id.lvResults);
        tvStatus = (TextView) findViewById(R.id.tvStatus);
        tvNowTitle = (TextView) findViewById(R.id.tvNowTitle);
        tvNowSub = (TextView) findViewById(R.id.tvNowSub);
        statusRow = findViewById(R.id.statusRow);
        nowBar = findViewById(R.id.nowBar);
        progressBar = (ProgressBar) findViewById(R.id.progressBar);
        rgSources = (RadioGroup) findViewById(R.id.rgSources);
        btnNowPlay = (Button) findViewById(R.id.btnNowPlay);
        btnNowNext = (Button) findViewById(R.id.btnNowNext);

        adapter = new SongAdapter(this, results);
        lvResults.setAdapter(adapter);

        findViewById(R.id.btnSearch).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                doSearch();
            }
        });

        findViewById(R.id.btnSettings).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });

        findViewById(R.id.btnRecommend).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, RecommendActivity.class));
            }
        });

        etKeyword.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    doSearch();
                    return true;
                }
                return false;
            }
        });

        lvResults.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                playFrom(position);
            }
        });

        lvResults.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                showItemMenu(position);
                return true;
            }
        });

        View.OnClickListener openPlayer = new View.OnClickListener() {
            public void onClick(View v) {
                if (PlaybackService.get() == null) {
                    Ui.toast(MainActivity.this, "还没有开始播放");
                    return;
                }
                startActivity(new Intent(MainActivity.this, PlayerActivity.class));
            }
        };
        nowBar.setOnClickListener(openPlayer);
        findViewById(R.id.btnOpenPlayer).setOnClickListener(openPlayer);

        btnNowPlay.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                PlaybackService service = PlaybackService.get();
                if (service != null) service.toggle();
                updateNowBar();
            }
        });
        btnNowNext.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                PlaybackService service = PlaybackService.get();
                if (service != null) service.next();
                updateNowBar();
            }
        });
    }

    protected void onResume() {
        super.onResume();
        PlaybackService service = PlaybackService.get();
        if (service != null) service.setListener(this);
        updateNowBar();
    }

    protected void onPause() {
        super.onPause();
        PlaybackService service = PlaybackService.get();
        if (service != null) service.setListener(null);
    }

    public void onPlaybackChanged() {
        updateNowBar();
    }

    public void onSongChanged(Song song) {
        updateNowBar();
    }

    private void updateNowBar() {
        PlaybackService service = PlaybackService.get();
        Song song = service == null ? null : service.current();
        boolean available = song != null;
        btnNowPlay.setEnabled(available);
        btnNowNext.setEnabled(available);
        if (!available) {
            tvNowTitle.setText("未在播放");
            tvNowSub.setText("选择歌曲后开始播放");
            btnNowPlay.setText(R.string.play);
            return;
        }
        tvNowTitle.setText(song.title);
        String state = service.isPlaying() ? "正在播放" : (service.isPreparing() ? "缓冲中" : "已暂停");
        tvNowSub.setText(state + " · " + song.subtitle());
        btnNowPlay.setText(service.isPlaying() ? R.string.pause : R.string.play);
    }

    private void doSearch() {
        final String keyword = etKeyword.getText().toString().trim();
        if (keyword.length() == 0) {
            Ui.toast(this, "请输入搜索关键词");
            return;
        }

        String sourceKey;
        int checkedId = rgSources.getCheckedRadioButtonId();
        if (checkedId == R.id.rbKugou) sourceKey = "kugou";
        else if (checkedId == R.id.rbQishui) sourceKey = "qishui";
        else if (checkedId == R.id.rbQq) sourceKey = "qq";
        else sourceKey = "netease";

        MusicSource selected = SourceRegistry.create(this, sourceKey);
        List<MusicSource> sources = new ArrayList<MusicSource>();
        if (selected != null) sources.add(selected);

        results.clear();
        statusMap.clear();
        adapter.notifyDataSetChanged();
        statusRow.setVisibility(View.VISIBLE);
        progressBar.setVisibility(View.VISIBLE);
        tvStatus.setText("正在搜索「" + keyword + "」...");

        SearchManager.search(this, keyword, sources, new SearchManager.Listener() {
            public void onResult(MusicSource source, List<Song> songs, Exception error) {
                if (error != null) {
                    String msg = error.getMessage();
                    statusMap.put(source.key(),
                            source.name() + " 失败" + (msg == null ? "" : ": " + msg));
                } else {
                    int count = songs == null ? 0 : songs.size();
                    statusMap.put(source.key(), source.name() + " " + count + " 首");
                    if (songs != null) results.addAll(songs);
                }
                adapter.notifyDataSetChanged();
                renderStatus();
            }

            public void onFinished() {
                progressBar.setVisibility(View.GONE);
                renderStatus();
                if (results.isEmpty()) {
                    Ui.toast(MainActivity.this, "没有结果，请检查网络连接");
                }
            }
        });
    }

    private void renderStatus() {
        StringBuilder sb = new StringBuilder();
        for (String value : statusMap.values()) {
            if (sb.length() > 0) sb.append("  ·  ");
            sb.append(value);
        }
        tvStatus.setText(sb.toString());
    }

    private void playFrom(int position) {
        if (position < 0 || position >= results.size()) return;
        PlaybackService.playNow(this, new ArrayList<Song>(results), position);
        startActivity(new Intent(this, PlayerActivity.class));
    }

    private void showItemMenu(final int position) {
        if (position < 0 || position >= results.size()) return;
        final Song song = results.get(position);
        String[] items = new String[]{"立即播放", "下载歌曲", "查看歌词", "下载歌词"};
        new AlertDialog.Builder(this)
                .setTitle(song.title)
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            playFrom(position);
                        } else if (which == 1) {
                            downloadSong(song);
                        } else if (which == 2) {
                            showLyric(song);
                        } else {
                            downloadLyric(song);
                        }
                    }
                })
                .show();
    }

    private void showLyric(final Song song) {
        Ui.toast(this, "正在获取歌词...");
        new Thread(new Runnable() {
            public void run() {
                String text = null;
                String failure = null;
                try {
                    MusicSource source = SourceRegistry.create(MainActivity.this, song.source);
                    if (source == null) throw new IllegalStateException("未知音源");
                    text = source.lyric(song);
                } catch (Exception e) {
                    failure = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                }
                final String lyric = text;
                final String error = failure;
                main.post(new Runnable() {
                    public void run() {
                        if (lyric == null) {
                            Ui.toast(MainActivity.this, "歌词获取失败：" + error);
                            return;
                        }
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(song.title)
                                .setMessage(lyric)
                                .setPositiveButton("关闭", null)
                                .show();
                    }
                });
            }
        }).start();
    }

    private void downloadSong(final Song song) {
        if (!Ui.ensureStorage(this)) return;
        Ui.toast(this, "开始下载：" + song.title);
        Downloader.downloadSong(this, song, new Downloader.Callback() {
            public void onProgress(final int percent) {
                main.post(new Runnable() {
                    public void run() {
                        tvStatus.setText("下载中 " + percent + "%");
                    }
                });
            }

            public void onDone(final String path) {
                main.post(new Runnable() {
                    public void run() {
                        tvStatus.setText("已保存到 " + path);
                        Ui.toastLong(MainActivity.this, "下载完成：" + path);
                    }
                });
            }

            public void onError(final String message) {
                main.post(new Runnable() {
                    public void run() {
                        tvStatus.setText("下载失败");
                        Ui.toast(MainActivity.this, "下载失败：" + message);
                    }
                });
            }
        });
    }

    private void downloadLyric(final Song song) {
        if (!Ui.ensureStorage(this)) return;
        Ui.toast(this, "正在保存歌词...");
        Downloader.downloadLyric(this, song, new Downloader.Callback() {
            public void onProgress(int percent) {
            }

            public void onDone(final String path) {
                main.post(new Runnable() {
                    public void run() {
                        Ui.toastLong(MainActivity.this, "歌词已保存：" + path);
                    }
                });
            }

            public void onError(final String message) {
                main.post(new Runnable() {
                    public void run() {
                        Ui.toast(MainActivity.this, "歌词保存失败：" + message);
                    }
                });
            }
        });
    }
}
