package com.musicbox.util;

import android.content.Context;
import android.os.Environment;

import com.musicbox.model.Song;
import com.musicbox.net.RawHttp;
import com.musicbox.source.MusicSource;
import com.musicbox.source.SourceRegistry;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

public final class Downloader {

    public interface Callback {
        void onProgress(int percent);

        void onDone(String path);

        void onError(String message);
    }

    private Downloader() {
    }

    public static void downloadSong(final Context context, final Song song, final Callback callback) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    MusicSource source = SourceRegistry.create(context, song.source);
                    if (source == null) throw new IOException("未知音源");

                    String url = source.playUrl(song);
                    File target = uniqueFile(musicDir(), fileName(song), extension(url));
                    write(url, target, callback);
                    callback.onDone(target.getAbsolutePath());
                } catch (Exception e) {
                    callback.onError(message(e));
                }
            }
        }).start();
    }

    public static void downloadLyric(final Context context, final Song song, final Callback callback) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    MusicSource source = SourceRegistry.create(context, song.source);
                    if (source == null) throw new IOException("未知音源");

                    String lyric = source.lyric(song);
                    File target = uniqueFile(musicDir(), fileName(song), ".lrc");
                    FileOutputStream out = new FileOutputStream(target);
                    try {
                        out.write(lyric.getBytes("UTF-8"));
                        out.flush();
                    } finally {
                        out.close();
                    }
                    callback.onDone(target.getAbsolutePath());
                } catch (Exception e) {
                    callback.onError(message(e));
                }
            }
        }).start();
    }

    private static File musicDir() throws IOException {
        File dir = new File(Environment.getExternalStorageDirectory(), "Music/MusicBox");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("无法创建目录 " + dir.getPath());
        }
        return dir;
    }

    private static File uniqueFile(File dir, String baseName, String extension) {
        File file = new File(dir, baseName + extension);
        int index = 1;
        while (file.exists()) {
            file = new File(dir, baseName + " (" + index + ")" + extension);
            index++;
        }
        return file;
    }

    private static String fileName(Song song) {
        String name = song.title == null ? "未命名" : song.title;
        if (song.artist != null && song.artist.length() > 0) {
            name = name + " - " + song.artist;
        }
        name = name.replace('\\', '_').replace('/', '_').replace(':', '_')
                .replace('*', '_').replace('?', '_').replace('"', '_')
                .replace('<', '_').replace('>', '_').replace('|', '_');
        if (name.length() > 80) name = name.substring(0, 80);
        return name.trim();
    }

    private static String extension(String url) {
        String path = url;
        int query = path.indexOf('?');
        if (query >= 0) path = path.substring(0, query);
        String lower = path.toLowerCase();
        if (lower.endsWith(".flac")) return ".flac";
        if (lower.endsWith(".m4a")) return ".m4a";
        if (lower.endsWith(".aac")) return ".aac";
        if (lower.endsWith(".wav")) return ".wav";
        return ".mp3";
    }

    private static void write(String url, File target, Callback callback) throws IOException {
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("User-Agent", "Mozilla/5.0 (Linux; U; Android) MusicBox/1.0");
        RawHttp.Response response = RawHttp.open("GET", url, null, headers);
        InputStream in = response.body;
        FileOutputStream out = null;
        try {
            if (response.code >= 400) throw new IOException("HTTP " + response.code);

            long total = response.contentLength;
            in = response.body;
            out = new FileOutputStream(target);

            byte[] buffer = new byte[16384];
            long done = 0;
            int lastPercent = -1;
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
                done += n;
                if (total > 0) {
                    int percent = (int) (done * 100 / total);
                    if (percent != lastPercent) {
                        lastPercent = percent;
                        callback.onProgress(percent);
                    }
                }
            }
            out.flush();
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception ignored) {
                }
            }
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static String message(Exception e) {
        String message = e.getMessage();
        return message == null || message.length() == 0 ? e.getClass().getSimpleName() : message;
    }
}
