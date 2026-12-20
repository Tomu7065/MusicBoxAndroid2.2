package com.musicbox;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.musicbox.model.Song;
import com.musicbox.source.MusicSource;
import com.musicbox.source.SourceRegistry;
import com.musicbox.ui.SongAdapter;
import com.musicbox.util.Ui;

import java.util.ArrayList;
import java.util.List;

/** 匿名热歌推荐，使用网易云公共榜单。 */
public class RecommendActivity extends Activity {

    private final List<Song> songs = new ArrayList<Song>();
    private SongAdapter adapter;
    private TextView tvStatus;
    private ProgressBar progress;
    private boolean loading;

    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_recommend);

        tvStatus = (TextView) findViewById(R.id.tvRecommendStatus);
        progress = (ProgressBar) findViewById(R.id.recommendProgress);
        ListView list = (ListView) findViewById(R.id.lvRecommend);
        adapter = new SongAdapter(this, songs);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (position < 0 || position >= songs.size()) return;
                PlaybackService.playNow(RecommendActivity.this, new ArrayList<Song>(songs), position);
                startActivity(new Intent(RecommendActivity.this, PlayerActivity.class));
            }
        });

        findViewById(R.id.btnRecommendBack).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        findViewById(R.id.btnRecommendRefresh).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                loadRecommendations();
            }
        });
        loadRecommendations();
    }

    private void loadRecommendations() {
        if (loading) return;
        loading = true;
        progress.setVisibility(View.VISIBLE);
        tvStatus.setText("正在读取热门推荐...");

        new Thread(new Runnable() {
            public void run() {
                List<Song> result = null;
                String failure = null;
                try {
                    MusicSource source = SourceRegistry.create(RecommendActivity.this, "netease");
                    result = source.recommend(30);
                } catch (Exception e) {
                    failure = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                }
                final List<Song> loaded = result;
                final String error = failure;
                runOnUiThread(new Runnable() {
                    public void run() {
                        loading = false;
                        progress.setVisibility(View.GONE);
                        if (loaded == null) {
                            tvStatus.setText("推荐加载失败：" + error);
                            Ui.toast(RecommendActivity.this, "推荐加载失败，请稍后重试");
                            return;
                        }
                        songs.clear();
                        songs.addAll(loaded);
                        adapter.notifyDataSetChanged();
                        tvStatus.setText("为你推荐 " + songs.size() + " 首热门歌曲");
                    }
                });
            }
        }).start();
    }
}
