package com.guesssong.catalog;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 从歌词时间轴里定位高潮（副歌）的候选唱段。
 * <p>副歌通常整段重复多次，同一次副歌里不同的起点、不同次的重复都可以出题；
 * {@link #locateAll(List)} 给出一首歌的全部候选，由调用方随机挑选一种，
 * 这样反复抽到同一首歌时不会每次都听到同一段。</p>
 */
public final class ChorusFinder {

    /** 相邻歌词行的最大时间间隔，超过视为中间有空行/间奏，不适合连续出题。 */
    private static final long MAX_GAP_MS = 60_000L;

    /** 目标句归一化后至少保留的字数，太短的（如「哦」）不适合作为答案。 */
    private static final int MIN_TARGET_LENGTH = 2;

    private ChorusFinder() {
    }

    /**
     * 这首歌首选的一个高潮唱段（保持单唱段时代的取法）。
     *
     * @param lines 带时间戳的歌词行（须按时间升序）
     * @return 出题唱段；歌词行不足或找不到可用唱段时返回 null
     */
    public static LyricsClip locate(List<LyricLine> lines) {
        List<LyricsClip> all = locateAll(lines);
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * 这首歌所有可用的高潮出题候选（按发现顺序、按三句文本归一化后去重）。
     * <ol>
     *   <li>重复唱段：把重复出现的两行片段向两侧延伸到最长的重复段，
     *       段内每一个连续三句窗口都是一种候选；</li>
     *   <li>只有单句复现的副歌（每次文字略有不同）：围绕这些重复句取相邻的连续三句窗口；</li>
     *   <li>完全没有重复句：取所有连续三句窗口，按离歌词中部由近到远排序。</li>
     * </ol>
     *
     * @param lines 带时间戳的歌词行（须按时间升序）
     * @return 不可变候选列表；歌词行不足或没有可用窗口时返回空表
     */
    public static List<LyricsClip> locateAll(List<LyricLine> lines) {
        if (lines == null || lines.size() < 3) {
            return List.of();
        }
        int n = lines.size();
        String[] keys = new String[n];
        for (int i = 0; i < n; i++) {
            keys[i] = normalizedKey(lines.get(i));
        }

        // 1) 统计重复的两行片段：key -> 出现的起始位置
        Map<String, List<Integer>> occurrences = new LinkedHashMap<>();
        for (int i = 0; i + 1 < n; i++) {
            String pair = keys[i] + "\u0001" + keys[i + 1];
            occurrences.computeIfAbsent(pair, k -> new ArrayList<>()).add(i);
        }

        // 2) 把每个重复片段向两侧扩展到最长的重复段，按（起点, 长度）去重
        Map<String, int[]> blocks = new LinkedHashMap<>();
        for (List<Integer> starts : occurrences.values()) {
            if (starts.size() < 2) {
                continue;
            }
            int back = 0;
            while (sameAt(keys, starts, -1 - back)) {
                back++;
            }
            int length = 2;
            int offset = 2;
            while (sameAt(keys, starts, offset)) {
                length++;
                offset++;
            }
            int blockStart = starts.get(0) - back;
            blocks.putIfAbsent(blockStart + ":" + length, new int[]{blockStart, length});
        }

        Map<String, LyricsClip> clips = new LinkedHashMap<>();
        // 3) 重复段内每个连续三句窗口都是候选
        for (int[] block : blocks.values()) {
            if (block[1] < 3) {
                continue;
            }
            for (int start = block[0]; start <= block[0] + block[1] - 3; start++) {
                addClip(clips, lines, keys, start);
            }
        }

        // 4) 副歌每次文字略有不同、只重复单句时，围绕重复句的相邻三句窗口也收作候选
        if (clips.size() < 2) {
            Map<String, Integer> counts = new HashMap<>();
            for (String key : keys) {
                counts.merge(key, 1, Integer::sum);
            }
            for (int i = 0; i < n; i++) {
                if (counts.getOrDefault(keys[i], 0) >= 2) {
                    addClip(clips, lines, keys, i);
                    addClip(clips, lines, keys, i - 1);
                    addClip(clips, lines, keys, i - 2);
                }
            }
        }

        // 5) 完全没有重复句：所有合规窗口都可用，离歌中间最近的排最前
        if (clips.isEmpty()) {
            List<Integer> starts = new ArrayList<>();
            for (int start = 0; start + 2 < n; start++) {
                if (validWindow(lines, keys, start)) {
                    starts.add(start);
                }
            }
            starts.sort(Comparator
                    .comparingInt((Integer start) -> Math.abs((start + 1) - n / 2))
                    .thenComparingInt(start -> start));
            for (int start : starts) {
                addClip(clips, lines, keys, start);
            }
        }

        return List.copyOf(clips.values());
    }

    /** 对每个起始位置取同一偏移的歌词行，检查它们是否都存在且文字一致。 */
    private static boolean sameAt(String[] keys, List<Integer> starts, int offset) {
        String value = null;
        for (int start : starts) {
            int index = start + offset;
            if (index < 0 || index >= keys.length) {
                return false;
            }
            if (value == null) {
                value = keys[index];
            } else if (!value.equals(keys[index])) {
                return false;
            }
        }
        return value != null;
    }

    private static boolean validWindow(List<LyricLine> lines, String[] keys, int start) {
        if (start < 0 || start + 2 >= lines.size()) {
            return false;
        }
        if (keys[start].isEmpty() || keys[start + 1].isEmpty() || keys[start + 2].isEmpty()) {
            return false;
        }
        if (keys[start + 2].length() < MIN_TARGET_LENGTH) {
            return false;
        }
        if (isCreditLike(lines.get(start).text())
                || isCreditLike(lines.get(start + 1).text())
                || isCreditLike(lines.get(start + 2).text())) {
            return false;
        }
        return lines.get(start + 1).timeMs() - lines.get(start).timeMs() <= MAX_GAP_MS
                && lines.get(start + 2).timeMs() - lines.get(start + 1).timeMs() <= MAX_GAP_MS;
    }

    /**
     * 取歌词中从第 {@code start} 句起的连续三句窗口（不做「按歌词去重」、也不要求重复出现），
     * 只要窗口合规就返回；供开头型唱段和补足副歌候选时使用。
     */
    static LyricsClip windowAt(List<LyricLine> lines, int start) {
        if (lines == null || start < 0 || start + 2 >= lines.size()) {
            return null;
        }
        LyricLine first = lines.get(start);
        LyricLine second = lines.get(start + 1);
        LyricLine target = lines.get(start + 2);
        String k0 = normalizedKey(first);
        String k1 = normalizedKey(second);
        String k2 = normalizedKey(target);
        if (k0.isEmpty() || k1.isEmpty() || k2.isEmpty() || k2.length() < MIN_TARGET_LENGTH) {
            return null;
        }
        if (isCreditLike(first.text()) || isCreditLike(second.text()) || isCreditLike(target.text())) {
            return null;
        }
        if (second.timeMs() - first.timeMs() > MAX_GAP_MS || target.timeMs() - second.timeMs() > MAX_GAP_MS) {
            return null;
        }
        return new LyricsClip(List.of(first.text(), second.text()), target.text(), first.timeMs(), target.timeMs());
    }

    /** 少量没带冒号、混进歌词正文的版权/编码信息行，不能拿来做提示或答案。 */
    private static boolean isCreditLike(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("isrc") || lower.contains("admin by") || lower.contains("℗") || lower.contains("©");
    }

    private static void addClip(Map<String, LyricsClip> clips, List<LyricLine> lines, String[] keys, int start) {
        if (!validWindow(lines, keys, start)) {
            return;
        }
        String dedupeKey = keys[start] + "\u0001" + keys[start + 1] + "\u0001" + keys[start + 2];
        if (clips.containsKey(dedupeKey)) {
            return;
        }
        LyricLine first = lines.get(start);
        LyricLine second = lines.get(start + 1);
        LyricLine target = lines.get(start + 2);
        clips.put(dedupeKey, new LyricsClip(
                List.of(first.text(), second.text()),
                target.text(),
                first.timeMs(),
                target.timeMs()));
    }

    private static String normalizedKey(LyricLine line) {
        return com.guesssong.game.LyricMatcher.normalizeText(line.text());
    }
}
