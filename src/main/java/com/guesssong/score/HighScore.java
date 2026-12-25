package com.guesssong.score;

/**
 * 某板块 + 某玩法 + 某难度的历史最高分。
 *
 * @param score         得分（0-100 整数，100 分总分制）
 * @param total         该局满分（固定 100）
 * @param questionCount 题数
 * @param gameplay      guess-name / guess-singer / guess-era
 * @param difficulty    normal / hard
 * @param achievedAt    达成时间（ISO-8601）
 */
public record HighScore(int score, int total, int questionCount,
                        String gameplay, String difficulty, String achievedAt) {
}
