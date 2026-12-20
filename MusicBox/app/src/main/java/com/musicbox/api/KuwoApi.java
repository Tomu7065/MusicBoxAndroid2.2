package com.musicbox.api;

import android.text.Html;

import com.musicbox.lyric.LrcParser;
import com.musicbox.model.Song;
import com.musicbox.net.Http;
import com.musicbox.net.Json;
import com.musicbox.util.B64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.InflaterInputStream;

/**
 * 酷我搜索、播放和歌词的 Java 重写。
 * 接口逻辑参考 Apache-2.0 项目 lx-music-mobile 的 kw 模块，并适配音乐盒子。
 */
public final class KuwoApi {

    private static final String UA =
            "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Mobile Safari/537.36";

    public List<Song> search(String keyword, int limit) throws Exception {
        String url = "http://search.kuwo.cn/r.s?client=kt&all=" + Http.encode(keyword)
                + "&pn=0&rn=" + limit
                + "&uid=794762570&ver=kwplayer_ar_9.2.2.1&vipver=1&show_copyright_off=1"
                + "&newver=1&ft=music&cluster=0&strategy=2012&encoding=utf8&rformat=json"
                + "&vermerge=1&mobi=1&issubtitle=1";
        JSONObject root = new JSONObject(Http.get(url, headers()));
        JSONArray rows = root.optJSONArray("abslist");
        if (rows == null) throw new IOException("酷我搜索无结果");

        List<Song> list = new ArrayList<Song>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject o = rows.optJSONObject(i);
            if (o == null) continue;
            String rid = Json.str(o, "MUSICRID", "musicrid");
            if (rid == null) continue;
            Song song = new Song();
            song.source = "kuwo";
            song.sourceName = "酷我";
            song.id = rid.replace("MUSIC_", "");
            song.title = decodeName(Json.str(o, "SONGNAME", "songname"));
            String artist = decodeName(Json.str(o, "ARTIST", "artist"));
            song.artist = artist == null ? "" : artist.replace("&", "、");
            song.album = decodeName(Json.str(o, "ALBUM", "album"));
            song.id2 = Json.str(o, "ALBUMID", "albumid");
            song.durationMs = Json.timeMs(o, "DURATION", "duration");
            if (song.id.length() > 0 && song.title != null) list.add(song);
        }
        return list;
    }

    public String playUrl(Song song) throws Exception {
        String url = "https://antiserver.kuwo.cn/anti.s?type=convert_url3&rid=MUSIC_"
                + Http.encode(song.id) + "&format=mp3&response=url";
        JSONObject root = new JSONObject(Http.get(url, headers()));
        String playUrl = Json.str(root, "url");
        if (playUrl != null && playUrl.startsWith("http")) return playUrl;
        String message = Json.str(root, "msg", "message");
        throw new IOException("酷我未返回播放地址" + (message == null ? "" : "：" + message));
    }

    public String lyric(Song song) throws Exception {
        String url = "http://mlyric.kuwo.cn/mobi.s?f=web&type=lyric&lrcx=1&rid="
                + Http.encode(song.id) + "&encode=utf8";
        byte[] raw = Http.getBytes(url, headers());
        String text = decodeLyric(raw);
        if (text == null || text.trim().length() == 0) throw new IOException("酷我暂无歌词");
        text = text.replaceAll("<-?\\d+,-?\\d+(?:,-?\\d+)?>", "");
        text = decodeName(text);
        if (LrcParser.parse(text).isEmpty()) throw new IOException("酷我歌词解析失败");
        return text.replace("\r", "");
    }

    private static String decodeLyric(byte[] raw) throws Exception {
        if (raw == null || raw.length < 16) throw new IOException("酷我歌词响应为空");
        String header = new String(raw, 0, 10, "US-ASCII");
        if (!"tp=content".equalsIgnoreCase(header)) throw new IOException("酷我歌词响应异常");

        int start = -1;
        for (int i = 0; i + 3 < raw.length; i++) {
            if (raw[i] == 13 && raw[i + 1] == 10 && raw[i + 2] == 13 && raw[i + 3] == 10) {
                start = i + 4;
                break;
            }
        }
        if (start < 0 || start >= raw.length) throw new IOException("酷我歌词内容为空");

        InflaterInputStream in = new InflaterInputStream(
                new ByteArrayInputStream(raw, start, raw.length - start));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int n;
        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        in.close();

        byte[] encoded = B64.decode(new String(out.toByteArray(), "UTF-8"));
        if (encoded.length == 0) throw new IOException("酷我歌词解码失败");
        byte[] key = "yeelion".getBytes("US-ASCII");
        byte[] decoded = new byte[encoded.length];
        for (int i = 0; i < encoded.length; i++) {
            decoded[i] = (byte) (encoded[i] ^ key[i % key.length]);
        }
        return new String(decoded, "UTF-8");
    }

    private static String decodeName(String text) {
        return text == null ? null : Html.fromHtml(text).toString();
    }

    private static Map<String, String> headers() {
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("User-Agent", UA);
        return headers;
    }
}
