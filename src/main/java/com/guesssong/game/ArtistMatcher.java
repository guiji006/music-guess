package com.guesssong.game;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * 猜歌手判定：歌手的多个名字用 / 、 & , ， feat. ft. 分开，命中任意一个算对。
 */
@Component
public class ArtistMatcher {

    private static final Pattern SEPARATORS = Pattern.compile(
            "\\s*(?:/|、|&|,|，|\\bfeat\\.?(?=\\s|$)|\\bft\\.?(?=\\s|$))\\s*",
            Pattern.CASE_INSENSITIVE);

    private final TitleMatcher titleMatcher;

    public ArtistMatcher(TitleMatcher titleMatcher) {
        this.titleMatcher = titleMatcher;
    }

    public boolean matches(String guess, String artists) {
        String normalizedGuess = TitleMatcher.normalize(guess);
        if (normalizedGuess.isEmpty() || artists == null || artists.isBlank()) {
            return false;
        }
        for (String candidate : namesOf(artists)) {
            if (titleMatcher.matches(guess, candidate)) {
                return true;
            }
        }
        return false;
    }

    /** 把「伍佰 & China Blue」这类歌手字段拆成一个个可判定的名字。 */
    public static List<String> namesOf(String artists) {
        if (artists == null || artists.isBlank()) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        for (String candidate : SEPARATORS.split(artists)) {
            if (!candidate.isBlank()) {
                names.add(candidate.trim());
            }
        }
        return List.copyOf(names);
    }

    /** 两位歌手字段是否有任意一个共同名字，用于简易玩法优先选同歌手的干扰项。 */
    public boolean sharesArtist(String first, String second) {
        for (String left : namesOf(first)) {
            for (String right : namesOf(second)) {
                if (titleMatcher.matches(left, right)) {
                    return true;
                }
            }
        }
        return false;
    }
}
