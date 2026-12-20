package com.musicbox.api;

import com.musicbox.lyric.LrcParser;
import com.musicbox.model.Song;
import com.musicbox.net.Http;
import com.musicbox.net.Json;
import com.musicbox.util.Crypto;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 咪咕搜索、资源信息、播放和歌词的 Java 重写。
 * 搜索与歌词逻辑参考 Apache-2.0 项目 lx-music-mobile 的 mg 模块。
 */
public final class MiguApi {

    private static final String DEVICE_ID = "963B7AA0D21511ED807EE5846EC87D20";
    private static final String SEARCH_SALT = "6cdc72a439cef99a3418d2a78aa28c73";
    private static final String SEARCH_KEY = "yyapp2d16148780a1dcc7408e06336b98cfd50";
    private static final String UA =
            "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 Mobile Safari/537.36";

    public List<Song> search(String keyword, int limit) throws Exception {
        String time = String.valueOf(System.currentTimeMillis());
        String sign = Crypto.md5Hex(keyword + SEARCH_SALT + SEARCH_KEY + DEVICE_ID + time);
        String url = "https://jadeite.migu.cn/music_search/v3/search/searchAll"
                + "?isCorrect=0&isCopyright=1&searchSwitch=%7B%22song%22%3A1%2C%22album%22%3A0"
                + "%2C%22singer%22%3A0%2C%22tagSong%22%3A1%2C%22mvSong%22%3A0%2C%22bestShow%22%3A1"
                + "%2C%22songlist%22%3A0%2C%22lyricSong%22%3A0%7D&pageSize=" + limit
                + "&text=" + Http.encode(keyword) + "&pageNo=1&sort=0&sid=USS";

        Map<String, String> headers = headers("0146921");
        headers.put("uiVersion", "A_music_3.6.1");
        headers.put("deviceId", DEVICE_ID);
        headers.put("timestamp", time);
        headers.put("sign", sign);

        JSONObject root = new JSONObject(Http.get(url, headers));
        String code = Json.str(root, "code");
        if (!"000000".equals(code)) {
            throw new IOException("咪咕搜索失败：" + Json.str(root, "info"));
        }
        JSONObject result = Json.object(root, "songResultData");
        JSONArray groups = Json.array(result, "resultList");
        if (groups == null) throw new IOException("咪咕搜索无结果");

        List<Song> list = new ArrayList<Song>();
        Set<String> ids = new HashSet<String>();
        for (int i = 0; i < groups.length(); i++) {
            JSONArray group = groups.optJSONArray(i);
            if (group == null) continue;
            for (int j = 0; j < group.length(); j++) {
                JSONObject o = group.optJSONObject(j);
                if (o == null) continue;
                String songId = Json.str(o, "songId");
                String copyrightId = Json.str(o, "copyrightId");
                String contentId = Json.str(o, "contentId");
                if (songId == null || copyrightId == null || ids.contains(copyrightId)) continue;
                ids.add(copyrightId);

                Song song = new Song();
                song.source = "migu";
                song.sourceName = "咪咕";
                song.id = songId;
                song.id2 = copyrightId;
                song.id3 = contentId;
                song.title = Json.str(o, "name", "songName");
                song.artist = joinSingers(Json.array(o, "singerList", "artists"));
                song.album = Json.str(o, "album", "albumName");
                song.durationMs = Json.timeMs(o, "duration");
                fillLyricUrls(song, o);
                if (song.title != null) list.add(song);
            }
        }
        return list;
    }

    public String playUrl(Song song) throws Exception {
        JSONObject data = playInfo(song);
        String url = Json.str(data, "url");
        if (url != null) {
            if (url.startsWith("//")) url = "https:" + url;
            if (url.startsWith("http")) return url.replace("+", "%2B");
        }
        String message = Json.str(data, "auditionsTooltips");
        JSONObject dialog = Json.object(data, "dialogInfo");
        if (message == null && dialog != null) message = Json.str(dialog, "text");
        if (message == null) message = "该歌曲可能无版权或需要会员";
        throw new IOException("咪咕：" + message);
    }

    public String lyric(Song song) throws Exception {
        if (song.lyricUrl == null && song.mrcUrl == null && song.trcUrl == null) loadResource(song);
        if (song.lyricUrl == null && song.mrcUrl == null) playInfo(song);
        if (song.lyricUrl == null) throw new IOException("咪咕暂无可用的普通歌词");

        String main = getText(song.lyricUrl);
        if (main == null || main.trim().length() == 0) throw new IOException("咪咕歌词为空");
        String trans = song.trcUrl == null ? null : getText(song.trcUrl);
        return LrcParser.merge(main.replace("\r", ""),
                trans == null ? null : trans.replace("\r", ""));
    }

    private JSONObject playInfo(Song song) throws Exception {
        if (song.id2 == null || song.id3 == null) loadResource(song);
        if (song.id2 == null || song.id3 == null) throw new IOException("咪咕歌曲资源信息不完整");

        String url = "https://app.c.nf.migu.cn/MIGUM3.0/strategy/pc/listen/v1.0"
                + "?scene=&netType=01&resourceType=2&copyrightId=" + Http.encode(song.id2)
                + "&contentId=" + Http.encode(song.id3) + "&toneFlag=PQ";
        JSONObject root = new JSONObject(Http.get(url, headers("0146951")));
        String code = Json.str(root, "code");
        if (!"000000".equals(code)) {
            String message = Json.str(root, "info");
            throw new IOException("咪咕播放失败" + (message == null ? "" : "：" + message));
        }
        JSONObject data = Json.object(root, "data");
        if (data == null) throw new IOException("咪咕播放响应为空");
        fillLyricUrls(song, data);
        return data;
    }

    private void loadResource(Song song) throws Exception {
        String url = "https://c.musicapp.migu.cn/MIGUM2.0/v1.0/content/resourceinfo.do?resourceType=2";
        JSONObject root = new JSONObject(Http.postForm(url,
                "resourceId=" + Http.encode(song.id), headers("0146921")));
        JSONArray resources = root.optJSONArray("resource");
        if (resources == null || resources.length() == 0) return;
        JSONObject resource = resources.optJSONObject(0);
        if (resource == null) return;
        if (song.id2 == null) song.id2 = Json.str(resource, "copyrightId");
        if (song.id3 == null) song.id3 = Json.str(resource, "contentId");
        fillLyricUrls(song, resource);
    }

    private String getText(String url) throws Exception {
        if (url.startsWith("//")) url = "https:" + url;
        Map<String, String> headers = headers("0146921");
        headers.put("Referer", "https://app.c.nf.migu.cn/");
        return Http.get(url, headers);
    }

    private static void fillLyricUrls(Song song, JSONObject data) {
        String lrc = Json.str(data, "lrcUrl");
        String mrc = Json.str(data, "mrcUrl", "mrcurl");
        String trc = Json.str(data, "trcUrl");
        if (lrc != null) song.lyricUrl = lrc;
        if (mrc != null) song.mrcUrl = mrc;
        if (trc != null) song.trcUrl = trc;
    }

    private static String joinSingers(JSONArray singers) {
        if (singers == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < singers.length(); i++) {
            JSONObject singer = singers.optJSONObject(i);
            String name = singer == null ? null : Json.str(singer, "name");
            if (name == null) continue;
            if (sb.length() > 0) sb.append("/");
            sb.append(name);
        }
        return sb.toString();
    }

    private static Map<String, String> headers(String channel) {
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("User-Agent", UA);
        headers.put("channel", channel);
        if ("0146951".equals(channel)) headers.put("uid", "1234");
        return headers;
    }
}
