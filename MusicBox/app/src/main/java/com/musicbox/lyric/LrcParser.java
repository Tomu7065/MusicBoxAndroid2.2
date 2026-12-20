package com.musicbox.lyric;

import com.musicbox.model.LyricLine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LrcParser {

    private static final Pattern TIME =
            Pattern.compile("\\[(\\d{1,2}):(\\d{1,2})(?:[\\.:](\\d{1,3}))?\\]");

    private LrcParser() {
    }

    public static List<LyricLine> parse(String lrc) {
        List<LyricLine> lines = new ArrayList<LyricLine>();
        if (lrc == null) return lines;

        String[] rows = lrc.replace("\r", "").split("\n");
        for (int i = 0; i < rows.length; i++) {
            String row = rows[i].trim();
            if (row.length() == 0) continue;

            Matcher m = TIME.matcher(row);
            List<Long> times = new ArrayList<Long>();
            int lastEnd = 0;
            while (m.find()) {
                long min = Long.parseLong(m.group(1));
                long sec = Long.parseLong(m.group(2));
                long ms = 0;
                String frac = m.group(3);
                if (frac != null) {
                    if (frac.length() == 1) ms = Long.parseLong(frac) * 100;
                    else if (frac.length() == 2) ms = Long.parseLong(frac) * 10;
                    else ms = Long.parseLong(frac);
                }
                times.add(Long.valueOf(min * 60000 + sec * 1000 + ms));
                lastEnd = m.end();
            }
            if (times.isEmpty()) continue;

            String text = row.substring(lastEnd).trim();
            if (text.length() == 0) continue;

            for (int t = 0; t < times.size(); t++) {
                lines.add(new LyricLine(times.get(t).longValue(), text));
            }
        }

        Collections.sort(lines, new Comparator<LyricLine>() {
            public int compare(LyricLine a, LyricLine b) {
                if (a.timeMs < b.timeMs) return -1;
                if (a.timeMs > b.timeMs) return 1;
                return 0;
            }
        });
        return lines;
    }

    /**
     * 把翻译歌词合并到主歌词，输出仍是 LRC 文本，方便直接保存成 .lrc。
     */
    public static String merge(String main, String trans) {
        if (trans == null || trans.trim().length() == 0) return main;

        List<LyricLine> transLines = parse(trans);
        if (transLines.isEmpty()) return main;

        Map<Long, String> map = new HashMap<Long, String>();
        for (int i = 0; i < transLines.size(); i++) {
            LyricLine line = transLines.get(i);
            map.put(Long.valueOf(line.timeMs), line.text);
        }

        List<LyricLine> mainLines = parse(main);
        if (mainLines.isEmpty()) return main;

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < mainLines.size(); i++) {
            LyricLine line = mainLines.get(i);
            sb.append(format(line.timeMs)).append(line.text);
            String t = map.get(Long.valueOf(line.timeMs));
            if (t != null && t.length() > 0 && !t.equals(line.text)) {
                sb.append("  ").append(t);
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    public static int indexAt(List<LyricLine> lines, long positionMs) {
        int index = -1;
        if (lines == null) return index;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).timeMs <= positionMs) index = i;
            else break;
        }
        return index;
    }

    private static String format(long ms) {
        long totalSec = ms / 1000;
        long min = totalSec / 60;
        long sec = totalSec % 60;
        long frac = ms % 1000;
        String fracText = frac < 10 ? "00" + frac : (frac < 100 ? "0" + frac : String.valueOf(frac));
        return "[" + two(min) + ":" + two(sec) + "." + fracText + "]";
    }

    private static String two(long value) {
        return value < 10 ? "0" + value : String.valueOf(value);
    }
}
