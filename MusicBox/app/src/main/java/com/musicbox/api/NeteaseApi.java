package com.musicbox.api;

import android.content.Context;

import com.musicbox.lyric.LrcParser;
import com.musicbox.model.Song;
import com.musicbox.net.Http;
import com.musicbox.net.Json;
import com.musicbox.util.Crypto;
import com.musicbox.util.Prefs;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 网易云音乐直连（weapi 加密）。
 * 加密逻辑与官方实现一致：AES-CBC 双层 + RSA 无填充，见 {@link Crypto#weapi(String)}。
 */
public final class NeteaseApi {

    private static final String DOMAIN = "https://music.163.com";
    private static final String UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    private final String cookie;

    public NeteaseApi(Context context) {
        this.cookie = buildCookie(Prefs.neteaseCookie(context));
    }

    public List<Song> search(String keyword, int limit) throws Exception {
        JSONObject data = new JSONObject();
        data.put("s", keyword);
        data.put("type", 1);
        data.put("limit", limit);
        data.put("offset", 0);
        data.put("total", true);

        JSONObject root = post("/weapi/search/get", data);
        JSONObject result = root.optJSONObject("result");
        JSONArray songs = result == null ? null : result.optJSONArray("songs");
        if (songs == null) throw new IOException("网易云搜索无结果");

        List<Song> list = new ArrayList<Song>();
        for (int i = 0; i < songs.length(); i++) {
            JSONObject o = songs.optJSONObject(i);
            if (o == null) continue;
            Song song = new Song();
            song.source = "netease";
            song.sourceName = "网易云";
            song.id = Json.str(o, "id");
            song.title = Json.str(o, "name");
            song.artist = joinArtists(Json.array(o, "artists", "ar"));
            JSONObject album = Json.object(o, "album", "al");
            if (album != null) song.album = Json.str(album, "name");
            song.durationMs = Json.timeMs(o, "dt", "duration");
            if (song.id != null && song.title != null) list.add(song);
        }
        return list;
    }

    /** 云音乐热歌榜，匿名即可读取（v6 接口无需 weapi 加密）。 */
    public List<Song> recommend(int limit) throws Exception {
        String url = DOMAIN + "/api/v6/playlist/detail?id=3778678&n=" + limit;
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Referer", DOMAIN);
        headers.put("User-Agent", UA);

        JSONObject root = new JSONObject(Http.get(url, headers));
        JSONObject playlist = root.optJSONObject("playlist");
        JSONArray tracks = playlist == null ? null : playlist.optJSONArray("tracks");
        if (tracks == null || tracks.length() == 0) throw new IOException("推荐内容为空");

        List<Song> list = new ArrayList<Song>();
        for (int i = 0; i < tracks.length() && list.size() < limit; i++) {
            JSONObject o = tracks.optJSONObject(i);
            if (o == null) continue;
            Song song = new Song();
            song.source = "netease";
            song.sourceName = "网易云";
            song.id = Json.str(o, "id");
            song.title = Json.str(o, "name");
            song.artist = joinArtists(Json.array(o, "artists", "ar"));
            JSONObject album = Json.object(o, "album", "al");
            if (album != null) song.album = Json.str(album, "name");
            song.durationMs = Json.timeMs(o, "dt", "duration");
            if (song.id != null && song.title != null) list.add(song);
        }
        if (list.isEmpty()) throw new IOException("推荐内容为空");
        return list;
    }

    public String playUrl(String id) throws Exception {
        JSONObject data = new JSONObject();
        data.put("ids", "[\"" + id + "\"]");
        data.put("level", "standard");
        data.put("encodeType", "flac");
        String url = firstUrl(post("/weapi/song/enhance/player/url/v1", data));
        if (url != null) return url;

        JSONObject legacy = new JSONObject();
        legacy.put("ids", "[\"" + id + "\"]");
        legacy.put("br", 320000);
        url = firstUrl(post("/weapi/song/enhance/player/url", legacy));
        if (url == null) {
            throw new IOException("网易云未返回播放地址（可能受版权限制，可在设置中填入会员 Cookie）");
        }
        return url;
    }

    public String lyric(String id) throws Exception {
        JSONObject data = new JSONObject();
        data.put("id", id);
        data.put("lv", -1);
        data.put("kv", -1);
        data.put("tv", -1);
        data.put("rv", -1);
        data.put("_nmclfl", 1);

        JSONObject root = post("/weapi/song/lyric", data);
        JSONObject lrc = root.optJSONObject("lrc");
        String main = lrc == null ? null : Json.str(lrc, "lyric");
        if (main == null || main.trim().length() == 0) throw new IOException("暂无歌词");

        JSONObject transObj = root.optJSONObject("tlyric");
        String trans = transObj == null ? null : Json.str(transObj, "lyric");
        return LrcParser.merge(main, trans);
    }

    private JSONObject post(String path, JSONObject data) throws Exception {
        data.put("csrf_token", "");
        String[] enc = Crypto.weapi(data.toString());
        String body = "params=" + Http.encode(enc[0]) + "&encSecKey=" + Http.encode(enc[1]);

        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Referer", DOMAIN);
        headers.put("User-Agent", UA);
        headers.put("Cookie", cookie);

        return new JSONObject(Http.postForm(DOMAIN + path, body, headers));
    }

    private String firstUrl(JSONObject root) {
        JSONArray data = root.optJSONArray("data");
        if (data == null) return null;
        for (int i = 0; i < data.length(); i++) {
            JSONObject o = data.optJSONObject(i);
            if (o == null) continue;
            String url = Json.str(o, "url");
            if (url != null && url.startsWith("http")) return url;
        }
        return null;
    }

    private String joinArtists(JSONArray artists) {
        if (artists == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < artists.length(); i++) {
            JSONObject o = artists.optJSONObject(i);
            if (o == null) continue;
            String name = Json.str(o, "name");
            if (name == null) continue;
            if (sb.length() > 0) sb.append("/");
            sb.append(name);
        }
        return sb.toString();
    }

    private static String buildCookie(String userCookie) {
        StringBuilder sb = new StringBuilder();
        sb.append("_ntes_nuid=").append(Crypto.randomHex(16));
        sb.append("; NMTID=00O").append(Crypto.randomHex(9));
        sb.append("; os=pc; appver=3.1.17.204416; channel=netease; __remember_me=true");
        if (userCookie != null && userCookie.length() > 0) {
            sb.append("; ").append(userCookie);
        }
        return sb.toString();
    }
}
