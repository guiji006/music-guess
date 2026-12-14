package com.guesssong.game;

/**
 * 计分规则：
 * <ul>
 *     <li>答错或跳过 0 分</li>
 *     <li>答对：用时（毫秒）向下取整到整数秒，≤3 秒得 100 分</li>
 *     <li>超过 3 秒后每多 1 个整数秒扣 1 分，最低 0 分</li>
 *     <li>本题点过「继续听」再扣 10 分，只扣一次，最低 0 分</li>
 * </ul>
 * 例：4.9 秒 → 整数秒 4 → 100 - (4-3) = 99 分。
 */
public final class ScoreCalculator {

    private static final int MAX_SCORE = 100;
    private static final int FULL_SCORE_SECONDS = 3;
    public static final int CONTINUE_PENALTY = 10;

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

    /**
     * 最终分：时间分 −（点过继续听 ? 10 : 0），最低 0；答错直接 0。
     */
    public static int finalScore(boolean correct, long elapsedMs, boolean usedContinue) {
        if (!correct) {
            return 0;
        }
        int timeScore = score(true, elapsedMs);
        return Math.max(0, timeScore - (usedContinue ? CONTINUE_PENALTY : 0));
    }

    public static int deduction(boolean correct, boolean usedContinue) {
        return correct && usedContinue ? CONTINUE_PENALTY : 0;
    }

    /**
     * 急速抢答固定分：答对 100，答错 0，不看用时。
     */
    public static int fixedScore(boolean correct) {
        return correct ? MAX_SCORE : 0;
    }
}
