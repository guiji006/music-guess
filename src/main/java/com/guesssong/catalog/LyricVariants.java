package com.guesssong.catalog;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.guesssong.game.LyricMatcher;

/**
 * 「接歌词」每首歌的三种出题唱段：
 * <ol>
 *   <li>开头型：前奏结束后，从第一句真正开唱的歌词起，唱完前两句，在第三句时间戳停下；</li>
 *   <li>副歌甲：可用的副歌候选里开始时间最早的一段（歌词不与开头型重复）；</li>
 *   <li>副歌乙：可用的副歌候选里开始时间最晚的一段（歌词不与前两种重复）。</li>
 * </ol>
 * 每次抽到同一首歌时，由调用方从这三种里随机挑一种，这样再抽到同一首歌不会总听到同一段。
 * 极少数整首歌只有两种不同歌词窗口时，第三种退而取同一段副歌在歌里更靠后的一遍
 * （歌词相同、播放区间不同），保证仍有三种可选。
 */
public final class LyricVariants {

    /** 每种唱法的候选数：开头型一种 + 副歌两种。 */
    public static final int SIZE = 3;

    private LyricVariants() {
    }

    /**
     * 「开头型」唱段：从最上面开始，找到第一组可用的连续三句歌词，前两句作提示，第三句作答案。
     * 歌首的作词/制作信息、ISRC 等无效行会被跳过。
     *
     * @return 开头型唱段；没有可用窗口时返回 null
     */
    public static LyricsClip intro(List<LyricLine> lines) {
        if (lines == null) {
            return null;
        }
        for (int start = 0; start + 2 < lines.size(); start++) {
            LyricsClip clip = ChorusFinder.windowAt(lines, start);
            if (clip != null) {
                return clip;
            }
        }
        return null;
    }

    /**
     * 组装一首歌最多三种出题唱段（顺序：开头型、副歌甲、副歌乙）。
     * 返回的列表不可变，元素互不重复（同一个播放位置不会出现两次）。
     */
    public static List<LyricsClip> build(List<LyricLine> lines) {
        if (lines == null || lines.size() < 3) {
            return List.of();
        }
        List<LyricsClip> menu = new ArrayList<>(SIZE);
        Set<String> usedTexts = new HashSet<>();

        LyricsClip intro = intro(lines);
        if (intro != null) {
            menu.add(intro);
            usedTexts.add(textKey(intro));
        }

        List<LyricsClip> chorus = new ArrayList<>(ChorusFinder.locateAll(lines));
        chorus.sort(Comparator.comparingLong(LyricsClip::playStartMs)
                .thenComparingLong(LyricsClip::pauseAtMs));

        // 副歌甲：歌词与开头型不同（开头型本身就是副歌时跳过同文字的候选）里最早的一段
        for (LyricsClip clip : chorus) {
            if (usedTexts.add(textKey(clip))) {
                menu.add(clip);
                break;
            }
        }
        // 副歌乙：从后往前找，取歌词与前面都不同里开始时间最晚的一段
        for (int i = chorus.size() - 1; i >= 0 && menu.size() < SIZE; i--) {
            LyricsClip clip = chorus.get(i);
            if (usedTexts.add(textKey(clip))) {
                menu.add(clip);
            }
        }

        if (menu.size() >= SIZE) {
            return List.copyOf(menu);
        }

        // 歌词窗口不够三种（如整首只重复同一段 4 句）：用同一副歌在更靠后位置再唱一遍的窗口补足。
        Set<String> chorusTexts = new HashSet<>();
        for (LyricsClip clip : chorus) {
            chorusTexts.add(textKey(clip));
        }
        fillFromBottom(lines, menu, chorusTexts);
        // 兜底：只要窗口合规，任何还没用过的位置都可以补位
        fillFromBottom(lines, menu, null);
        return List.copyOf(menu);
    }

    private static void fillFromBottom(List<LyricLine> lines, List<LyricsClip> menu,
                                       Set<String> allowedTexts) {
        Set<Long> usedStarts = new HashSet<>();
        for (LyricsClip clip : menu) {
            usedStarts.add(clip.playStartMs());
        }
        for (int start = lines.size() - 3; start >= 0 && menu.size() < SIZE; start--) {
            LyricsClip clip = ChorusFinder.windowAt(lines, start);
            if (clip == null || usedStarts.contains(clip.playStartMs())) {
                continue;
            }
            if (allowedTexts != null && !allowedTexts.contains(textKey(clip))) {
                continue;
            }
            menu.add(clip);
            usedStarts.add(clip.playStartMs());
        }
    }

    /** 三句歌词归一化后拼起来的文字指纹，用来避免三种出法歌词重复。 */
    private static String textKey(LyricsClip clip) {
        return LyricMatcher.normalizeText(clip.hintLines().get(0)) + "\u0001"
                + LyricMatcher.normalizeText(clip.hintLines().get(1)) + "\u0001"
                + LyricMatcher.normalizeText(clip.targetText());
    }
}
