package com.guesssong;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.guesssong.game.ScoreCalculator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.UriUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GameApiIntegrationTest {

    private static Path root;
    private static Path musicDir;

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper mapper = new ObjectMapper();

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        try {
            root = Files.createTempDirectory("music-guess-it-");
            musicDir = Files.createDirectories(root.resolve("music"));

            Path board = Files.createDirectories(musicDir.resolve("测试板块"));
            for (int i = 1; i <= 6; i++) {
                Files.writeString(board.resolve("测试歌" + i + " - 测试歌手 - 2010.mp3"), "fake-audio-" + i);
            }
            // 前四首歌带歌词（第二、三句重复出现 -> 副歌候选）
            for (int i = 1; i <= 4; i++) {
                Files.writeString(board.resolve("测试歌" + i + " - 测试歌手 - 2010.lrc"),
                        "[00:05.00]第一句歌词" + i + "\n"
                                + "[00:07.00]第二句歌词" + i + "\n"
                                + "[00:09.00]第三句歌词" + i + "\n"
                                + "[00:11.00]第四句歌词" + i + "\n"
                                + "[01:05.00]第一句歌词" + i + "\n"
                                + "[01:07.00]第二句歌词" + i + "\n"
                                + "[01:09.00]第三句歌词" + i + "\n"
                                + "[01:11.00]第四句歌词" + i + "\n");
            }
            Path small = Files.createDirectories(musicDir.resolve("少歌板块"));
            Files.writeString(small.resolve("唯一 - 歌手.mp3"), "x");
            Files.writeString(small.resolve("第二首 - 歌手.mp3"), "x");
            // 以歌手命名的专题板块：板块名和歌曲的歌手字段相同
            Path artistBoard = Files.createDirectories(musicDir.resolve("测试歌手"));
            Files.writeString(artistBoard.resolve("同名歌 - 测试歌手 - 2010.mp3"), "fake-audio-artist");
        } catch (IOException e) {
            throw new IllegalStateException("准备测试题库失败", e);
        }

        registry.add("app.music-dir", () -> musicDir.toString());
        registry.add("app.data-dir", () -> root.resolve("data").toString());
    }

    @Test
    @DisplayName("板块列表：歌曲数、歌手数、年代数，不泄露歌名")
    void shouldListBoards() throws Exception {
        mockMvc.perform(get("/api/boards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", hasItems("测试板块", "少歌板块")))
                .andExpect(jsonPath("$[?(@.name=='测试板块')].count").value(6))
                .andExpect(jsonPath("$[?(@.name=='测试板块')].singerCount").value(6))
                .andExpect(jsonPath("$[?(@.name=='测试板块')].eraCount").value(6))
                .andExpect(jsonPath("$[?(@.name=='测试板块')].lyricCount").value(4))
                .andExpect(jsonPath("$[?(@.name=='测试板块')].namedAfterArtist").value(false))
                .andExpect(jsonPath("$[?(@.name=='少歌板块')].eraCount").value(0))
                .andExpect(jsonPath("$[?(@.name=='少歌板块')].lyricCount").value(0))
                .andExpect(jsonPath("$[?(@.name=='少歌板块')].namedAfterArtist").value(false))
                .andExpect(jsonPath("$[?(@.name=='测试歌手')].namedAfterArtist").value(true))
                .andExpect(jsonPath("$[0].songs").doesNotExist());
    }

    @Test
    @DisplayName("九种合法的玩法×难度都能开局：猜歌名有简易/普通/困难，其他玩法只有普通/困难")
    void shouldStartAllGameplayDifficultyCombinations() throws Exception {
        for (String gameplay : new String[]{"guess-name", "guess-singer", "guess-era", "guess-lyric"}) {
            String[] difficulties = "guess-name".equals(gameplay)
                    ? new String[]{"easy", "normal", "hard"}
                    : new String[]{"normal", "hard"};
            for (String difficulty : difficulties) {
                JsonNode start = readJson(mockMvc.perform(post("/api/games")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"boardId\":\"测试板块\",\"count\":2,\"gameplay\":\"" + gameplay
                                        + "\",\"difficulty\":\"" + difficulty + "\"}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.gameplay").value(gameplay))
                        .andExpect(jsonPath("$.difficulty").value(difficulty))
                        .andExpect(jsonPath("$.modeCode").value(gameplay + ":" + difficulty))
                        .andExpect(jsonPath("$.limitSeconds").value("hard".equals(difficulty) ? 10 : 0))
                        .andExpect(jsonPath("$.questionCount").value(2))
                        .andReturn());
                String expectedKind = "guess-name".equals(gameplay) && "easy".equals(difficulty)
                        ? "title-choice"
                        : switch (gameplay) {
                            case "guess-singer" -> "artist";
                            case "guess-era" -> "era";
                            case "guess-lyric" -> "lyric";
                            default -> "title";
                        };
                assertThat(start.get("answerKind").asText()).isEqualTo(expectedKind);
                assertThat(start.has("mode")).isFalse();
                if ("guess-era".equals(gameplay)) {
                    assertThat(start.get("choices")).hasSize(5);
                }
                if ("title-choice".equals(expectedKind)) {
                    for (JsonNode question : start.get("questions")) {
                        assertThat(optionsOf(question)).hasSize(4).doesNotHaveDuplicates();
                    }
                } else {
                    for (JsonNode question : start.get("questions")) {
                        assertThat(question.get("options")).isEmpty();
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("简易猜歌名：四选一优先同歌手，按用时计分，成绩单独记在 easy 难度下")
    void shouldPlayEasyChoiceGame() throws Exception {
        JsonNode start = start("测试板块", 4, "guess-name", "easy");
        assertThat(start.get("answerKind").asText()).isEqualTo("title-choice");
        assertThat(start.get("difficulty").asText()).isEqualTo("easy");
        assertThat(start.get("limitSeconds").asInt()).isZero();

        JsonNode questions = start.get("questions");
        Set<String> sameArtistTitles = Set.of(
                "测试歌1", "测试歌2", "测试歌3", "测试歌4", "测试歌5", "测试歌6", "同名歌");
        for (JsonNode question : questions) {
            List<String> options = optionsOf(question);
            String correct = titleOf(question.get("audioUrl").asText());
            assertThat(options).hasSize(4).doesNotHaveDuplicates()
                    .contains(correct)
                    .allMatch(sameArtistTitles::contains);
        }

        String gameId = start.get("gameId").asText();
        JsonNode first = questions.get(0);
        String correctTitle = titleOf(first.get("audioUrl").asText());
        String wrongOption = optionsOf(first).stream()
                .filter(option -> !option.equals(correctTitle)).findFirst().orElseThrow();

        mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":1,\"answer\":\"" + wrongOption + "\",\"elapsedMs\":1000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.score").value(0))
                .andExpect(jsonPath("$.answerKind").value("title-choice"));

        double expectedScore = ScoreCalculator.finalScore(true, 4900, 4).doubleValue();
        mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"" + correctTitle + "\",\"elapsedMs\":4900}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.score").value(expectedScore))
                .andExpect(jsonPath("$.correctAnswer").value(correctTitle))
                .andExpect(jsonPath("$.answerKind").value("title-choice"));
        skip(gameId, 2);
        skip(gameId, 3);

        mockMvc.perform(post("/api/games/{gameId}/finish", gameId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameplay").value("guess-name"))
                .andExpect(jsonPath("$.difficulty").value("easy"))
                .andExpect(jsonPath("$.answerKind").value("title-choice"))
                .andExpect(jsonPath("$.total").value(25))
                .andExpect(jsonPath("$.correctCount").value(1))
                .andExpect(jsonPath("$.best.gameplay").value("guess-name"))
                .andExpect(jsonPath("$.best.difficulty").value("easy"));
    }

    @Test
    @DisplayName("旧 mode 请求仍兼容映射到新组合")
    void shouldAcceptLegacyModeAliases() throws Exception {
        String[][] cases = {
                {"normal", "guess-name", "normal", "0"},
                {"preview10", "guess-name", "hard", "10"},
                {"preview15", "guess-name", "hard", "10"},
                {"guess-singer", "guess-singer", "normal", "0"},
                {"guess-era", "guess-era", "normal", "0"}
        };
        for (String[] row : cases) {
            mockMvc.perform(post("/api/games")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"boardId\":\"测试板块\",\"count\":1,\"mode\":\"" + row[0] + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.gameplay").value(row[1]))
                    .andExpect(jsonPath("$.difficulty").value(row[2]))
                    .andExpect(jsonPath("$.limitSeconds").value(Integer.parseInt(row[3])));
        }
    }

    @Test
    @DisplayName("只给玩法或只给难度、非法玩法/难度都会被拒绝")
    void shouldValidateGameplayAndDifficulty() throws Exception {
        mockMvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":1,\"gameplay\":\"guess-name\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").isNotEmpty());
        mockMvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":1,\"gameplay\":\"guess-name\",\"difficulty\":\"insane\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":1,\"gameplay\":\"k-pop\",\"difficulty\":\"normal\"}"))
                .andExpect(status().isBadRequest());
        for (String gameplay : new String[]{"guess-singer", "guess-era", "guess-lyric"}) {
            mockMvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"boardId\":\"测试板块\",\"count\":1,\"gameplay\":\"" + gameplay
                                    + "\",\"difficulty\":\"easy\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("简易难度只适用于猜歌名"));
        }
    }

    @Test
    @DisplayName("普通难度完整一局：高精度判分、跳过、重复提交拦截、结算与新最高分")
    void shouldPlayWholeNormalGame() throws Exception {
        MvcResult startResult = mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":5,\"gameplay\":\"guess-name\",\"difficulty\":\"normal\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameplay").value("guess-name"))
                .andExpect(jsonPath("$.difficulty").value("normal"))
                .andExpect(jsonPath("$.answerKind").value("title"))
                .andExpect(jsonPath("$.questionCount").value(5))
                .andExpect(jsonPath("$.limitSeconds").value(0))
                .andExpect(jsonPath("$.questions.length()").value(5))
                .andExpect(jsonPath("$.questions[0].title").doesNotExist())
                .andReturn();

        JsonNode start = readJson(startResult);
        String gameId = start.get("gameId").asText();
        String firstAudioUrl = start.get("questions").get(0).get("audioUrl").asText();
        assertThat(firstAudioUrl).startsWith("music/").doesNotContain("http");
        assertThat(start.get("questions").findValuesAsText("audioUrl")).doesNotHaveDuplicates();

        mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"" + titleOf(firstAudioUrl) + "\",\"elapsedMs\":4900}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.score").value(19.8))
                .andExpect(jsonPath("$.usedContinue").doesNotExist())
                .andExpect(jsonPath("$.deduction").doesNotExist())
                .andExpect(jsonPath("$.title").isNotEmpty());

        mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"随便\",\"elapsedMs\":1000}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/games/{gameId}/finish", gameId))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/games/{gameId}/skip", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skipped").value(true))
                .andExpect(jsonPath("$.score").value(0))
                .andExpect(jsonPath("$.correctAnswer").isNotEmpty());

        mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":2,\"answer\":\"完全不存在的歌名\",\"elapsedMs\":2000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.score").value(0));

        for (int index : new int[]{3, 4}) {
            mockMvc.perform(post("/api/games/{gameId}/skip", gameId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"index\":" + index + "}"))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(post("/api/games/{gameId}/finish", gameId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameplay").value("guess-name"))
                .andExpect(jsonPath("$.difficulty").value("normal"))
                .andExpect(jsonPath("$.total").value(20))
                .andExpect(jsonPath("$.totalPossible").value(100))
                .andExpect(jsonPath("$.correctCount").value(1))
                .andExpect(jsonPath("$.skippedCount").value(3))
                .andExpect(jsonPath("$.newRecord").value(true))
                .andExpect(jsonPath("$.items.length()").value(5))
                .andExpect(jsonPath("$.items[0].correct").value(true))
                .andExpect(jsonPath("$.items[0].score").value(19.8))
                .andExpect(jsonPath("$.items[0].usedContinue").doesNotExist())
                .andExpect(jsonPath("$.items[0].deduction").doesNotExist())
                .andExpect(jsonPath("$.items[1].skipped").value(true))
                .andExpect(jsonPath("$.best.score").value(20))
                .andExpect(jsonPath("$.mode").doesNotExist());

        Path highScores = root.resolve("data").resolve("highscores.json");
        assertThat(highScores).exists();
        String json = Files.readString(highScores, StandardCharsets.UTF_8);
        assertThat(json).contains("测试板块|guess-name|normal").contains("\"score\" : 20");

        JsonNode boards = readJson(mockMvc.perform(get("/api/boards")).andExpect(status().isOk()).andReturn());
        JsonNode board = boards.findParents("name").stream()
                .filter(node -> "测试板块".equals(node.path("name").asText())).findFirst().orElseThrow();
        assertThat(board.path("bestByMode").path("guess-name:normal").path("score").asInt()).isEqualTo(20);
    }

    @Test
    @DisplayName("困难难度对四个玩法都固定单题满分，不看用时")
    void shouldUseFixedScoreForAllHardGameplays() throws Exception {
        for (String gameplay : new String[]{"guess-name", "guess-singer", "guess-era", "guess-lyric"}) {
            int count = "guess-lyric".equals(gameplay) ? 4 : 5;
            JsonNode start = readJson(mockMvc.perform(post("/api/games")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"boardId\":\"测试板块\",\"count\":" + count + ",\"gameplay\":\"" + gameplay
                                    + "\",\"difficulty\":\"hard\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.limitSeconds").value(10))
                    .andReturn());
            String gameId = start.get("gameId").asText();
            String title = titleOf(start.get("questions").get(0).get("audioUrl").asText());
            String answer = switch (gameplay) {
                case "guess-singer" -> "测试歌手";
                case "guess-era" -> "10s";
                case "guess-lyric" -> lyricTargetOf(start.get("questions").get(0));
                default -> title;
            };
            mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"index\":0,\"answer\":\"" + answer + "\",\"elapsedMs\":4900}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.correct").value(true))
                    .andExpect(jsonPath("$.score").value(100.0 / count));
            for (int index = 1; index < count; index++) {
                mockMvc.perform(post("/api/games/{gameId}/skip", gameId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"index\":" + index + "}"))
                        .andExpect(status().isOk());
            }
            mockMvc.perform(post("/api/games/{gameId}/finish", gameId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.gameplay").value(gameplay))
                    .andExpect(jsonPath("$.difficulty").value("hard"))
                    .andExpect(jsonPath("$.total").value(100.0 / count))
                    .andExpect(jsonPath("$.best.gameplay").value(gameplay))
                    .andExpect(jsonPath("$.best.difficulty").value("hard"));
        }
    }

    @Test
    @DisplayName("困难难度答错 0 分；普通猜歌手/猜年代判定不变")
    void shouldKeepJudgingForSingerAndEra() throws Exception {
        JsonNode hard = start("测试板块", 2, "guess-name", "hard");
        String hardId = hard.get("gameId").asText();
        mockMvc.perform(post("/api/games/{gameId}/answer", hardId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"完全不对\",\"elapsedMs\":1000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.score").value(0));
        mockMvc.perform(post("/api/games/{gameId}/skip", hardId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"index\":1}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/games/{gameId}/finish", hardId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));

        JsonNode singer = start("测试板块", 5, "guess-singer", "normal");
        String singerId = singer.get("gameId").asText();
        mockMvc.perform(post("/api/games/{gameId}/answer", singerId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"测试歌手\",\"elapsedMs\":500}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.score").value(20))
                .andExpect(jsonPath("$.correctAnswer").value("测试歌手"))
                .andExpect(jsonPath("$.answerKind").value("artist"));
        for (int index = 1; index < 5; index++) {
            skip(singerId, index);
        }
        mockMvc.perform(post("/api/games/{gameId}/finish", singerId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(20))
                .andExpect(jsonPath("$.gameplay").value("guess-singer"))
                .andExpect(jsonPath("$.difficulty").value("normal"));

        JsonNode era = readJson(mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":5,\"gameplay\":\"guess-era\",\"difficulty\":\"normal\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answerKind").value("era"))
                .andExpect(jsonPath("$.choices.length()").value(5))
                .andExpect(jsonPath("$.choices[0]").value("80s"))
                .andReturn());
        String eraId = era.get("gameId").asText();
        mockMvc.perform(post("/api/games/{gameId}/answer", eraId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"1990\",\"elapsedMs\":1000}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/games/{gameId}/answer", eraId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"10s\",\"elapsedMs\":1000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.score").value(20))
                .andExpect(jsonPath("$.correctAnswer").value("10年代（10s）"));
        for (int index = 1; index < 5; index++) {
            skip(eraId, index);
        }
        mockMvc.perform(post("/api/games/{gameId}/finish", eraId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(20))
                .andExpect(jsonPath("$.gameplay").value("guess-era"));

        mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"少歌板块\",\"count\":1,\"gameplay\":\"guess-era\",\"difficulty\":\"hard\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());
    }

    @Test
    @DisplayName("接歌词玩法：返回提示两句和播放区间，答第三句正确，跳过其余可结算")
    void shouldPlayLyricGame() throws Exception {
        JsonNode start = readJson(mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":4,\"gameplay\":\"guess-lyric\",\"difficulty\":\"normal\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answerKind").value("lyric"))
                .andExpect(jsonPath("$.questionCount").value(4))
                .andReturn());

        JsonNode questions = start.get("questions");
        for (int i = 0; i < questions.size(); i++) {
            JsonNode q = questions.get(i);
            // 四首带歌词的歌都能出题：两句提示 + 播放区间
            assertThat(q.get("hintLines")).isNotNull();
            assertThat(q.get("hintLines").size()).isEqualTo(2);
            assertThat(q.get("playStartSeconds").asDouble()).isPositive();
            assertThat(q.get("pauseAtSeconds").asDouble())
                    .isGreaterThan(q.get("playStartSeconds").asDouble());
        }

        String gameId = start.get("gameId").asText();
        // 第一题：作答提示句的下一句（带标点也能判对），得分 = 100/4 = 25（普通难度满时间分 100）
        String target = lyricTargetOf(questions.get(0));
        mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"" + target + "。\",\"elapsedMs\":500}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.score").value(25))
                .andExpect(jsonPath("$.correctAnswer").value(target))
                .andExpect(jsonPath("$.answerKind").value("lyric"));
        // 答错的一题
        mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":1,\"answer\":\"随便接一句\",\"elapsedMs\":1000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(false));
        for (int index = 2; index < 4; index++) {
            skip(gameId, index);
        }
        mockMvc.perform(post("/api/games/{gameId}/finish", gameId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.gameplay").value("guess-lyric"))
                .andExpect(jsonPath("$.difficulty").value("normal"))
                .andExpect(jsonPath("$.answerKind").value("lyric"))
                .andExpect(jsonPath("$.total").value(25))
                .andExpect(jsonPath("$.correctCount").value(1))
                .andExpect(jsonPath("$.skippedCount").value(2))
                .andExpect(jsonPath("$.items[0].correct").value(true))
                .andExpect(jsonPath("$.items[0].score").value(25));
    }

    @Test
    @DisplayName("同一首歌有三种出题唱段（开头型 + 两种副歌），每次抽到都从三种里随机选一种")
    void shouldRandomlyPickAmongThreeLyricVariants() throws Exception {
        // 测试歌词是「第一句…第四句」重复两遍，出题候选为：
        // ①开头型 / 最早副歌窗口：提示第一、二句 -> 答第三句（05s→09s）
        // ②第二个副歌窗口：提示第二、三句 -> 答第四句（07s→11s）
        // ③该窗口在第二遍靠后的位置补足：提示第二、三句 -> 答第四句（67s→71s）
        Set<String> observed = new HashSet<>();
        for (int round = 0; round < 40; round++) {
            JsonNode start = start("测试板块", 4, "guess-lyric", "normal");
            for (JsonNode question : start.get("questions")) {
                String first = question.get("hintLines").get(0).asText();
                String second = question.get("hintLines").get(1).asText();
                double from = question.get("playStartSeconds").asDouble();
                double to = question.get("pauseAtSeconds").asDouble();
                if (first.endsWith("1")) {
                    observed.add(from + ":" + first + "/" + second + "->" + to);
                }
            }
        }
        assertThat(observed).containsExactlyInAnyOrder(
                "5.0:第一句歌词1/第二句歌词1->9.0",
                "7.0:第二句歌词1/第三句歌词1->11.0",
                "67.0:第二句歌词1/第三句歌词1->71.0");
    }

    @Test
    @DisplayName("没有歌词的板块不能开接歌词玩法")
    void shouldRejectLyricGameWithoutLyrics() throws Exception {
        mockMvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"少歌板块\",\"count\":1,\"gameplay\":\"guess-lyric\",\"difficulty\":\"normal\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());
    }

    @Test
    @DisplayName("题数超过板块可用歌曲数会被拒绝；不存在板块 404；过期 gameId 404")
    void shouldRejectInvalidStartsAndUnknownSession() throws Exception {
        mockMvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"少歌板块\",\"count\":5,\"gameplay\":\"guess-name\",\"difficulty\":\"normal\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").isNotEmpty());
        mockMvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"没有这个板块\",\"count\":1,\"gameplay\":\"guess-name\",\"difficulty\":\"normal\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/games/old-session-id/answer").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"x\",\"elapsedMs\":0}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error").isNotEmpty());
    }

    @Test
    @DisplayName("首页和 manifest 能正常访问")
    void shouldServeFrontend() throws Exception {
        mockMvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
        MvcResult index = mockMvc.perform(get("/index.html")).andExpect(status().isOk()).andReturn();
        assertThat(index.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("拾音");
        mockMvc.perform(get("/manifest.json")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("音频按相对地址可访问，并支持 Range")
    void shouldServeAudioWithRange() throws Exception {
        String musicUrl = "/music/"
                + UriUtils.encodePathSegment("测试板块", StandardCharsets.UTF_8) + "/"
                + UriUtils.encodePathSegment("测试歌1 - 测试歌手 - 2010.mp3", StandardCharsets.UTF_8);
        URI uri = URI.create("http://music-guess.test" + musicUrl);
        mockMvc.perform(get(uri)).andExpect(status().isOk());
        mockMvc.perform(get(uri).header("Range", "bytes=0-3")).andExpect(status().isPartialContent());
    }

    private JsonNode start(String board, int count, String gameplay, String difficulty) throws Exception {
        return readJson(mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"" + board + "\",\"count\":" + count + ",\"gameplay\":\""
                                + gameplay + "\",\"difficulty\":\"" + difficulty + "\"}"))
                .andExpect(status().isOk()).andReturn());
    }

    private void skip(String gameId, int index) throws Exception {
        mockMvc.perform(post("/api/games/{gameId}/skip", gameId)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"index\":" + index + "}"))
                .andExpect(status().isOk());
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** 从 audioUrl 反推出歌名（文件名第一段），保证测试里答的是真正的正确答案。 */
    private String titleOf(String audioUrl) {
        String decoded = URLDecoder.decode(audioUrl, StandardCharsets.UTF_8);
        String fileName = decoded.substring(decoded.lastIndexOf('/') + 1);
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        return base.split(" - ")[0];
    }

    /** 测试歌词里提示的第二句之后紧跟着的就是答案（第一句→第二句→第三句→第四句）。 */
    private String lyricTargetOf(JsonNode question) {
        String hint = question.get("hintLines").get(1).asText();
        String[] lines = {"第一句歌词", "第二句歌词", "第三句歌词", "第四句歌词"};
        for (int i = 0; i < lines.length - 1; i++) {
            if (hint.startsWith(lines[i])) {
                return lines[i + 1] + hint.substring(lines[i].length());
            }
        }
        throw new IllegalArgumentException("测试歌词里没有这一句：" + hint);
    }

    private List<String> optionsOf(JsonNode question) {
        List<String> options = new ArrayList<>();
        question.get("options").forEach(node -> options.add(node.asText()));
        return options;
    }
}
