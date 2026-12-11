package com.guesssong;

import com.guesssong.game.ScoreCalculator;
import org.junit.jupiter.api.DisplayName;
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
    @DisplayName("计分公式：≤3 秒满分，之后每个整数秒扣 1 分，最低 0 分")
    void shouldScoreByWholeSeconds(boolean correct, long elapsedMs, int expected) {
        assertThat(ScoreCalculator.score(correct, elapsedMs)).isEqualTo(expected);
    }
}
