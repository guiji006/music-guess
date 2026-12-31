package com.guesssong.game;

/**
 * 三档难度。
 * easy：简易，猜歌名四选一，按用时计分；
 * normal：普通计时计分；
 * hard：只播放前 10 秒并锁定，答对得单题满分。
 */
public enum Difficulty {

    EASY("easy", false),
    NORMAL("normal", false),
    HARD("hard", true);

    private final String code;
    private final boolean fixedScore;

    Difficulty(String code, boolean fixedScore) {
        this.code = code;
        this.fixedScore = fixedScore;
    }

    public String code() {
        return code;
    }

    /** 困难难度：答对得单题满分，不看用时。 */
    public boolean fixedScore() {
        return fixedScore;
    }

    public static Difficulty fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("请选择难度");
        }
        String normalized = code.trim();
        for (Difficulty difficulty : values()) {
            if (difficulty.code.equalsIgnoreCase(normalized)) {
                return difficulty;
            }
        }
        throw new IllegalArgumentException("不支持的难度：" + code);
    }
}
