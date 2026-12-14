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

        boolean newRecord = store.submit("周杰伦", "normal", 880, 1000, 10, Instant.parse("2026-01-01T00:00:00Z"));

        assertThat(newRecord).isTrue();
        Optional<HighScore> best = store.best("周杰伦", "normal");
        assertThat(best).isPresent();
        assertThat(best.orElseThrow().score()).isEqualTo(880);
        assertThat(best.orElseThrow().mode()).isEqualTo("normal");
        assertThat(tempDir.resolve("highscores.json")).exists();
    }

    @Test
    @DisplayName("重启后能读回最高分")
    void shouldReloadFromFile() {
        new HighScoreStore(properties, new ObjectMapper())
                .submit("周杰伦", "preview10", 700, 1000, 10, Instant.parse("2026-01-01T00:00:00Z"));

        HighScoreStore reloaded = new HighScoreStore(properties, new ObjectMapper());

        assertThat(reloaded.best("周杰伦", "preview10")).isPresent();
        assertThat(reloaded.best("周杰伦", "preview10").orElseThrow().score()).isEqualTo(700);
    }

    @Test
    @DisplayName("同一板块不同模式的最高分互不影响")
    void shouldKeepScoresPerMode() {
        HighScoreStore store = new HighScoreStore(properties, new ObjectMapper());
        store.submit("动漫歌曲", "normal", 900, 1000, 10, Instant.parse("2026-01-01T00:00:00Z"));
        store.submit("动漫歌曲", "guess-singer", 450, 500, 5, Instant.parse("2026-01-01T00:00:00Z"));

        assertThat(store.best("动漫歌曲", "normal").orElseThrow().score()).isEqualTo(900);
        assertThat(store.best("动漫歌曲", "guess-singer").orElseThrow().score()).isEqualTo(450);
    }

    @Test
    @DisplayName("分数没有超过历史最高时不算新纪录，文件内容不变")
    void shouldKeepHigherScore() {
        HighScoreStore store = new HighScoreStore(properties, new ObjectMapper());
        store.submit("动漫歌曲", "normal", 900, 1000, 10, Instant.parse("2026-01-01T00:00:00Z"));

        boolean newRecord = store.submit("动漫歌曲", "normal", 500, 500, 5, Instant.parse("2026-01-02T00:00:00Z"));

        assertThat(newRecord).isFalse();
        assertThat(store.best("动漫歌曲", "normal").orElseThrow().score()).isEqualTo(900);
    }

    @Test
    @DisplayName("旧版板块级最高分会迁移到「板块|模式」，preview15 并入 preview10")
    void shouldMigrateLegacyBoardScores() throws Exception {
        Path file = tempDir.resolve("highscores.json");
        Files.writeString(file, """
                {
                  "周杰伦" : {
                    "score" : 298,
                    "total" : 1000,
                    "questionCount" : 10,
                    "mode" : "preview15",
                    "achievedAt" : "2026-12-11T13:34:54Z"
                  }
                }
                """, StandardCharsets.UTF_8);

        HighScoreStore store = new HighScoreStore(properties, new ObjectMapper());

        assertThat(store.best("周杰伦", "preview10")).isPresent();
        assertThat(store.best("周杰伦", "preview10").orElseThrow().score()).isEqualTo(298);
        assertThat(store.best("周杰伦", "preview10").orElseThrow().mode()).isEqualTo("preview10");
        assertThat(store.best("周杰伦", "preview15")).isEmpty();
        assertThat(store.best("周杰伦", "normal")).isEmpty();
        assertThat(tempDir.resolve("highscores.json.bak")).exists();
        assertThat(Files.readString(file, StandardCharsets.UTF_8))
                .contains("周杰伦|preview10")
                .doesNotContain("preview15");
    }

    @Test
    @DisplayName("已经迁移过的旧 preview15 key 也会并入 preview10")
    void shouldMigrateKeyedPreview15() throws Exception {
        Path file = tempDir.resolve("highscores.json");
        Files.writeString(file, """
                {
                  "周杰伦|preview15" : {
                    "score" : 420,
                    "total" : 1000,
                    "questionCount" : 10,
                    "mode" : "preview15",
                    "achievedAt" : "2026-12-11T13:34:54Z"
                  }
                }
                """, StandardCharsets.UTF_8);

        HighScoreStore store = new HighScoreStore(properties, new ObjectMapper());

        assertThat(store.best("周杰伦", "preview10").orElseThrow().score()).isEqualTo(420);
        assertThat(store.best("周杰伦", "preview15")).isEmpty();
        assertThat(Files.readString(file, StandardCharsets.UTF_8)).contains("周杰伦|preview10");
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
