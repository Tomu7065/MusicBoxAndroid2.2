package com.musicbox;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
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
import com.musicbox.util.Prefs;
import com.musicbox.util.Ui;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity implements PlaybackService.Listener {

    private static final int MENU_PLAYER = 1;
    private static final int MENU_SETTINGS = 2;
    private static final int MENU_RECOMMEND = 3;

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
    private boolean nowBarVisible = true;
    private String appliedDefault;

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
        tvNowTitle.setOnClickListener(openPlayer);
        tvNowSub.setOnClickListener(openPlayer);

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

        // 切换音源时用当前关键词重新搜索，避免列表还停留在旧音源
        rgSources.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                if (etKeyword.getText().toString().trim().length() > 0) doSearch();
            }
        });

        // 启动时自动选中默认音源
        appliedDefault = Prefs.defaultSource(this);
        selectSource(appliedDefault);

        // 下边栏的隐藏按钮（显示入口在菜单键里）
        findViewById(R.id.btnHideNow).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                nowBarVisible = false;
                updateNowBar();
            }
        });

        handleIntent(getIntent());
    }

    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    /** 支持 musicbox://关键词 直接搜索。 */
    private void handleIntent(Intent intent) {
        if (intent == null || intent.getData() == null) return;
        Uri data = intent.getData();
        if (!"musicbox".equals(data.getScheme())) return;

        String keyword = data.getHost();
        if (keyword == null || keyword.length() == 0) {
            String path = data.getPath();
            if (path != null && path.startsWith("/")) path = path.substring(1);
            keyword = path;
        }
        if (keyword == null) return;
        try {
            keyword = URLDecoder.decode(keyword, "UTF-8");
        } catch (Exception ignored) {
        }
        keyword = keyword.replace("/", " ").trim();
        if (keyword.length() == 0) return;

        selectSource(Prefs.defaultSource(this));
        etKeyword.setText(keyword);
        doSearch();
    }

    /** 按音源 key 选中对应单选按钮。 */
    private void selectSource(String key) {
        int id;
        if ("kugou".equals(key)) id = R.id.rbKugou;
        else if ("qq".equals(key)) id = R.id.rbQq;
        else if ("kuwo".equals(key)) id = R.id.rbKuwo;
        else if ("migu".equals(key)) id = R.id.rbMigu;
        else id = R.id.rbNetease;
        rgSources.check(id);
    }

    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(Menu.NONE, MENU_PLAYER, 1, R.string.player_title);
        menu.add(Menu.NONE, MENU_RECOMMEND, 2, R.string.recommend_title);
        menu.add(Menu.NONE, MENU_SETTINGS, 3, R.string.settings);
        return true;
    }

    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case MENU_PLAYER:
                // 菜单里的「正在播放」直接打开全页播放器
                startActivity(new Intent(this, PlayerActivity.class));
                return true;
            case MENU_RECOMMEND:
                startActivity(new Intent(this, RecommendActivity.class));
                return true;
            case MENU_SETTINGS:
                startActivity(new Intent(this, SettingsActivity.class));
                return true;
            default:
                return super.onOptionsItemSelected(item);
        }
    }

    protected void onResume() {
        super.onResume();
        PlaybackService service = PlaybackService.get();
        if (service != null) service.setListener(this);
        // 从全页播放器返回搜索页时，重新显示下边栏
        nowBarVisible = true;
        // 在设置里改了默认源后返回本页时同步选中
        String def = Prefs.defaultSource(this);
        if (!def.equals(appliedDefault)) {
            appliedDefault = def;
            selectSource(def);
        }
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
        nowBar.setVisibility(nowBarVisible ? View.VISIBLE : View.GONE);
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
        else if (checkedId == R.id.rbQq) sourceKey = "qq";
        else if (checkedId == R.id.rbKuwo) sourceKey = "kuwo";
        else if (checkedId == R.id.rbMigu) sourceKey = "migu";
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
