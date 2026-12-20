package com.musicbox.api;

import com.musicbox.model.Song;
import com.musicbox.net.Http;
import com.musicbox.net.Json;
import com.musicbox.util.B64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * QQ 音乐直连。接口无需签名，直接 POST JSON 到 musicu.fcg。
 */
public final class QqApi {

    private static final String ENDPOINT = "https://u.y.qq.com/cgi-bin/musicu.fcg";
    private static final String UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:109.0) Gecko/20100101 Firefox/115.0";

    public List<Song> search(String keyword, int limit) throws Exception {
        JSONObject param = new JSONObject();
        param.put("grp", 1);
        param.put("num_per_page", limit);
        param.put("page_num", 1);
        param.put("query", keyword);
        param.put("search_type", 0);

        JSONObject req = new JSONObject();
        req.put("method", "DoSearchForQQMusicDesktop");
        req.put("module", "music.search.SearchCgiService");
        req.put("param", param);

        JSONObject comm = new JSONObject();
        comm.put("ct", "19");
        comm.put("cv", "1859");
        comm.put("uin", "0");

        JSONObject body = new JSONObject();
        body.put("comm", comm);
        body.put("req", req);

        JSONObject root = post(body);
        JSONObject data = Json.object(root, "req");
        data = Json.object(data, "data");
        data = Json.object(data, "body");
        JSONObject songObj = Json.object(data, "song");
        JSONArray list = songObj == null ? null : songObj.optJSONArray("list");
        if (list == null) throw new IOException("QQ音乐搜索无结果");

        List<Song> result = new ArrayList<Song>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o == null) continue;
            Song song = new Song();
            song.source = "qq";
            song.sourceName = "QQ音乐";
            song.id = Json.str(o, "mid", "songmid");
            song.title = Json.str(o, "name", "title");
            song.artist = joinSingers(Json.array(o, "singer", "singers"));
            JSONObject album = Json.object(o, "album");
            if (album != null) song.album = Json.str(album, "name");
            song.durationMs = Json.timeMs(o, "interval", "duration");
            if (song.id != null && song.title != null) result.add(song);
        }
        return result;
    }

    public String playUrl(String mid) throws Exception {
        String url = requestUrl(mid, "M500", "mp3");
        if (url != null) return url;
        // 回退：单 songmid 文件名
        url = requestUrl(mid, "", "mp3");
        if (url == null) throw new IOException("QQ音乐未返回播放地址（该曲可能需要 VIP 或无版权）");
        return url;
    }

    public String lyric(String mid) throws Exception {
        String url = "https://i.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg"
                + "?songmid=" + Http.encode(mid)
                + "&g_tk=5381&format=json&inCharset=utf8&outCharset=utf-8&nobase64=1";

        Map<String, String> headers = new HashMap<String, String>();
        headers.put("User-Agent", UA);
        headers.put("Referer", "https://y.qq.com/");

        String text = Http.get(url, headers).trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) throw new IOException("歌词响应异常");
        JSONObject root = new JSONObject(text.substring(start, end + 1));

        String main = Json.str(root, "lyric");
        if (main != null && main.indexOf("[0") < 0 && looksBase64(main)) {
            main = B64.decodeToString(main);
        }
        if (main == null || main.trim().length() == 0) throw new IOException("暂无歌词");

        String trans = Json.str(root, "trans");
        if (trans != null && trans.indexOf("[0") < 0 && looksBase64(trans)) {
            trans = B64.decodeToString(trans);
        }
        if (trans != null && trans.trim().length() > 0) {
            return main.replace("\r", "") + "\n" + trans.replace("\r", "");
        }
        return main.replace("\r", "");
    }

    private String requestUrl(String mid, String prefix, String suffix) throws Exception {
        String filename = prefix + mid + mid + "." + suffix;

        JSONObject param = new JSONObject();
        param.put("filename", new JSONArray().put(filename));
        param.put("guid", "10000");
        param.put("songmid", new JSONArray().put(mid));
        param.put("songtype", new JSONArray().put(0));
        param.put("uin", "0");
        param.put("loginflag", 1);
        param.put("platform", "20");

        JSONObject req1 = new JSONObject();
        req1.put("module", "vkey.GetVkeyServer");
        req1.put("method", "CgiGetVkey");
        req1.put("param", param);

        JSONObject comm = new JSONObject();
        comm.put("uin", "0");
        comm.put("format", "json");
        comm.put("ct", 24);
        comm.put("cv", 0);

        JSONObject body = new JSONObject();
        body.put("req_1", req1);
        body.put("loginUin", "0");
        body.put("comm", comm);

        JSONObject root = post(body);
        JSONObject data = Json.object(root, "req_1");
        data = Json.object(data, "data");
        if (data == null) return null;

        String sip = "";
        JSONArray sipArr = data.optJSONArray("sip");
        if (sipArr != null && sipArr.length() > 0) sip = sipArr.optString(0, "");

        JSONArray infos = data.optJSONArray("midurlinfo");
        if (infos == null || infos.length() == 0) return null;
        JSONObject info = infos.optJSONObject(0);
        String purl = info == null ? null : Json.str(info, "purl");
        if (purl == null || purl.length() == 0) return null;
        return sip + purl;
    }

    private JSONObject post(JSONObject body) throws Exception {
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("User-Agent", UA);
        headers.put("Referer", "https://y.qq.com/");
        headers.put("Content-Type", "application/json;charset=UTF-8");
        String text = Http.postJson(ENDPOINT, body.toString(), headers);
        return new JSONObject(text);
    }

    private String joinSingers(JSONArray singers) {
        if (singers == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < singers.length(); i++) {
            Object item = singers.opt(i);
            String name = null;
            if (item instanceof JSONObject) name = Json.str((JSONObject) item, "name", "title");
            else if (item instanceof String) name = (String) item;
            if (name == null || name.length() == 0) continue;
            if (sb.length() > 0) sb.append("/");
            sb.append(name);
        }
        return sb.toString();
    }

    private static boolean looksBase64(String s) {
        if (s.length() < 24) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9') || c == '+' || c == '/' || c == '=';
            if (!ok) return false;
        }
        return true;
    }
}
