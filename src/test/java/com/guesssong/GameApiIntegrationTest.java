package com.guesssong;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
            Path small = Files.createDirectories(musicDir.resolve("少歌板块"));
            Files.writeString(small.resolve("唯一 - 歌手.mp3"), "x");
            Files.writeString(small.resolve("第二首 - 歌手.mp3"), "x");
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
                .andExpect(jsonPath("$[?(@.name=='少歌板块')].eraCount").value(0))
                .andExpect(jsonPath("$[0].songs").doesNotExist());
    }

    @Test
    @DisplayName("六种玩法×难度都能开局，困难限时 10 秒、普通不限时")
    void shouldStartAllGameplayDifficultyCombinations() throws Exception {
        for (String gameplay : new String[]{"guess-name", "guess-singer", "guess-era"}) {
            for (String difficulty : new String[]{"normal", "hard"}) {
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
                assertThat(start.get("answerKind").asText()).isEqualTo(switch (gameplay) {
                    case "guess-singer" -> "artist";
                    case "guess-era" -> "era";
                    default -> "title";
                });
                assertThat(start.has("mode")).isFalse();
                if ("guess-era".equals(gameplay)) {
                    assertThat(start.get("choices")).hasSize(5);
                }
            }
        }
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
    @DisplayName("困难难度对三个玩法都固定单题满分，不看用时")
    void shouldUseFixedScoreForAllHardGameplays() throws Exception {
        for (String gameplay : new String[]{"guess-name", "guess-singer", "guess-era"}) {
            JsonNode start = readJson(mockMvc.perform(post("/api/games")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"boardId\":\"测试板块\",\"count\":5,\"gameplay\":\"" + gameplay
                                    + "\",\"difficulty\":\"hard\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.limitSeconds").value(10))
                    .andReturn());
            String gameId = start.get("gameId").asText();
            String title = titleOf(start.get("questions").get(0).get("audioUrl").asText());
            String answer = switch (gameplay) {
                case "guess-singer" -> "测试歌手";
                case "guess-era" -> "10s";
                default -> title;
            };
            mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"index\":0,\"answer\":\"" + answer + "\",\"elapsedMs\":4900}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.correct").value(true))
                    .andExpect(jsonPath("$.score").value(20));
            for (int index = 1; index < 5; index++) {
                mockMvc.perform(post("/api/games/{gameId}/skip", gameId)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"index\":" + index + "}"))
                        .andExpect(status().isOk());
            }
            mockMvc.perform(post("/api/games/{gameId}/finish", gameId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.gameplay").value(gameplay))
                    .andExpect(jsonPath("$.difficulty").value("hard"))
                    .andExpect(jsonPath("$.total").value(20))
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
}
