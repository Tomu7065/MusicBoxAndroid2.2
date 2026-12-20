package com.musicbox;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import com.musicbox.model.Song;
import com.musicbox.net.LocalProxy;
import com.musicbox.source.MusicSource;
import com.musicbox.source.SourceRegistry;

import java.lang.reflect.Method;
import java.util.ArrayList;

/**
 * 单例播放服务：负责解析播放地址、MediaPlayer 播放、前台通知。
 */
public class PlaybackService extends Service {

    public interface Listener {
        void onPlaybackChanged();

        void onSongChanged(Song song);
    }

    private static PlaybackService instance;
    private static ArrayList<Song> pendingQueue;
    private static int pendingIndex = -1;

    private MediaPlayer player;
    private final ArrayList<Song> queue = new ArrayList<Song>();
    private int index = -1;
    private boolean preparing;
    private String error;
    private Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        public void onReceive(Context context, Intent intent) {
            if (!Intent.ACTION_SCREEN_ON.equals(intent.getAction())) return;
            if (current() == null || (!isPlaying() && !isPreparing())) return;
            KeyguardManager keyguard = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            if (keyguard != null && keyguard.inKeyguardRestrictedInputMode()) {
                Intent lock = new Intent(PlaybackService.this, LockScreenActivity.class);
                lock.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(lock);
            }
        }
    };

    public static PlaybackService get() {
        return instance;
    }

    public static void playNow(Context context, ArrayList<Song> songs, int startIndex) {
        pendingQueue = new ArrayList<Song>(songs);
        pendingIndex = startIndex;
        context.startService(new Intent(context, PlaybackService.class));
        if (instance != null) instance.consumePending();
    }

    public static void shutdown(Context context) {
        context.stopService(new Intent(context, PlaybackService.class));
    }

    public IBinder onBind(Intent intent) {
        return null;
    }

    public void onCreate() {
        super.onCreate();
        instance = this;
        registerReceiver(screenReceiver, new IntentFilter(Intent.ACTION_SCREEN_ON));
        consumePending();
    }

    public int onStartCommand(Intent intent, int flags, int startId) {
        instance = this;
        return START_STICKY;
    }

    public void onDestroy() {
        instance = null;
        try {
            unregisterReceiver(screenReceiver);
        } catch (Exception ignored) {
        }
        releasePlayer();
        try {
            stopForeground(true);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    private synchronized void consumePending() {
        if (pendingQueue == null) return;
        queue.clear();
        queue.addAll(pendingQueue);
        index = pendingIndex;
        pendingQueue = null;
        pendingIndex = -1;
        openCurrent();
    }

    private void openCurrent() {
        if (index < 0 || index >= queue.size()) return;

        final Song song = queue.get(index);
        error = null;
        preparing = true;
        releasePlayer();
        notifySong(song);
        notifyChanged();

        final MusicSource source = SourceRegistry.create(this, song.source);
        if (source == null) {
            preparing = false;
            error = "未知音源";
            notifyChanged();
            return;
        }

        new Thread(new Runnable() {
            public void run() {
                try {
                    final String url = source.playUrl(song);
                    main.post(new Runnable() {
                        public void run() {
                            startPlayer(url);
                        }
                    });
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        public void run() {
                            preparing = false;
                            error = "获取播放地址失败：" + message(e);
                            notifyChanged();
                        }
                    });
                }
            }
        }).start();
    }

    private void startPlayer(String url) {
        releasePlayer();
        // Android 2.x 的 MediaPlayer 不支持 https，交给本机回环代理转发
        String playUrl = url;
        if (url != null && url.startsWith("https://")) {
            try {
                playUrl = LocalProxy.get().register(url);
            } catch (Throwable ignored) {
                playUrl = url;
            }
        }
        try {
            player = new MediaPlayer();
            player.setAudioStreamType(AudioManager.STREAM_MUSIC);
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                public void onPrepared(MediaPlayer mp) {
                    preparing = false;
                    error = null;
                    try {
                        mp.start();
                    } catch (Exception ignored) {
                    }
                    updateNotification();
                    notifyChanged();
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer mp) {
                    next();
                }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    preparing = false;
                    error = "播放失败（" + what + "/" + extra + "）";
                    notifyChanged();
                    return true;
                }
            });
            player.setDataSource(playUrl);
            player.prepareAsync();
            notifyChanged();
        } catch (Exception e) {
            preparing = false;
            error = "播放失败：" + message(e);
            notifyChanged();
        }
    }

    private void releasePlayer() {
        if (player == null) return;
        try {
            player.reset();
        } catch (Exception ignored) {
        }
        try {
            player.release();
        } catch (Exception ignored) {
        }
        player = null;
    }

    public void toggle() {
        if (preparing) return;
        if (player != null) {
            try {
                if (player.isPlaying()) player.pause();
                else player.start();
            } catch (Exception e) {
                error = "播放控制失败";
            }
            notifyChanged();
            return;
        }
        if (error != null) openCurrent();
    }

    public void next() {
        if (queue.isEmpty()) return;
        index = (index + 1) % queue.size();
        openCurrent();
    }

    public void prev() {
        if (queue.isEmpty()) return;
        index = (index - 1 + queue.size()) % queue.size();
        openCurrent();
    }

    public void seekTo(int ms) {
        try {
            if (player != null) player.seekTo(ms);
        } catch (Exception ignored) {
        }
    }

    public Song current() {
        if (index >= 0 && index < queue.size()) return queue.get(index);
        return null;
    }

    public boolean isPlaying() {
        try {
            return player != null && player.isPlaying();
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isPreparing() {
        return preparing;
    }

    public long position() {
        try {
            return player == null ? 0 : player.getCurrentPosition();
        } catch (Exception e) {
            return 0;
        }
    }

    public long duration() {
        try {
            return player == null ? 0 : player.getDuration();
        } catch (Exception e) {
            return 0;
        }
    }

    public String error() {
        return error;
    }

    private void notifyChanged() {
        if (listener != null) listener.onPlaybackChanged();
    }

    private void notifySong(Song song) {
        if (listener != null) listener.onSongChanged(song);
        updateNotification();
    }

    private void updateNotification() {
        Notification notification = buildNotification();
        if (notification == null) return;
        try {
            startForeground(1001, notification);
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    private Notification buildNotification() {
        Song song = current();
        String title = song == null ? "音乐盒子" : song.title;
        String text = song == null ? "" : (song.artist == null ? "" : song.artist);

        PendingIntent intent = PendingIntent.getActivity(this, 0,
                new Intent(this, PlayerActivity.class), PendingIntent.FLAG_UPDATE_CURRENT);

        // API 11+ 用 Notification.Builder，全部走反射以便在 2.x 上也能编译/运行
        try {
            Class<?> builderClass = Class.forName("android.app.Notification$Builder");
            Object builder = builderClass.getConstructor(Context.class).newInstance(this);
            builderClass.getMethod("setSmallIcon", int.class)
                    .invoke(builder, Integer.valueOf(R.drawable.ic_launcher));
            builderClass.getMethod("setContentTitle", CharSequence.class)
                    .invoke(builder, title);
            builderClass.getMethod("setContentText", CharSequence.class)
                    .invoke(builder, text);
            builderClass.getMethod("setContentIntent", PendingIntent.class)
                    .invoke(builder, intent);
            builderClass.getMethod("setOngoing", boolean.class)
                    .invoke(builder, Boolean.TRUE);
            return (Notification) builderClass.getMethod("build").invoke(builder);
        } catch (Throwable ignored) {
        }

        // API 1～10 的旧接口
        try {
            Notification notification = new Notification(R.drawable.ic_launcher, title,
                    System.currentTimeMillis());
            Method method = Notification.class.getMethod("setLatestEventInfo",
                    Context.class, CharSequence.class, CharSequence.class, PendingIntent.class);
            method.invoke(notification, this, title, text, intent);
            return notification;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private String message(Exception e) {
        String message = e.getMessage();
        return message == null || message.length() == 0 ? e.getClass().getSimpleName() : message;
    }
}
