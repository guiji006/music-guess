package com.guesssong.game;

import java.util.List;

import com.guesssong.catalog.Song;

/**
 * 四种模式。answerKind 决定题目怎么作答，previewSeconds 只对急速抢答生效。
 */
public enum GameMode {

    NORMAL("normal", AnswerKind.TITLE, false),
    PREVIEW10("preview10", AnswerKind.TITLE, true),
    GUESS_SINGER("guess-singer", AnswerKind.ARTIST, false),
    GUESS_ERA("guess-era", AnswerKind.ERA, false);

    private final String code;
    private final AnswerKind answerKind;
    private final boolean preview;

    GameMode(String code, AnswerKind answerKind, boolean preview) {
        this.code = code;
        this.answerKind = answerKind;
        this.preview = preview;
    }

    public String code() {
        return code;
    }

    public AnswerKind answerKind() {
        return answerKind;
    }

    public boolean preview() {
        return preview;
    }

    /** 急速抢答：答对固定 100 分，答错/跳过 0 分，不看用时。 */
    public boolean fixedScore() {
        return this == PREVIEW10;
    }

    /** 急速抢答不允许继续听，避免和固定分冲突。 */
    public boolean allowsContinue() {
        return this != PREVIEW10;
    }

    /** 某首歌是否进这个模式的题库。 */
    public boolean accepts(Song song) {
        return switch (this) {
            case GUESS_SINGER -> song.artist() != null && !song.artist().isBlank();
            case GUESS_ERA -> song.eraCode() != null;
            default -> true;
        };
    }

    public static GameMode fromCode(String code) {
        if (code == null || code.isBlank()) {
            return NORMAL;
        }
        String normalized = code.trim();
        // 旧版 15 秒模式的兼容别名
        if ("preview15".equalsIgnoreCase(normalized)) {
            return PREVIEW10;
        }
        for (GameMode mode : values()) {
            if (mode.code.equalsIgnoreCase(normalized)) {
                return mode;
            }
        }
        throw new IllegalArgumentException("不支持的游戏模式：" + code);
    }

    public static List<GameMode> all() {
        return List.of(values());
    }
}
