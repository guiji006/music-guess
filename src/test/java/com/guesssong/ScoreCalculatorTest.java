package com.guesssong;

import com.guesssong.game.ScoreCalculator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ScoreCalculatorTest {

    @ParameterizedTest(name = "答对={0}, 用时={1}ms → {2} 分")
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
    @DisplayName("时间分：≤3 秒满分，之后每个整数秒扣 1 分，最低 0 分")
    void shouldScoreByWholeSeconds(boolean correct, long elapsedMs, int expected) {
        assertThat(ScoreCalculator.score(correct, elapsedMs)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "答对={0}, 用时={1}ms, 继续听={2} → {3} 分")
    @CsvSource({
            "true,    1000,  false, 100",
            "true,    1000,  true,  90",
            "true,    4900,  true,  89",
            "true,    20000, true,  73",
            "true,    103000, true, 0",
            "true,    500,   true,  90",
            "false,   1000,  true,  0",
            "false,   1000,  false, 0"
    })
    @DisplayName("继续听只扣一次 10 分，且只在答对时扣")
    void shouldApplyContinuePenalty(boolean correct, long elapsedMs, boolean usedContinue, int expected) {
        assertThat(ScoreCalculator.finalScore(correct, elapsedMs, usedContinue)).isEqualTo(expected);
        assertThat(ScoreCalculator.deduction(correct, usedContinue))
                .isEqualTo(correct && usedContinue ? 10 : 0);
    }

    @Test
    @DisplayName("急速抢答固定分：答对 100，答错 0")
    void shouldUseFixedScoreForPreview10() {
        assertThat(ScoreCalculator.fixedScore(true)).isEqualTo(100);
        assertThat(ScoreCalculator.fixedScore(false)).isEqualTo(0);
    }
}
