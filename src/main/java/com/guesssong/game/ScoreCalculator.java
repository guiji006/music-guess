package com.guesssong.game;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * 100 分总分制，不再有「继续听」扣分。
 * <ul>
 *   <li>单题满分 = 100 / 本局题数（内部高精度计算，不提前四舍五入；展示保留 2 位小数）</li>
 *   <li>普通难度：单题得分 = 单题满分 × 时间分 / 100；时间分规则见 {@link #score(boolean, long)}</li>
 *   <li>困难难度：答对 = 单题满分，否则 0；不看用时</li>
 *   <li>总分：原始得分高精度累加后四舍五入到整数</li>
 * </ul>
 */
public final class ScoreCalculator {

    public static final BigDecimal TOTAL_SCORE = new BigDecimal("100");
    private static final MathContext PRECISION = MathContext.DECIMAL128;
    private static final int MAX_SCORE = 100;
    private static final int FULL_SCORE_SECONDS = 3;

    private ScoreCalculator() {
    }

    /**
     * 时间分：答对时 ≤3 秒 100，之后每多 1 个整数秒扣 1 分，最低 0；答错 0。
     */
    public static int score(boolean correct, long elapsedMs) {
        if (!correct) {
            return 0;
        }
        long wholeSeconds = Math.max(0L, elapsedMs) / 1000L;
        long penalty = Math.max(0L, wholeSeconds - FULL_SCORE_SECONDS);
        return (int) Math.max(0L, MAX_SCORE - penalty);
    }

    /**
     * 单题满分：100 / 题数，内部保留高精度。
     */
    public static BigDecimal questionFull(int questionCount) {
        if (questionCount < 1) {
            throw new IllegalArgumentException("题数必须大于 0");
        }
        return TOTAL_SCORE.divide(BigDecimal.valueOf(questionCount), PRECISION);
    }

    /**
     * 普通难度单题最终得分：单题满分 × 时间分 / 100；答错 0。
     */
    public static BigDecimal finalScore(boolean correct, long elapsedMs, int questionCount) {
        if (!correct) {
            return BigDecimal.ZERO;
        }
        BigDecimal full = questionFull(questionCount);
        return full.multiply(BigDecimal.valueOf(score(true, elapsedMs)))
                .divide(TOTAL_SCORE, PRECISION);
    }

    /**
     * 困难难度固定分：答对得到单题满分，答错 0，不看用时。
     */
    public static BigDecimal fixedScore(boolean correct, int questionCount) {
        return correct ? questionFull(questionCount) : BigDecimal.ZERO;
    }

    /**
     * 总分累加后四舍五入到整数。
     */
    public static int roundedTotal(BigDecimal total) {
        BigDecimal safe = total == null ? BigDecimal.ZERO : total;
        return safe.setScale(0, RoundingMode.HALF_UP).intValue();
    }
}
