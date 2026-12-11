package com.guesssong.game;

/**
 * 计分规则：
 * <ul>
 *     <li>答错或跳过 0 分</li>
 *     <li>答对：用时（毫秒）向下取整到整数秒，≤3 秒得 100 分</li>
 *     <li>超过 3 秒后每多 1 个整数秒扣 1 分，最低 0 分</li>
 * </ul>
 * 例：4.9 秒 → 整数秒 4 → 100 - (4-3) = 99 分。
 */
public final class ScoreCalculator {

    private static final int MAX_SCORE = 100;
    private static final int FULL_SCORE_SECONDS = 3;

    private ScoreCalculator() {
    }

    public static int score(boolean correct, long elapsedMs) {
        if (!correct) {
            return 0;
        }
        long wholeSeconds = Math.max(0L, elapsedMs) / 1000L;
        long penalty = Math.max(0L, wholeSeconds - FULL_SCORE_SECONDS);
        return (int) Math.max(0L, MAX_SCORE - penalty);
    }
}
