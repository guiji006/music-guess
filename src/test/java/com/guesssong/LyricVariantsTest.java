package com.guesssong;

import java.util.List;
import java.util.Set;

import com.guesssong.catalog.LrcParser;
import com.guesssong.catalog.LyricLine;
import com.guesssong.catalog.LyricVariants;
import com.guesssong.catalog.LyricsClip;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LyricVariantsTest {

    private static List<LyricLine> lines(String lrc) {
        return LrcParser.parse(lrc);
    }

    @Test
    @DisplayName("普通歌曲：开头型取前奏后三句，副歌甲/乙取最早与最晚的两段不同歌词")
    void buildsIntroPlusEarliestAndLatestChorus() {
        List<LyricLine> lines = lines("""
                [00:10.00]开场第一句
                [00:12.00]开场第二句
                [00:14.00]开场第三句
                [00:16.00]主歌第四句
                [00:30.00]副歌第一句
                [00:32.00]副歌第二句
                [00:34.00]副歌第三句
                [00:36.00]副歌第四句
                [01:00.00]副歌第一句
                [01:02.00]副歌第二句
                [01:04.00]副歌第三句
                [01:06.00]副歌第四句
                """);
        List<LyricsClip> menu = LyricVariants.build(lines);
        assertThat(menu).hasSize(3);
        LyricsClip intro = menu.get(0);
        assertThat(intro.hintLines()).containsExactly("开场第一句", "开场第二句");
        assertThat(intro.targetText()).isEqualTo("开场第三句");
        assertThat(intro.playStartMs()).isEqualTo(10_000);
        assertThat(intro.pauseAtMs()).isEqualTo(14_000);
        LyricsClip earliest = menu.get(1);
        assertThat(earliest.hintLines()).containsExactly("副歌第一句", "副歌第二句");
        assertThat(earliest.targetText()).isEqualTo("副歌第三句");
        assertThat(earliest.playStartMs()).isEqualTo(30_000);
        LyricsClip latest = menu.get(2);
        assertThat(latest.hintLines()).containsExactly("副歌第二句", "副歌第三句");
        assertThat(latest.targetText()).isEqualTo("副歌第四句");
        assertThat(latest.playStartMs()).isEqualTo(32_000);
        // 三个唱段的歌词文字互不相同
        assertThat(Set.of(texts(intro), texts(earliest), texts(latest))).hasSize(3);
    }

    @Test
    @DisplayName("开场即副歌：跳过与开头型同词的副歌候选，取剩下两个不同窗口")
    void skipsChorusWindowWithSameLyricsAsIntro() {
        List<LyricLine> lines = lines("""
                [00:05.00]A句一
                [00:07.00]A句二
                [00:09.00]A句三
                [00:11.00]A句四
                [00:13.00]A句五
                [00:20.00]B句一
                [00:22.00]B句二
                [00:24.00]B句三
                [00:40.00]A句一
                [00:42.00]A句二
                [00:44.00]A句三
                [00:46.00]A句四
                [00:48.00]A句五
                """);
        List<LyricsClip> menu = LyricVariants.build(lines);
        assertThat(menu).hasSize(3);
        // 开头型 = 第 0 句起的窗口（同时也是最早的一个副歌候选）
        assertThat(menu.get(0).hintLines()).containsExactly("A句一", "A句二");
        assertThat(menu.get(0).targetText()).isEqualTo("A句三");
        assertThat(menu.get(0).playStartMs()).isEqualTo(5_000);
        // 副歌甲跳过同词的 A句一/A句二→A句三，取第二个起点
        assertThat(menu.get(1).hintLines()).containsExactly("A句二", "A句三");
        assertThat(menu.get(1).targetText()).isEqualTo("A句四");
        assertThat(menu.get(1).playStartMs()).isEqualTo(7_000);
        // 副歌乙取最后一个不同窗口
        assertThat(menu.get(2).hintLines()).containsExactly("A句三", "A句四");
        assertThat(menu.get(2).targetText()).isEqualTo("A句五");
        assertThat(menu.get(2).playStartMs()).isEqualTo(9_000);
        assertThat(Set.of(texts(menu.get(0)), texts(menu.get(1)), texts(menu.get(2)))).hasSize(3);
    }

    @Test
    @DisplayName("只有两种不同歌词窗口的歌曲（如《情人》）：第三种用同一副歌靠后的一遍补足")
    void fillsThirdVariantWithLaterOccurrenceWhenOnlyTwoLyricWindowsExist() {
        List<LyricLine> lines = lines("""
                [00:05.00]副歌第一句
                [00:07.00]副歌第二句
                [00:09.00]副歌第三句
                [00:11.00]副歌第四句
                [01:05.00]副歌第一句
                [01:07.00]副歌第二句
                [01:09.00]副歌第三句
                [01:11.00]副歌第四句
                """);
        List<LyricsClip> menu = LyricVariants.build(lines);
        assertThat(menu).hasSize(3);
        assertThat(menu.get(0).hintLines()).containsExactly("副歌第一句", "副歌第二句");
        assertThat(menu.get(0).targetText()).isEqualTo("副歌第三句");
        assertThat(menu.get(1).hintLines()).containsExactly("副歌第二句", "副歌第三句");
        assertThat(menu.get(1).targetText()).isEqualTo("副歌第四句");
        // 第三种：同一段副歌在 01:07 开始的第二遍（文字与副歌乙相同，播放位置不同）
        assertThat(menu.get(2).hintLines()).containsExactly("副歌第二句", "副歌第三句");
        assertThat(menu.get(2).targetText()).isEqualTo("副歌第四句");
        assertThat(menu.get(2).playStartMs()).isEqualTo(67_000);
        assertThat(menu.get(2).pauseAtMs()).isEqualTo(71_000);
        // 三个播放位置互不重复
        assertThat(menu).extracting(LyricsClip::playStartMs).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("开头型跳过歌首的制作信息/ISRC 行，从第一句真正歌词起唱")
    void introSkipsLeadingCreditsAndIsrc() {
        List<LyricLine> lines = lines("""
                [00:00.00] 作词 : 某人
                [00:01.00] 录制：Lightroom Studio
                [00:02.00] 工程师 : Derrick Sepnio
                [00:03.00] ISRC TW-A45-00-653-01
                [00:15.36] 爱一个人或许要慷慨
                [00:20.28] 若只想要被爱
                [00:22.56] 最后没有了对白
                """);
        LyricsClip intro = LyricVariants.intro(lines);
        assertThat(intro).isNotNull();
        assertThat(intro.hintLines()).containsExactly("爱一个人或许要慷慨", "若只想要被爱");
        assertThat(intro.targetText()).isEqualTo("最后没有了对白");
        assertThat(intro.playStartMs()).isEqualTo(15_360);
        assertThat(intro.pauseAtMs()).isEqualTo(22_560);
    }

    @Test
    @DisplayName("没有重复歌词的普通歌曲：三种也可用——开头型 + 两个不同窗口")
    void buildsThreeVariantsForSongWithoutRepeatedChorus() {
        List<LyricLine> lines = lines("""
                [00:01.00]第一句
                [00:02.00]第二句
                [00:03.00]第三句
                [00:04.00]第四句
                [00:05.00]第五句
                """);
        List<LyricsClip> menu = LyricVariants.build(lines);
        assertThat(menu).hasSize(3);
        assertThat(menu.get(0).hintLines()).containsExactly("第一句", "第二句");
        assertThat(menu.get(0).targetText()).isEqualTo("第三句");
        assertThat(menu.get(1).hintLines()).containsExactly("第二句", "第三句");
        assertThat(menu.get(1).targetText()).isEqualTo("第四句");
        assertThat(menu.get(2).hintLines()).containsExactly("第三句", "第四句");
        assertThat(menu.get(2).targetText()).isEqualTo("第五句");
    }

    @Test
    @DisplayName("歌词行不足三句时返回空；null/空列表不抛异常")
    void returnsEmptyWhenTooShort() {
        assertThat(LyricVariants.build(null)).isEmpty();
        assertThat(LyricVariants.build(List.of())).isEmpty();
        assertThat(LyricVariants.build(lines("[00:01.00]一\n[00:02.00]二"))).isEmpty();
        assertThat(LyricVariants.intro(lines("[00:01.00]一\n[00:02.00]二"))).isNull();
    }

    private static String texts(LyricsClip clip) {
        return String.join("|", clip.hintLines()) + "->" + clip.targetText();
    }
}
