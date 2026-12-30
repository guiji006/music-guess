package com.guesssong.game;

import com.guesssong.catalog.Song;

/**
 * 四个并列玩法。玩法只决定作答方式和可选题库，不包含难度。
 */
public enum Gameplay {

    GUESS_NAME("guess-name", AnswerKind.TITLE),
    GUESS_SINGER("guess-singer", AnswerKind.ARTIST),
    GUESS_ERA("guess-era", AnswerKind.ERA),
    GUESS_LYRIC("guess-lyric", AnswerKind.LYRIC);

    private final String code;
    private final AnswerKind answerKind;

    Gameplay(String code, AnswerKind answerKind) {
        this.code = code;
        this.answerKind = answerKind;
    }

    public String code() {
        return code;
    }

    public AnswerKind answerKind() {
        return answerKind;
    }

    /** 某首歌是否进这个玩法的题库（沿用原过滤规则）。 */
    public boolean accepts(Song song) {
        return switch (this) {
            case GUESS_SINGER -> song.artist() != null && !song.artist().isBlank();
            case GUESS_ERA -> song.eraCode() != null;
            case GUESS_LYRIC -> song.hasLyrics();
            case GUESS_NAME -> true;
        };
    }

    public static Gameplay fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("请选择玩法");
        }
        String normalized = code.trim();
        for (Gameplay gameplay : values()) {
            if (gameplay.code.equalsIgnoreCase(normalized)) {
                return gameplay;
            }
        }
        throw new IllegalArgumentException("不支持的玩法：" + code);
    }
}
