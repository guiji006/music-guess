package com.guesssong;

import com.guesssong.game.LyricMatcher;
import com.guesssong.game.TitleMatcher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LyricMatcherTest {

    private final LyricMatcher matcher = new LyricMatcher(new TitleMatcher());

    @Test
    @DisplayName("完全一致命中")
    void exactMatch() {
        assertThat(matcher.matches("我爱你有几分", "我爱你有几分")).isTrue();
    }

    @Test
    @DisplayName("忽略标点、空白、大小写（全角半角）")
    void ignoresPunctuationAndSpace() {
        assertThat(matcher.matches(" 你问 我，爱你有多深。", "你问我爱你有多深")).isTrue();
        assertThat(matcher.matches("My Heart Will Go On", "my heart will go on")).isTrue();
    }

    @Test
    @DisplayName("简繁差异命中（OpenCC 可用时）")
    void simplifiedTraditional() {
        String traditional = "讓愛傳出去";
        String simplified = "让爱传出去";
        assertThat(matcher.matches(traditional, simplified)).isTrue();
        assertThat(matcher.matches(simplified, traditional)).isTrue();
    }

    @Test
    @DisplayName("较长句包含较短句且较短句够长时命中")
    void containment() {
        assertThat(matcher.matches("你问我爱你有多深月亮代表我的心", "月亮代表我的心")).isTrue();
        assertThat(matcher.matches("我爱你有几分", "你问我爱你有多深我爱你有几分")).isTrue();
    }

    @Test
    @DisplayName("记错一两个字（编辑距离容错）命中")
    void smallEditDistance() {
        assertThat(matcher.matches("你问我爱你有几深", "你问我爱你有多深")).isTrue();
        assertThat(matcher.matches("我爱你有几深", "我爱你有几分")).isTrue();
    }

    @Test
    @DisplayName("完全不相关不命中")
    void unrelatedRejected() {
        assertThat(matcher.matches("今天天气不错", "你问我爱你有多深")).isFalse();
        assertThat(matcher.matches("", "你问我爱你有多深")).isFalse();
        assertThat(matcher.matches("你", "你问我爱你有多深")).isFalse();
    }
}