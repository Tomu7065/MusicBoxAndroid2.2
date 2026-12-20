package com.musicbox.api;

import android.content.Context;

import com.musicbox.model.Song;
import com.musicbox.net.Http;
import com.musicbox.net.Json;
import com.musicbox.util.B64;
import com.musicbox.util.Crypto;
import com.musicbox.util.Prefs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 酷狗音乐直连。
 * 搜索/歌词走 gateway + android 签名；播放地址走 m.kugou.com 的 playInfo 接口。
 * signature = MD5(盐 + 按 key 排序后的 "k=v" 拼接 + 请求体 + 盐)。
 */
public final class KugouApi {

    private static final String APPID = "1005";
    private static final String CLIENTVER = "20489";
    private static final String SALT = "OIlwieks28dk2k092lksi2UIkp";
    private static final String UA = "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi";
    private static final String UA_IPHONE =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 15_0 like Mac OS X) AppleWebKit/605.1.15";

    private final String dfid;
    private final String mid;

    public KugouApi(Context context) {
        this.dfid = Prefs.kugouDfid(context);
        this.mid = Prefs.kugouMid(context);
    }

    public List<Song> search(String keyword, int limit) throws Exception {
        Map<String, String> p = new LinkedHashMap<String, String>();
        p.put("keyword", keyword);
        p.put("page", "1");
        p.put("pagesize", String.valueOf(limit));
        p.put("platform", "AndroidFilter");
        p.put("iscorrection", "1");
        p.put("privilegefilter", "0");
        p.put("area_code", "1");
        p.put("dopicfull", "1");

        JSONObject root = gatewayGet("https://gateway.kugou.com/v2/search/song",
                p, "complexsearch.kugou.com");
        JSONObject data = root.optJSONObject("data");
        JSONArray lists = data == null ? null : data.optJSONArray("lists");
        if (lists == null) lists = root.optJSONArray("lists");
        if (lists == null) throw new IOException("酷狗搜索无结果");

        List<Song> list = new ArrayList<Song>();
        for (int i = 0; i < lists.length(); i++) {
            JSONObject o = lists.optJSONObject(i);
            if (o == null) continue;
            Song song = new Song();
            song.source = "kugou";
            song.sourceName = "酷狗";
            song.id = Json.str(o, "FileHash", "filehash", "hash");
            song.title = Json.str(o, "SongName", "songname", "name");
            song.artist = cleanSinger(Json.str(o, "SingerName", "singername", "singer"));
            song.album = Json.str(o, "AlbumName", "albumname");
            song.id2 = Json.str(o, "AlbumID", "album_id");
            song.id3 = Json.str(o, "Audioid", "AlbumAudioID", "album_audio_id", "audio_id");
            song.durationMs = Json.timeMs(o, "Duration", "duration");
            if (song.id != null && song.title != null) list.add(song);
        }
        return list;
    }

    public String playUrl(Song song) throws Exception {
        String hash = song.id == null ? "" : song.id.toUpperCase();
        String url = "https://m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash="
                + Http.encode(hash);

        Map<String, String> headers = new HashMap<String, String>();
        headers.put("User-Agent", UA_IPHONE);

        JSONObject root = new JSONObject(Http.get(url, headers));
        String playUrl = Json.str(root, "url");
        if (playUrl != null && playUrl.startsWith("http")) return playUrl;

        JSONObject backup = root.optJSONObject("backup_url");
        if (backup != null) {
            String b = Json.str(backup, "url");
            if (b != null && b.startsWith("http")) return b;
        }

        String error = Json.str(root, "error");
        if (error != null && error.length() > 0) {
            throw new IOException("酷狗：" + error);
        }
        throw new IOException("酷狗未返回播放地址（该曲可能需要 VIP）");
    }

    public String lyric(Song song) throws Exception {
        Map<String, String> p = new LinkedHashMap<String, String>();
        p.put("album_audio_id", song.id3 == null ? "0" : song.id3);
        p.put("duration", String.valueOf(song.durationMs / 1000));
        p.put("hash", song.id == null ? "" : song.id);
        p.put("keyword", song.title + " " + (song.artist == null ? "" : song.artist));
        p.put("lrctxt", "1");
        p.put("man", "no");

        JSONObject root = gatewayGet("https://lyrics.kugou.com/v1/search", p, null);
        JSONArray candidates = root.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) throw new IOException("未找到歌词");
        JSONObject first = candidates.optJSONObject(0);
        if (first == null) throw new IOException("未找到歌词");
        String id = Json.str(first, "id", "ID");
        String accesskey = Json.str(first, "accesskey", "accessKey");
        if (id == null) throw new IOException("未找到歌词");

        Map<String, String> d = new LinkedHashMap<String, String>();
        d.put("ver", "1");
        d.put("client", "android");
        d.put("id", id);
        d.put("accesskey", accesskey == null ? "" : accesskey);
        d.put("fmt", "lrc");
        d.put("charset", "utf8");

        JSONObject dl = gatewayGet("https://lyrics.kugou.com/download", d, null);
        String content = Json.str(dl, "content");
        if (content == null) throw new IOException("歌词内容为空");
        String text = stripBom(B64.decodeToString(content));
        if (text.trim().length() == 0) throw new IOException("歌词解码失败");
        return text.replace("\r", "");
    }

    /** 组装默认参数 + 模块参数 + 签名，并发送 GET。 */
    private JSONObject gatewayGet(String baseUrl, Map<String, String> moduleParams, String router)
            throws Exception {
        String clienttime = String.valueOf(System.currentTimeMillis() / 1000);
        Map<String, String> p = new LinkedHashMap<String, String>();
        p.put("dfid", dfid);
        p.put("mid", mid);
        p.put("uuid", "-");
        p.put("appid", APPID);
        p.put("clientver", CLIENTVER);
        p.put("clienttime", clienttime);
        p.putAll(moduleParams);
        p.put("signature", sign(p));

        StringBuilder url = new StringBuilder(baseUrl).append('?');
        boolean first = true;
        for (Map.Entry<String, String> e : p.entrySet()) {
            if (!first) url.append('&');
            first = false;
            url.append(Http.encode(e.getKey())).append('=').append(Http.encode(e.getValue()));
        }

        Map<String, String> headers = new HashMap<String, String>();
        headers.put("User-Agent", UA);
        headers.put("dfid", dfid);
        headers.put("clienttime", clienttime);
        headers.put("mid", mid);
        headers.put("kg-rc", "1");
        headers.put("kg-thash", "5d816a0");
        headers.put("kg-rec", "1");
        headers.put("kg-rf", "B9EDA08A64250DEFFBCADDEE00F8F25F");
        if (router != null) headers.put("x-router", router);

        return new JSONObject(Http.get(url.toString(), headers));
    }

    /** MD5(盐 + 按 key 排序的 "k=v" + 请求体(空) + 盐)。排序采用字典序，与 JS 一致。 */
    private static String sign(Map<String, String> params) {
        List<String> keys = new ArrayList<String>(params.keySet());
        Collections.sort(keys);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            sb.append(key).append('=').append(params.get(key));
        }
        return Crypto.md5Hex(SALT + sb.toString() + SALT);
    }

    private static String stripBom(String text) {
        if (text != null && text.length() > 0 && text.charAt(0) == '\uFEFF') {
            return text.substring(1);
        }
        return text;
    }

    private String cleanSinger(String singer) {
        if (singer == null) return "";
        String s = singer.replace("<em>", "").replace("</em>", "");
        s = s.replace('、', '/');
        return s.trim();
    }
}
