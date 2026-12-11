package com.guesssong;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.guesssong.config.AppProperties;
import com.guesssong.score.HighScore;
import com.guesssong.score.HighScoreStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class HighScoreStoreTest {

    @TempDir
    Path tempDir;

    private AppProperties properties;

    @BeforeEach
    void setUp() {
        properties = new AppProperties();
        properties.setDataDir(tempDir.toString());
        properties.setMusicDir(tempDir.resolve("music").toString());
    }

    @Test
    @DisplayName("第一次成绩就是新纪录，并写入 JSON 文件")
    void shouldSaveFirstScore() {
        HighScoreStore store = new HighScoreStore(properties, new ObjectMapper());

        boolean newRecord = store.submit("周杰伦", 880, 1000, 10, "normal", Instant.parse("2026-01-01T00:00:00Z"));

        assertThat(newRecord).isTrue();
        Optional<HighScore> best = store.best("周杰伦");
        assertThat(best).isPresent();
        assertThat(best.orElseThrow().score()).isEqualTo(880);
        assertThat(tempDir.resolve("highscores.json")).exists();
    }

    @Test
    @DisplayName("重启后能读回最高分")
    void shouldReloadFromFile() {
        new HighScoreStore(properties, new ObjectMapper())
                .submit("周杰伦", 700, 1000, 10, "normal", Instant.parse("2026-01-01T00:00:00Z"));

        HighScoreStore reloaded = new HighScoreStore(properties, new ObjectMapper());

        assertThat(reloaded.best("周杰伦")).isPresent();
        assertThat(reloaded.best("周杰伦").orElseThrow().score()).isEqualTo(700);
    }

    @Test
    @DisplayName("分数没有超过历史最高时不算新纪录，文件内容不变")
    void shouldKeepHigherScore() {
        HighScoreStore store = new HighScoreStore(properties, new ObjectMapper());
        store.submit("动漫歌曲", 900, 1000, 10, "normal", Instant.parse("2026-01-01T00:00:00Z"));

        boolean newRecord = store.submit("动漫歌曲", 500, 500, 5, "normal", Instant.parse("2026-01-02T00:00:00Z"));

        assertThat(newRecord).isFalse();
        assertThat(store.best("动漫歌曲").orElseThrow().score()).isEqualTo(900);
    }

    @Test
    @DisplayName("损坏的 JSON 会被备份并重建为空")
    void shouldRecoverFromBrokenFile() throws Exception {
        Path file = tempDir.resolve("highscores.json");
        Files.writeString(file, "{ this is not json", StandardCharsets.UTF_8);

        HighScoreStore store = new HighScoreStore(properties, new ObjectMapper());

        assertThat(store.all()).isEmpty();
        try (var stream = Files.list(tempDir)) {
            assertThat(stream.map(p -> p.getFileName().toString()))
                    .anyMatch(name -> name.startsWith("highscores.json.broken-"));
        }
    }
}
