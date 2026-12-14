package com.guesssong;

import com.guesssong.game.ArtistMatcher;
import com.guesssong.game.TitleMatcher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ArtistMatcherTest {

    private final ArtistMatcher matcher = new ArtistMatcher(new TitleMatcher());

    @Test
    @DisplayName("多歌手用 / 、 & , feat. ft. 分隔，命中任意一个算对")
    void shouldMatchAnyArtist() {
        String artists = "周杰伦/费玉清";
        assertThat(matcher.matches("费玉清", artists)).isTrue();
        assertThat(matcher.matches("周杰伦", artists)).isTrue();
        assertThat(matcher.matches("周杰伦", "费玉清 & 周杰伦")).isTrue();
        assertThat(matcher.matches("B", "A、B")).isTrue();
        assertThat(matcher.matches("B", "A, B")).isTrue();
        assertThat(matcher.matches("B", "A，B")).isTrue();
        assertThat(matcher.matches("B", "A feat. B")).isTrue();
        assertThat(matcher.matches("B", "A ft. B")).isTrue();
        assertThat(matcher.matches("Feather", "Feather")).isTrue();
    }

    @Test
    @DisplayName("歌手判定复用归一化：空格、大小写、简繁都忽略")
    void shouldNormalize() {
        assertThat(matcher.matches(" 周 杰 伦 ", "周杰伦")).isTrue();
        assertThat(matcher.matches("jay chou", "Jay Chou")).isTrue();
        assertThat(matcher.matches("費玉清", "费玉清")).isTrue();
    }

    @Test
    @DisplayName("不在名单里的歌手算错")
    void shouldRejectUnknown() {
        assertThat(matcher.matches("林俊杰", "周杰伦/费玉清")).isFalse();
        assertThat(matcher.matches("", "周杰伦")).isFalse();
        assertThat(matcher.matches("周杰伦", "")).isFalse();
        assertThat(matcher.matches(null, "周杰伦")).isFalse();
    }
}
