package com.guesssong.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.guesssong.catalog.Song;

/**
 * 组合值对象：玩法 × 难度。
 * 玩法决定作答方式（歌名 / 歌手 / 年代 / 歌词），难度决定是否限时 10 秒和如何计分。
 * 简易难度是猜歌名的四选一版本，只能和猜歌名组合。
 * 旧的四个并列 mode（normal / preview10 / guess-singer / guess-era）仅作为旧请求的迁移别名。
 */
public record GameMode(Gameplay gameplay, Difficulty difficulty) {

    public GameMode {
        Objects.requireNonNull(gameplay, "gameplay");
        Objects.requireNonNull(difficulty, "difficulty");
        if (difficulty == Difficulty.EASY && gameplay != Gameplay.GUESS_NAME) {
            throw new IllegalArgumentException("简易难度只适用于猜歌名");
        }
    }

    /** 进 API 的复合码：例如 guess-name:normal、guess-singer:hard。 */
    public String code() {
        return gameplay.code() + ":" + difficulty.code();
    }

    public AnswerKind answerKind() {
        return difficulty == Difficulty.EASY ? AnswerKind.TITLE_CHOICE : gameplay.answerKind();
    }

    public boolean accepts(Song song) {
        return gameplay.accepts(song);
    }

    public boolean fixedScore() {
        return difficulty.fixedScore();
    }

    public static List<GameMode> all() {
        List<GameMode> modes = new ArrayList<>();
        for (Gameplay gameplay : Gameplay.values()) {
            for (Difficulty difficulty : Difficulty.values()) {
                if (difficulty == Difficulty.EASY && gameplay != Gameplay.GUESS_NAME) {
                    continue;
                }
                modes.add(new GameMode(gameplay, difficulty));
            }
        }
        return List.copyOf(modes);
    }

    /** 旧请求/旧 API 的兼容别名映射。 */
    public static GameMode fromLegacyCode(String legacyMode) {
        String normalized = legacyMode == null ? "" : legacyMode.trim().toLowerCase();
        return switch (normalized) {
            case "", "normal" -> new GameMode(Gameplay.GUESS_NAME, Difficulty.NORMAL);
            case "preview10", "preview15" -> new GameMode(Gameplay.GUESS_NAME, Difficulty.HARD);
            case "guess-singer" -> new GameMode(Gameplay.GUESS_SINGER, Difficulty.NORMAL);
            case "guess-era" -> new GameMode(Gameplay.GUESS_ERA, Difficulty.NORMAL);
            default -> throw new IllegalArgumentException("不支持的游戏模式：" + legacyMode);
        };
    }

    public static GameMode of(String gameplay, String difficulty) {
        return new GameMode(Gameplay.fromCode(gameplay), Difficulty.fromCode(difficulty));
    }
}
