package com.guesssong;

import java.math.BigDecimal;
import java.math.MathContext;

import com.guesssong.game.ScoreCalculator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ScoreCalculatorTest {

    @ParameterizedTest(name = "答对={0}, 用时={1}ms → 时间分 {2}")
    @CsvSource({
            "true,    0,     100",
            "true,    2999,  100",
            "true,    3000,  100",
            "true,    3900,  100",
            "true,    4000,  99",
            "true,    4900,  99",
            "true,    9900,  94",
            "true,    40000, 63",
            "true,    103000, 0",
            "true,    999999, 0",
            "false,   0,     0",
            "false,   1000,  0",
            "false,   4900,  0"
    })
    @DisplayName("时间分不变：≤3 秒满 100，之后每个整数秒扣 1 分，最低 0 分")
    void shouldScoreByWholeSeconds(boolean correct, long elapsedMs, int expected) {
        assertThat(ScoreCalculator.score(correct, elapsedMs)).isEqualTo(expected);
    }

    @Test
    @DisplayName("单题满分 = 100 / 题数，内部高精度")
    void shouldDivideHundredByQuestionCount() {
        assertThat(ScoreCalculator.questionFull(3))
                .isEqualByComparingTo(new BigDecimal("100").divide(new BigDecimal("3"), MathContext.DECIMAL128));
        assertThat(ScoreCalculator.questionFull(10)).isEqualByComparingTo("10");
    }

    @Test
    @DisplayName("普通难度：单题满分 × 时间分 / 100，没有继续听扣分")
    void shouldScoreByElapsedOnlyForNormal() {
        assertThat(ScoreCalculator.finalScore(true, 0, 5)).isEqualByComparingTo("20");
        assertThat(ScoreCalculator.finalScore(true, 1000, 5)).isEqualByComparingTo("20");
        assertThat(ScoreCalculator.finalScore(true, 4900, 5)).isEqualByComparingTo("19.8");
        assertThat(ScoreCalculator.finalScore(true, 20000, 5)).isEqualByComparingTo("16.6");
        assertThat(ScoreCalculator.finalScore(true, 103000, 5)).isEqualByComparingTo("0");
        assertThat(ScoreCalculator.finalScore(false, 1000, 5)).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("困难难度：答对得单题满分，答错 0，不看用时")
    void shouldUseFixedScoreForHard() {
        assertThat(ScoreCalculator.fixedScore(true, 5)).isEqualByComparingTo("20");
        assertThat(ScoreCalculator.fixedScore(false, 5)).isEqualByComparingTo("0");
        assertThat(ScoreCalculator.fixedScore(true, 3)).isEqualByComparingTo(
                new BigDecimal("100").divide(new BigDecimal("3"), MathContext.DECIMAL128));
    }

    @Test
    @DisplayName("任意题数全对（普通或困难）时，高精度累加后总分正好 100")
    void shouldTotalExactlyOneHundredForAnyQuestionCount() {
        for (int count = 1; count <= 161; count++) {
            BigDecimal normal = BigDecimal.ZERO;
            BigDecimal hard = BigDecimal.ZERO;
            for (int i = 0; i < count; i++) {
                normal = normal.add(ScoreCalculator.finalScore(true, 0, count));
                hard = hard.add(ScoreCalculator.fixedScore(true, count));
            }
            assertThat(ScoreCalculator.roundedTotal(normal)).as("普通题数=%s", count).isEqualTo(100);
            assertThat(ScoreCalculator.roundedTotal(hard)).as("困难题数=%s", count).isEqualTo(100);
        }
    }

    @Test
    @DisplayName("总分累加后再四舍五入到整数")
    void shouldRoundTotalAfterAccumulation() {
        assertThat(ScoreCalculator.roundedTotal(new BigDecimal("99.4"))).isEqualTo(99);
        assertThat(ScoreCalculator.roundedTotal(new BigDecimal("99.5"))).isEqualTo(100);
        assertThat(ScoreCalculator.roundedTotal(new BigDecimal("100.4"))).isEqualTo(100);
        assertThat(ScoreCalculator.roundedTotal(new BigDecimal("100.5"))).isEqualTo(101);
    }
}
