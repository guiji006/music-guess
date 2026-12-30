package com.guesssong;

import java.util.List;

import com.guesssong.catalog.LrcParser;
import com.guesssong.catalog.LyricLine;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LrcParserTest {

    @Test
    @DisplayName("解析普通时间戳行并按时间升序")
    void parsesBasicLines() {
        List<LyricLine> lines = LrcParser.parse("[00:03.50]第一句\n[00:01.00]第二句\n[00:02.00]第三句");
        assertThat(lines).hasSize(3);
        assertThat(lines.get(0).timeMs()).isEqualTo(1000);
        assertThat(lines.get(0).text()).isEqualTo("第二句");
        assertThat(lines.get(1).timeMs()).isEqualTo(2000);
        assertThat(lines.get(2).timeMs()).isEqualTo(3500);
    }

    @Test
    @DisplayName("支持一行多个时间戳：每个时间戳产出一行")
    void parsesRepeatedTimestamps() {
        List<LyricLine> lines = LrcParser.parse("[01:00.00][01:05.50]重复句");
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0).timeMs()).isEqualTo(60_000);
        assertThat(lines.get(1).timeMs()).isEqualTo(65_500);
        assertThat(lines.get(0).text()).isEqualTo("重复句");
        assertThat(lines.get(1).text()).isEqualTo("重复句");
    }

    @Test
    @DisplayName("支持 offset 整体偏移")
    void appliesOffset() {
        List<LyricLine> lines = LrcParser.parse("[offset:+2000]\n[00:05.00]句一\n[00:06.00]句二");
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0).timeMs()).isEqualTo(7000);
        assertThat(lines.get(1).timeMs()).isEqualTo(8000);
    }

    @Test
    @DisplayName("跳过元数据行、注释行、空文本行")
    void skipsMetadataAndEmpty() {
        List<LyricLine> lines = LrcParser.parse(
                "[ti:歌名]\n[ar:歌手]\n[00:01.00]\n[00:02.00]实际歌词\n[00:03.00]   \n[00:04.00]另一句");
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0).text()).isEqualTo("实际歌词");
        assertThat(lines.get(1).text()).isEqualTo("另一句");
    }

    @Test
    @DisplayName("空内容返回空列表")
    void emptyContentReturnsEmpty() {
        assertThat(LrcParser.parse(null)).isEmpty();
        assertThat(LrcParser.parse("   \n  ")).isEmpty();
    }

    @Test
    @DisplayName("毫秒精度：支持 .x .xx .xxx")
    void fractionPrecision() {
        List<LyricLine> lines = LrcParser.parse("[00:00.1]a\n[00:00.12]b\n[00:00.123]c\n[00:01.2]d");
        assertThat(lines.get(0).timeMs()).isEqualTo(100);
        assertThat(lines.get(1).timeMs()).isEqualTo(120);
        assertThat(lines.get(2).timeMs()).isEqualTo(123);
        assertThat(lines.get(3).timeMs()).isEqualTo(1200);
    }

    @Test
    @DisplayName("支持小时级时间戳")
    void parsesHourTimestamps() {
        List<LyricLine> lines = LrcParser.parse("[01:02:03.50]长歌");
        assertThat(lines.get(0).timeMs()).isEqualTo(3_723_500);
    }

    @Test
    @DisplayName("跳过带时间戳的词曲/制作信息行，以及只有演唱者标签的行")
    void skipsCreditsAndBareSpeakerLabels() {
        String lrc = """
                [00:00.000] 作词 : 林夕
                [00:01.000] 作曲 : 陈辉阳
                [00:02.000] 编曲 : 陈辉阳
                [00:03.000] 制作人 : 陈辉阳
                [00:04.000] 混音师：张三
                [00:05.000] Producer : 李四
                [00:06.000] 男 :
                [00:07.000] 合 :
                [00:10.000] 真正的第一句
                [00:12.000] 真正的第二句
                """;
        List<LyricLine> lines = LrcParser.parse(lrc);
        assertThat(lines).extracting(LyricLine::text).containsExactly("真正的第一句", "真正的第二句");
        assertThat(lines.get(0).timeMs()).isEqualTo(10_000);
    }

    @Test
    @DisplayName("去掉歌词前的演唱者前缀（汪：摘一颗苹果 → 摘一颗苹果）")
    void stripsSpeakerPrefix() {
        String lrc = """
                [00:17.620]汪：摘一颗苹果
                [00:25.860]BY2：像夏天的可乐
                [00:35.600]伊西永藏+付小墨：让我们红尘作伴
                """;
        List<LyricLine> lines = LrcParser.parse(lrc);
        assertThat(lines).extracting(LyricLine::text)
                .containsExactly("摘一颗苹果", "像夏天的可乐", "让我们红尘作伴");
    }

    @Test
    @DisplayName("普通歌词里的冒号不会被误删")
    void keepsLyricTextWithColon() {
        List<LyricLine> lines = LrcParser.parse("[00:10.00]你说 爱是一道光：照亮了我\n[00:12.00]下一句");
        assertThat(lines).extracting(LyricLine::text)
                .containsExactly("你说 爱是一道光：照亮了我", "下一句");
    }

    @Test
    @DisplayName("跳过录制/工程师/编程/编辑/填词等信息行和 ISRC 编码行")
    void skipsMoreCreditLabelsAndIsrc() {
        String lrc = """
                [00:04.000] 录制：Lightroom Studio
                [00:05.000] 工程师 : Derrick Sepnio
                [00:06.000] 数字编辑：某某
                [00:07.000] 编曲编程：某某
                [00:08.000] 填词：某人
                [00:09.000] ISRC TW-A45-00-653-01
                [00:10.000] isrc: CN-A23-13-02848
                [00:15.360] 爱一个人或许要慷慨
                [00:20.280] 若只想要被爱
                """;
        List<LyricLine> lines = LrcParser.parse(lrc);
        assertThat(lines).extracting(LyricLine::text).containsExactly("爱一个人或许要慷慨", "若只想要被爱");
        assertThat(lines.get(0).timeMs()).isEqualTo(15_360);
    }
}
