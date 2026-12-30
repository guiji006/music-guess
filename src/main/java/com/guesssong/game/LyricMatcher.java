package com.guesssong.game;

import java.text.Normalizer;
import java.util.Locale;

import org.springframework.stereotype.Component;

/**
 * 歌词判定：忽略标点、空白、大小写、全角/半角、简繁差异，
 * 允许玩家整句命中（相等）、较长句包含较短句、或只记错一两个字（编辑距离 ≤ 2）。
 */
@Component
public class LyricMatcher {

    /** 较长文本包含较短文本时，较短文本至少要这么长，避免「我」「你」这种单字命中。 */
    private static final int MIN_CONTAINED_LENGTH = 4;

    /** 编辑距离容错上限。 */
    private static final int MAX_EDIT_DISTANCE = 2;

    /** 编辑距离容错要求的最短长度（太短的字句按包含规则即可命中）。 */
    private static final int MIN_EDIT_LENGTH = 6;

    private final TitleMatcher titleMatcher;

    public LyricMatcher(TitleMatcher titleMatcher) {
        this.titleMatcher = titleMatcher;
    }

    public boolean matches(String guess, String answer) {
        String guessText = normalizeText(guess);
        String answerText = normalizeText(answer);
        if (guessText.isEmpty() || answerText.isEmpty()) {
            return false;
        }
        if (guessText.equals(answerText)) {
            return true;
        }
        // 简繁差异
        if (titleMatcher.toSimple(guessText).equals(titleMatcher.toSimple(answerText))) {
            return true;
        }
        // 包含：较长句包含较短句
        String longer = guessText.length() >= answerText.length() ? guessText : answerText;
        String shorter = guessText.length() >= answerText.length() ? answerText : guessText;
        if (shorter.length() >= MIN_CONTAINED_LENGTH && longer.contains(shorter)) {
            return true;
        }
        // 记错一两个字
        if (guessText.length() >= MIN_EDIT_LENGTH
                && answerText.length() >= MIN_EDIT_LENGTH
                && levenshtein(guessText, answerText) <= MAX_EDIT_DISTANCE) {
            return true;
        }
        return false;
    }

    /**
     * 歌词归一化：NFKC（全角转半角）+ 只保留字母数字 + 小写，去掉所有标点和空白。
     */
    public static String normalizeText(String text) {
        if (text == null) {
            return "";
        }
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKC);
        StringBuilder builder = new StringBuilder(normalized.length());
        normalized.codePoints()
                .filter(Character::isLetterOrDigit)
                .forEach(builder::appendCodePoint);
        return builder.toString().toLowerCase(Locale.ROOT);
    }

    static int levenshtein(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(
                        Math.min(current[j - 1] + 1, previous[j] + 1),
                        previous[j - 1] + cost);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }
}