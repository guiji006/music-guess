package com.guesssong;

import java.util.List;

import com.guesssong.game.AnswerKind;
import com.guesssong.game.Difficulty;
import com.guesssong.game.GameMode;
import com.guesssong.game.Gameplay;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GameModeTest {

    @Test
    @DisplayName("简易难度只用于猜歌名，作答类型是四选一，仍然按用时计分")
    void easyIsAChoiceVersionOfGuessName() {
        GameMode easy = new GameMode(Gameplay.GUESS_NAME, Difficulty.EASY);

        assertThat(easy.code()).isEqualTo("guess-name:easy");
        assertThat(easy.answerKind()).isEqualTo(AnswerKind.TITLE_CHOICE);
        assertThat(easy.fixedScore()).isFalse();
        assertThat(new GameMode(Gameplay.GUESS_NAME, Difficulty.NORMAL).answerKind())
                .isEqualTo(AnswerKind.TITLE);
        assertThat(new GameMode(Gameplay.GUESS_NAME, Difficulty.HARD).answerKind())
                .isEqualTo(AnswerKind.TITLE);
    }

    @Test
    @DisplayName("合法组合共九种：猜歌名三档难度，其余玩法两档")
    void shouldEnumerateOnlyLegalModes() {
        List<GameMode> all = GameMode.all();

        assertThat(all).hasSize(9).doesNotHaveDuplicates();
        assertThat(all).filteredOn(mode -> mode.difficulty() == Difficulty.EASY)
                .singleElement()
                .satisfies(mode -> assertThat(mode.gameplay()).isEqualTo(Gameplay.GUESS_NAME));
    }

    @Test
    @DisplayName("其他玩法搭配简易难度会被拒绝")
    void shouldRejectEasyForOtherGameplays() {
        for (Gameplay gameplay : new Gameplay[]{Gameplay.GUESS_SINGER, Gameplay.GUESS_ERA, Gameplay.GUESS_LYRIC}) {
            assertThatThrownBy(() -> GameMode.of(gameplay.code(), "easy"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("简易难度只适用于猜歌名");
        }
    }
}
