package com.guesssong.score;

/**
 * 某板块的历史最高分。
 *
 * @param score         得分
 * @param total         该局满分（题数 × 100）
 * @param questionCount 题数
 * @param mode          normal / preview15
 * @param achievedAt    达成时间（ISO-8601）
 */
public record HighScore(int score, int total, int questionCount, String mode, String achievedAt) {
}
