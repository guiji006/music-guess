package com.guesssong;

import com.guesssong.game.TitleMatcher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TitleMatcherTest {

    private final TitleMatcher matcher = new TitleMatcher();

    @Test
    @DisplayName("完全相同算对")
    void shouldMatchExact() {
        assertThat(matcher.matches("七里香", "七里香")).isTrue();
    }

    @Test
    @DisplayName("忽略空格（包括首尾、中间、全角空格）")
    void shouldIgnoreSpaces() {
        assertThat(matcher.matches("  七 里 香 ", "七里香")).isTrue();
        assertThat(matcher.matches("Love   Story", "Love Story")).isTrue();
        assertThat(matcher.matches("爱\u3000情", "爱情")).isTrue();
    }

    @Test
    @DisplayName("忽略大小写和全角/半角")
    void shouldIgnoreCaseAndWidth() {
        assertThat(matcher.matches("love story", "Love Story")).isTrue();
        assertThat(matcher.matches("ＬＯＶＥ　ＳＴＯＲＹ", "love story")).isTrue();
    }

    @Test
    @DisplayName("忽略简繁差异")
    void shouldIgnoreTraditionalChinese() {
        assertThat(matcher.matches("愛情轉移", "爱情转移")).isTrue();
        assertThat(matcher.matches("爱情转移", "愛情轉移")).isTrue();
        assertThat(matcher.matches("後來", "后来")).isTrue();
    }

    @Test
    @DisplayName("多字/少字/空输入都算错")
    void shouldRejectDifferentTitles() {
        assertThat(matcher.matches("七里香Live", "七里香")).isFalse();
        assertThat(matcher.matches("七里", "七里香")).isFalse();
        assertThat(matcher.matches("", "七里香")).isFalse();
        assertThat(matcher.matches("   ", "七里香")).isFalse();
        assertThat(matcher.matches(null, "七里香")).isFalse();
    }

    @Test
    @DisplayName("歌手不参与判定：只比歌名")
    void shouldOnlyCompareTitle() {
        assertThat(matcher.matches("七里香", "七里香")).isTrue();
        assertThat(matcher.matches("周杰伦", "七里香")).isFalse();
    }
}
