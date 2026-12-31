package com.guesssong;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.stream.Stream;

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

    private HighScoreStore newStore() {
        return new HighScoreStore(properties, new ObjectMapper());
    }

    private Path file() {
        return tempDir.resolve("highscores.json");
    }

    private boolean hasMigrationBackup() throws Exception {
        try (Stream<Path> stream = Files.list(tempDir)) {
            return stream.map(p -> p.getFileName().toString())
                    .anyMatch(name -> name.startsWith("highscores.json.bak-"));
        }
    }

    @Test
    @DisplayName("新纪录按板块 + 玩法 + 难度分别保存，并写入新字段")
    void shouldSaveFirstScoreWithGameplayAndDifficulty() throws Exception {
        HighScoreStore store = newStore();

        boolean newRecord = store.submit("周杰伦", "guess-name", "hard", 88, 10, Instant.parse("2026-01-01T00:00:00Z"));

        assertThat(newRecord).isTrue();
        HighScore best = store.best("周杰伦", "guess-name", "hard").orElseThrow();
        assertThat(best.score()).isEqualTo(88);
        assertThat(best.total()).isEqualTo(100);
        assertThat(best.gameplay()).isEqualTo("guess-name");
        assertThat(best.difficulty()).isEqualTo("hard");
        String json = Files.readString(file(), StandardCharsets.UTF_8);
        assertThat(json).contains("周杰伦|guess-name|hard").contains("\"gameplay\" : \"guess-name\"")
                .contains("\"difficulty\" : \"hard\"").doesNotContain("\"mode\"");
    }

    @Test
    @DisplayName("重启后能读回最高分，且不会重复迁移")
    void shouldReloadFromFile() throws Exception {
        newStore().submit("周杰伦", "guess-name", "hard", 70, 10, Instant.parse("2026-01-01T00:00:00Z"));

        HighScoreStore reloaded = newStore();

        assertThat(reloaded.best("周杰伦", "guess-name", "hard").orElseThrow().score()).isEqualTo(70);
        assertThat(hasMigrationBackup()).isFalse();
    }

    @Test
    @DisplayName("同一板块不同玩法/难度的最高分互不影响")
    void shouldKeepScoresPerGameplayAndDifficulty() {
        HighScoreStore store = newStore();
        store.submit("动漫歌曲", "guess-name", "normal", 90, 10, Instant.parse("2026-01-01T00:00:00Z"));
        store.submit("动漫歌曲", "guess-name", "hard", 70, 10, Instant.parse("2026-01-01T00:00:00Z"));
        store.submit("动漫歌曲", "guess-singer", "normal", 45, 5, Instant.parse("2026-01-01T00:00:00Z"));
        store.submit("动漫歌曲", "guess-singer", "hard", 50, 5, Instant.parse("2026-01-01T00:00:00Z"));

        assertThat(store.best("动漫歌曲", "guess-name", "normal").orElseThrow().score()).isEqualTo(90);
        assertThat(store.best("动漫歌曲", "guess-name", "hard").orElseThrow().score()).isEqualTo(70);
        assertThat(store.best("动漫歌曲", "guess-singer", "normal").orElseThrow().score()).isEqualTo(45);
        assertThat(store.best("动漫歌曲", "guess-singer", "hard").orElseThrow().score()).isEqualTo(50);
    }

    @Test
    @DisplayName("分数没有超过历史最高时不算新纪录")
    void shouldKeepHigherScore() {
        HighScoreStore store = newStore();
        store.submit("动漫歌曲", "guess-name", "normal", 90, 10, Instant.parse("2026-01-01T00:00:00Z"));

        boolean newRecord = store.submit("动漫歌曲", "guess-name", "normal", 50, 5, Instant.parse("2026-01-02T00:00:00Z"));

        assertThat(newRecord).isFalse();
        assertThat(store.best("动漫歌曲", "guess-name", "normal").orElseThrow().score()).isEqualTo(90);
    }

    @Test
    @DisplayName("旧版板块级 preview15 会迁移为猜歌名+困难，并换算到 100 分制")
    void shouldMigrateLegacyBoardPreview15() throws Exception {
        Files.writeString(file(), """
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

        HighScoreStore store = newStore();

        HighScore best = store.best("周杰伦", "guess-name", "hard").orElseThrow();
        assertThat(best.score()).isEqualTo(30);
        assertThat(best.total()).isEqualTo(100);
        assertThat(best.gameplay()).isEqualTo("guess-name");
        assertThat(best.difficulty()).isEqualTo("hard");
        assertThat(store.best("周杰伦", "guess-name", "normal")).isEmpty();
        assertThat(hasMigrationBackup()).isTrue();
        assertThat(Files.readString(file(), StandardCharsets.UTF_8))
                .contains("周杰伦|guess-name|hard").doesNotContain("preview15");
    }

    @Test
    @DisplayName("旧版 100 分制各 mode 只改 key，不再次换算分数")
    void shouldRemapExistingHundredPointScoresWithoutRescaling() throws Exception {
        Files.writeString(file(), """
                {
                  "华语经典|normal" : {"score":69,"total":100,"questionCount":20,"mode":"normal","achievedAt":"2026-12-24T12:59:22Z"},
                  "华语经典|preview10" : {"score":40,"total":100,"questionCount":5,"mode":"preview10","achievedAt":"2026-12-24T13:02:07Z"},
                  "华语经典|guess-singer" : {"score":70,"total":100,"questionCount":20,"mode":"guess-singer","achievedAt":"2026-12-24T12:47:52Z"},
                  "华语经典|guess-era" : {"score":36,"total":100,"questionCount":20,"mode":"guess-era","achievedAt":"2026-12-24T12:36:55Z"},
                  "周杰伦|preview10" : {"score":30,"total":100,"questionCount":10,"mode":"preview10","achievedAt":"2026-12-11T13:34:54Z"},
                  "抖音热歌|normal" : {"score":33,"total":100,"questionCount":10,"mode":"normal","achievedAt":"2026-12-17T13:39:20Z"}
                }
                """, StandardCharsets.UTF_8);

        HighScoreStore store = newStore();

        assertThat(store.best("华语经典", "guess-name", "normal").orElseThrow().score()).isEqualTo(69);
        assertThat(store.best("华语经典", "guess-name", "hard").orElseThrow().score()).isEqualTo(40);
        assertThat(store.best("华语经典", "guess-singer", "normal").orElseThrow().score()).isEqualTo(70);
        assertThat(store.best("华语经典", "guess-era", "normal").orElseThrow().score()).isEqualTo(36);
        assertThat(store.best("周杰伦", "guess-name", "hard").orElseThrow().score()).isEqualTo(30);
        assertThat(store.best("抖音热歌", "guess-name", "normal").orElseThrow().score()).isEqualTo(33);
        assertThat(store.best("华语经典", "guess-name", "hard").orElseThrow().total()).isEqualTo(100);
        assertThat(hasMigrationBackup()).isTrue();
        String json = Files.readString(file(), StandardCharsets.UTF_8);
        assertThat(json).contains("华语经典|guess-name|normal").contains("华语经典|guess-name|hard")
                .contains("华语经典|guess-singer|normal").contains("华语经典|guess-era|normal")
                .doesNotContain("preview10").doesNotContain("|normal|");
    }

    @Test
    @DisplayName("旧版 key 和扁平 key 合并到同一新 key 时取较高分")
    void shouldMergeConflictsByHigherScore() throws Exception {
        Files.writeString(file(), """
                {
                  "周杰伦" : {"score":80,"total":100,"questionCount":10,"mode":"normal","achievedAt":"2026-12-11T13:34:54Z"},
                  "周杰伦|normal" : {"score":70,"total":100,"questionCount":5,"mode":"normal","achievedAt":"2026-12-12T13:34:54Z"}
                }
                """, StandardCharsets.UTF_8);

        HighScoreStore store = newStore();

        assertThat(store.best("周杰伦", "guess-name", "normal").orElseThrow().score()).isEqualTo(80);
    }

    @Test
    @DisplayName("更早的旧满分记录先换算成 100 分制，再改成新 key")
    void shouldConvertLegacyTotalsBeforeRemapping() throws Exception {
        Files.writeString(file(), """
                {
                  "华语经典|normal" : {"score":90,"total":500,"questionCount":5,"mode":"normal","achievedAt":"2026-12-11T13:34:54Z"},
                  "周杰伦|normal" : {"score":1378,"total":2000,"questionCount":20,"mode":"normal","achievedAt":"2026-12-11T13:34:54Z"},
                  "周杰伦|preview10" : {"score":298,"total":1000,"questionCount":10,"mode":"preview10","achievedAt":"2026-12-11T13:34:54Z"}
                }
                """, StandardCharsets.UTF_8);

        HighScoreStore store = newStore();

        assertThat(store.best("华语经典", "guess-name", "normal").orElseThrow().score()).isEqualTo(18);
        assertThat(store.best("周杰伦", "guess-name", "normal").orElseThrow().score()).isEqualTo(69);
        assertThat(store.best("周杰伦", "guess-name", "hard").orElseThrow().score()).isEqualTo(30);
        assertThat(Files.readString(file(), StandardCharsets.UTF_8))
                .contains("\"total\" : 100").doesNotContain("\"total\" : 1000")
                .doesNotContain("\"total\" : 2000").doesNotContain("\"mode\"");
    }

    @Test
    @DisplayName("损坏的 JSON 会被备份并重建为空")
    void shouldRecoverFromBrokenFile() throws Exception {
        Files.writeString(file(), "{ this is not json", StandardCharsets.UTF_8);

        HighScoreStore store = newStore();

        assertThat(store.all()).isEmpty();
        try (Stream<Path> stream = Files.list(tempDir)) {
            assertThat(stream.map(p -> p.getFileName().toString()))
                    .anyMatch(name -> name.startsWith("highscores.json.broken-"));
        }
    }

    @Test
    @DisplayName("重启后仍保留接歌词最高分，简易难度的成绩独立保存")
    void shouldReloadLyricAndEasyScores() throws Exception {
        HighScoreStore store = newStore();
        assertThat(store.submit("华语经典", "guess-lyric", "normal", 66, 10,
                Instant.parse("2026-01-01T00:00:00Z"))).isTrue();
        assertThat(store.submit("华语经典", "guess-name", "easy", 88, 10,
                Instant.parse("2026-01-01T00:00:00Z"))).isTrue();

        HighScoreStore reloaded = newStore();

        assertThat(reloaded.best("华语经典", "guess-lyric", "normal").orElseThrow().score()).isEqualTo(66);
        assertThat(reloaded.best("华语经典", "guess-name", "easy").orElseThrow().score()).isEqualTo(88);
        assertThat(reloaded.best("华语经典", "guess-name", "normal")).isEmpty();
        assertThat(hasMigrationBackup()).isFalse();
        assertThat(Files.readString(file(), StandardCharsets.UTF_8))
                .contains("华语经典|guess-lyric|normal").contains("华语经典|guess-name|easy");
    }
}
