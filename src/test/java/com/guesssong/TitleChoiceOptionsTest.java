package com.guesssong;

import java.util.List;

import com.guesssong.catalog.Board;
import com.guesssong.catalog.MusicLibrary;
import com.guesssong.catalog.Song;
import com.guesssong.game.ArtistMatcher;
import com.guesssong.game.TitleChoiceOptions;
import com.guesssong.game.TitleMatcher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TitleChoiceOptionsTest {

    private final TitleMatcher titleMatcher = new TitleMatcher();
    private final TitleChoiceOptions options =
            new TitleChoiceOptions(new ArtistMatcher(titleMatcher), titleMatcher);

    @Test
    @DisplayName("同歌手其他歌名够三个时，三个干扰项全部来自同歌手（含合唱/组合别名）")
    void shouldPreferSameArtistTitles() {
        Song target = song("目标歌", "伍佰 & China Blue");
        MusicLibrary library = library(target,
                song("同歌手1", "伍佰"), song("同歌手2", "伍佰"),
                song("同歌手3", "伍佰"), song("同歌手4", "伍佰"),
                song("别歌手1", "别人"), song("别歌手2", "别人"));

        for (int round = 0; round < 30; round++) {
            List<String> picked = options.build(target, library);
            assertThat(picked).hasSize(4).doesNotHaveDuplicates().contains("目标歌");
            assertThat(picked).allMatch(title -> title.equals("目标歌") || title.startsWith("同歌手"));
        }
    }

    @Test
    @DisplayName("同歌手不足三个时保留同歌手项，其余从全曲库其他歌曲随机补足")
    void shouldFillWithOtherTitlesWhenSameArtistIsInsufficient() {
        Song target = song("目标歌", "甲");
        MusicLibrary library = library(target,
                song("同歌手1", "甲"),
                song("别歌手1", "乙"), song("别歌手2", "乙"), song("别歌手3", "乙"),
                song("别歌手4", "丙"));

        for (int round = 0; round < 30; round++) {
            List<String> picked = options.build(target, library);
            assertThat(picked).hasSize(4).doesNotHaveDuplicates()
                    .contains("目标歌", "同歌手1");
            assertThat(picked).allMatch(title -> title.equals("目标歌") || title.equals("同歌手1")
                    || title.startsWith("别歌手"));
        }
    }

    @Test
    @DisplayName("选项按歌名去重（忽略空格/大小写/全半角/简繁），正确答案只出现一次")
    void shouldDeduplicateTitlesAndExcludeTheAnswerAsDistractor() {
        Song target = song("晴天", "甲");
        MusicLibrary library = library(target,
                song("晴 天", "甲"), song("晴天", "乙"),
                song("七里香", "甲"), song("稻香", "甲"), song("夜曲", "甲"));

        for (int round = 0; round < 20; round++) {
            List<String> picked = options.build(target, library);
            assertThat(picked).containsExactlyInAnyOrder("晴天", "七里香", "稻香", "夜曲");
        }
    }

    @Test
    @DisplayName("全曲库不足四个不同歌名时无法生成四选一")
    void shouldRefuseWhenLibraryHasTooFewDistinctTitles() {
        Song target = song("晴天", "甲");
        MusicLibrary library = library(target, song("七里香", "甲"), song("稻香", "甲"));

        assertThat(options.hasEnoughTitles(library)).isFalse();
        assertThat(options.build(target, library)).isEmpty();
    }

    private Song song(String title, String artist) {
        return new Song("测试", "测试", title + ".mp3", title, artist, null, null,
                "/music/" + title + ".mp3", false);
    }

    private MusicLibrary library(Song... songs) {
        return new MusicLibrary(List.of(new Board("测试", "测试", List.of(songs))));
    }
}
