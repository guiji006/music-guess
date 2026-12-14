package com.guesssong.game;

import java.text.Normalizer;
import java.util.Locale;

import com.github.houbb.opencc4j.util.ZhConverterUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 文本归一化：忽略空格、大小写、全角/半角、简繁差异；歌名和歌手判定共用。
 */
@Component
public class TitleMatcher {

    private static final Logger log = LoggerFactory.getLogger(TitleMatcher.class);

    private volatile boolean openccAvailable = true;

    public boolean matches(String guess, String answer) {
        String guessText = normalize(guess);
        String answerText = normalize(answer);
        if (guessText.isEmpty() || answerText.isEmpty()) {
            return false;
        }
        if (guessText.equals(answerText)) {
            return true;
        }

        // 简繁差异：先转成简体再比一次；OpenCC 不可用时退回上面的精确比较
        String guessSimple = toSimple(guessText);
        String answerSimple = toSimple(answerText);
        return guessSimple.equals(answerSimple);
    }

    /**
     * 去空白 + 小写 + NFKC（全角字母数字/标点转半角）。
     */
    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKC);
        StringBuilder builder = new StringBuilder(normalized.length());
        normalized.codePoints()
                .filter(codePoint -> !Character.isWhitespace(codePoint) && !Character.isSpaceChar(codePoint))
                .forEach(builder::appendCodePoint);
        return builder.toString().toLowerCase(Locale.ROOT);
    }

    private String toSimple(String text) {
        if (!openccAvailable) {
            return text;
        }
        try {
            String converted = ZhConverterUtil.toSimple(text);
            return converted == null ? text : converted;
        } catch (RuntimeException e) {
            openccAvailable = false;
            log.warn("简繁转换不可用，将退化为精确匹配：{}", e.getMessage());
            return text;
        }
    }
}
