package com.guesssong.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import com.guesssong.catalog.Board;
import com.guesssong.catalog.MusicLibrary;
import com.guesssong.catalog.Song;
import org.springframework.stereotype.Component;

/**
 * 简易猜歌名的四选一选项生成器。
 * 优先放同歌手的其他歌曲，不足三个时从全曲库的其他歌曲里随机补足；
 * 所有选项按歌名（忽略空格、大小写、全半角、简繁）去重，并包含正确答案。
 */
@Component
public class TitleChoiceOptions {

    public static final int CHOICE_COUNT = 4;

    private final ArtistMatcher artistMatcher;
    private final TitleMatcher titleMatcher;

    public TitleChoiceOptions(ArtistMatcher artistMatcher, TitleMatcher titleMatcher) {
        this.artistMatcher = artistMatcher;
        this.titleMatcher = titleMatcher;
    }

    public List<String> build(Song target, MusicLibrary library) {
        return build(target, library, ThreadLocalRandom.current());
    }

    /** 测试可注入固定种子；正常对局用 ThreadLocalRandom。 */
    List<String> build(Song target, MusicLibrary library, Random random) {
        String answerKey = canonical(target.title());
        if (answerKey.isEmpty()) {
            return List.of();
        }

        Map<String, Option> candidates = new LinkedHashMap<>();
        for (Board board : library.boards()) {
            for (Song song : board.songs()) {
                String key = canonical(song.title());
                if (key.isEmpty() || key.equals(answerKey)) {
                    continue;
                }
                boolean sameArtist = artistMatcher.sharesArtist(target.artist(), song.artist());
                Option existing = candidates.get(key);
                if (existing == null || (sameArtist && !existing.sameArtist())) {
                    candidates.put(key, new Option(song.title(), sameArtist));
                }
            }
        }

        List<String> sameArtistTitles = new ArrayList<>();
        List<String> otherTitles = new ArrayList<>();
        for (Option option : candidates.values()) {
            (option.sameArtist() ? sameArtistTitles : otherTitles).add(option.title());
        }
        Collections.shuffle(sameArtistTitles, random);
        Collections.shuffle(otherTitles, random);

        List<String> options = new ArrayList<>(CHOICE_COUNT);
        options.add(target.title());
        for (String title : sameArtistTitles) {
            if (options.size() >= CHOICE_COUNT) {
                break;
            }
            options.add(title);
        }
        for (String title : otherTitles) {
            if (options.size() >= CHOICE_COUNT) {
                break;
            }
            options.add(title);
        }
        if (options.size() < CHOICE_COUNT) {
            return List.of();
        }
        Collections.shuffle(options, random);
        return List.copyOf(options);
    }

    /** 全曲库至少要有 4 个不同歌名，才能给任意一首歌凑齐 3 个干扰项。 */
    public boolean hasEnoughTitles(MusicLibrary library) {
        Set<String> seen = new HashSet<>();
        for (Board board : library.boards()) {
            for (Song song : board.songs()) {
                String key = canonical(song.title());
                if (!key.isEmpty()) {
                    seen.add(key);
                }
            }
        }
        return seen.size() >= CHOICE_COUNT;
    }

    private String canonical(String title) {
        return titleMatcher.toSimple(TitleMatcher.normalize(title));
    }

    private record Option(String title, boolean sameArtist) {
    }
}
