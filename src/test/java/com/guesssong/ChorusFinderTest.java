package com.guesssong;

import java.util.List;

import com.guesssong.catalog.ChorusFinder;
import com.guesssong.catalog.LrcParser;
import com.guesssong.catalog.LyricLine;
import com.guesssong.catalog.LyricsClip;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ChorusFinderTest {

    private static List<LyricLine> lines(String lrc) {
        return LrcParser.parse(lrc);
    }

    @Test
    @DisplayName("找到重复出现的两行片段：提示两句，目标是第三句")
    void findsRepeatedChorus() {
        List<LyricLine> lines = lines("""
                [00:05.00]主歌第一句
                [00:07.00]主歌第二句
                [00:09.60]月亮代表我的心
                [00:12.00]你问我爱你有多深
                [00:15.00]我爱你有几分
                [00:18.00]月亮代表我的心
                [00:21.00]你问我爱你有多深
                [00:24.00]我爱你有几分
                """);
        LyricsClip clip = ChorusFinder.locate(lines);
        assertThat(clip).isNotNull();
        assertThat(clip.hintLines()).containsExactly("月亮代表我的心", "你问我爱你有多深");
        assertThat(clip.targetText()).isEqualTo("我爱你有几分");
        assertThat(clip.playStartMs()).isEqualTo(9_600);
        assertThat(clip.pauseAtMs()).isEqualTo(15_000);
    }

    @Test
    @DisplayName("无重复三句时退回中部连续唱段")
    void fallsBackToMiddleWhenNoRepetition() {
        List<LyricLine> lines = lines("""
                [00:01.00]第一句
                [00:02.00]第二句
                [00:03.00]第三句
                [00:04.00]第四句
                [00:05.00]第五句
                """);
        LyricsClip clip = ChorusFinder.locate(lines);
        assertThat(clip).isNotNull();
        assertThat(clip.hintLines()).containsExactly("第二句", "第三句");
        assertThat(clip.targetText()).isEqualTo("第四句");
        assertThat(clip.playStartMs()).isEqualTo(2_000);
        assertThat(clip.pauseAtMs()).isEqualTo(4_000);
    }

    @Test
    @DisplayName("不足三行或在结尾截断时返回 null")
    void returnsNullWhenTooShortOrTruncated() {
        assertThat(ChorusFinder.locate(lines("[00:01.00]一\n[00:02.00]二"))).isNull();
        assertThat(ChorusFinder.locate(null)).isNull();
        assertThat(ChorusFinder.locate(List.of())).isNull();
        // 重复片段出现在歌词末尾，第三句越界 -> 用第二次出现的位置仍越界时只能退回中部
        List<LyricLine> tail = lines("""
                [00:01.00]句一
                [00:02.00]句二
                [00:03.00]句三
                [00:04.00]句四
                [00:05.00]副歌句一
                [00:06.00]副歌句二
                """);
        // 只有 2 行副歌且没有第三句，但中部存在可用三句
        LyricsClip clip = ChorusFinder.locate(tail);
        assertThat(clip).isNotNull();
        assertThat(clip.hintLines()).hasSize(2);
        assertThat(clip.pauseAtMs()).isGreaterThan(clip.playStartMs());
    }

    @Test
    @DisplayName("相邻句间隔过大（空行/间奏）不用该位置出题")
    void skipsHugeGaps() {
        List<LyricLine> lines = lines("""
                [00:01.00]句一
                [00:02.00]句二
                [01:30.00]句三
                [01:31.00]句四
                [01:32.00]句五
                """);
        LyricsClip clip = ChorusFinder.locate(lines);
        assertThat(clip).isNotNull();
        // 跳过 1->2 与 3 之间的大间隔，应落在 3/4/5
        assertThat(clip.hintLines()).containsExactly("句三", "句四");
        assertThat(clip.targetText()).isEqualTo("句五");
    }

    @Test
    @DisplayName("重复出现的作词/制作人信息不会被当作副歌提示")
    void neverUsesCreditsAsChorus() {
        List<LyricLine> lines = lines("""
                [00:00.00] 编曲 : 郑楠
                [00:01.00] 制作人 : 郑楠
                [00:10.00] 副歌第一句
                [00:12.00] 副歌第二句
                [00:14.00] 副歌第三句
                [00:20.00] 副歌第一句
                [00:22.00] 副歌第二句
                [00:24.00] 副歌第三句
                [00:30.00] 编曲 : 郑楠
                [00:31.00] 制作人 : 郑楠
                """);
        LyricsClip clip = ChorusFinder.locate(lines);
        assertThat(clip).isNotNull();
        assertThat(clip.hintLines()).containsExactly("副歌第一句", "副歌第二句");
        assertThat(clip.targetText()).isEqualTo("副歌第三句");
        assertThat(clip.playStartMs()).isEqualTo(10_000);
        assertThat(clip.pauseAtMs()).isEqualTo(14_000);
    }

    @Test
    @DisplayName("同一条副歌里的不同起点都是候选：换一种起法就是不同的提示和答案")
    void offersEveryWindowInsideRepeatedChorus() {
        List<LyricLine> lines = lines("""
                [00:05.00]第一句
                [00:07.00]第二句
                [00:09.00]第三句
                [00:11.00]第四句
                [01:05.00]第一句
                [01:07.00]第二句
                [01:09.00]第三句
                [01:11.00]第四句
                """);
        List<LyricsClip> all = ChorusFinder.locateAll(lines);
        assertThat(all).hasSize(2);
        assertThat(all).extracting(LyricsClip::targetText).containsExactly("第三句", "第四句");
        assertThat(all.get(0).hintLines()).containsExactly("第一句", "第二句");
        assertThat(all.get(1).hintLines()).containsExactly("第二句", "第三句");
        assertThat(all.get(1).playStartMs()).isEqualTo(7_000);
        assertThat(all.get(1).pauseAtMs()).isEqualTo(11_000);
    }

    @Test
    @DisplayName("副歌每次文字略有不同、只重复单句时，也能围绕重复句给出多个候选")
    void offersAroundRepeatedSingleLine() {
        List<LyricLine> lines = lines("""
                [00:01.00]开场第一句
                [00:03.00]开场第二句
                [00:05.00]副歌第一句
                [00:07.00]副歌第二句
                [00:09.00]副歌第三句
                [00:20.00]间奏以后
                [00:22.00]副歌第一句
                [00:24.00]不一样的一句
                [00:26.00]又是另一句
                """);
        List<LyricsClip> all = ChorusFinder.locateAll(lines);
        assertThat(all).hasSizeGreaterThanOrEqualTo(2);
        assertThat(all).anySatisfy(clip -> {
            assertThat(clip.hintLines()).containsExactly("副歌第一句", "副歌第二句");
            assertThat(clip.targetText()).isEqualTo("副歌第三句");
        });
        assertThat(all).anySatisfy(clip -> {
            assertThat(clip.hintLines()).containsExactly("副歌第一句", "不一样的一句");
            assertThat(clip.targetText()).isEqualTo("又是另一句");
        });
    }

    @Test
    @DisplayName("完全没有重复句时，所有合规窗口都是候选，首选仍是最靠近中部的窗口")
    void offersMultipleWindowsWhenNoRepetition() {
        List<LyricLine> lines = lines("""
                [00:01.00]第一句
                [00:02.00]第二句
                [00:03.00]第三句
                [00:04.00]第四句
                [00:05.00]第五句
                """);
        List<LyricsClip> all = ChorusFinder.locateAll(lines);
        assertThat(all).extracting(LyricsClip::targetText).containsExactly("第四句", "第三句", "第五句");
        assertThat(all.get(0).hintLines()).containsExactly("第二句", "第三句");
    }

    @Test
    @DisplayName("混进副歌里的版权/编码信息行不会成为提示或答案")
    void neverUsesCreditLikeJunkLines() {
        List<LyricLine> lines = lines("""
                [00:01.00]副歌第一句
                [00:02.00]副歌第二句
                [00:03.00]副歌第三句
                [00:05.00]副歌第一句
                [00:06.00]副歌第二句
                [00:07.00]副歌第三句
                [00:08.00](Admin By Warner Music Publ. H.K. Ltd.)
                [00:30.00]副歌第一句
                [00:31.00]副歌第二句
                [00:32.00]副歌第三句
                """);
        List<LyricsClip> all = ChorusFinder.locateAll(lines);
        assertThat(all).isNotEmpty();
        assertThat(all).allSatisfy(clip -> {
            assertThat(clip.hintLines()).noneMatch(line -> line.contains("Admin By"));
            assertThat(clip.targetText()).doesNotContain("Admin By");
        });
    }
}
