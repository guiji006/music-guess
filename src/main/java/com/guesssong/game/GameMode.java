package com.guesssong.game;

/**
 * 游戏模式：普通 / 只播前 N 秒。
 */
public enum GameMode {

    NORMAL("normal"),
    PREVIEW("preview15");

    private final String code;

    GameMode(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }

    public static GameMode fromCode(String code) {
        if (code == null || code.isBlank()) {
            return NORMAL;
        }
        for (GameMode mode : values()) {
            if (mode.code.equalsIgnoreCase(code.trim())) {
                return mode;
            }
        }
        throw new IllegalArgumentException("不支持的游戏模式：" + code);
    }
}
