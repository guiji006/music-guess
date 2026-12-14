package com.guesssong.score;

/**
 * 某板块 + 某模式的历史最高分。
 *
 * @param score         得分
 * @param total         该局满分（题数 × 100）
 * @param questionCount 题数
 * @param mode          normal / preview10 / guess-singer / guess-era
 * @param achievedAt    达成时间（ISO-8601）
 */
public record HighScore(int score, int total, int questionCount, String mode, String achievedAt) {
}
