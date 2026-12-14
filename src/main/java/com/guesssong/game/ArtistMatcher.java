package com.guesssong.game;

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
        for (String candidate : SEPARATORS.split(artists)) {
            if (!candidate.isBlank() && titleMatcher.matches(guess, candidate)) {
                return true;
            }
        }
        return false;
    }
}
