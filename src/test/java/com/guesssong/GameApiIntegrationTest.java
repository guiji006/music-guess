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
    @DisplayName("完整一局：抽题不重复、判分、跳过、结算、最高分落盘")
    void shouldPlayWholeGame() throws Exception {
        MvcResult startResult = mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":5,\"mode\":\"normal\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("normal"))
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
                .andExpect(jsonPath("$.score").value(99))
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
                .andExpect(jsonPath("$.total").value(99))
                .andExpect(jsonPath("$.totalPossible").value(500))
                .andExpect(jsonPath("$.correctCount").value(1))
                .andExpect(jsonPath("$.skippedCount").value(3))
                .andExpect(jsonPath("$.newRecord").value(true))
                .andExpect(jsonPath("$.items.length()").value(5))
                .andExpect(jsonPath("$.items[0].correct").value(true))
                .andExpect(jsonPath("$.items[1].skipped").value(true))
                .andExpect(jsonPath("$.items[0].usedContinue").value(false))
                .andExpect(jsonPath("$.best.score").value(99));

        Path highScores = root.resolve("data").resolve("highscores.json");
        assertThat(highScores).exists();
        String json = Files.readString(highScores, StandardCharsets.UTF_8);
        assertThat(json).contains("测试板块|normal").contains("99");

        mockMvc.perform(get("/api/boards"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name=='测试板块')].bestByMode.normal.score").value(99));
    }

    @Test
    @DisplayName("继续听：只扣一次 10 分，次数和扣分都会返回")
    void shouldApplyContinuePenalty() throws Exception {
        JsonNode start = readJson(mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":5,\"mode\":\"normal\"}"))
                .andExpect(status().isOk())
                .andReturn());
        String gameId = start.get("gameId").asText();
        String title = titleOf(start.get("questions").get(0).get("audioUrl").asText());

        mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"" + title + "\",\"elapsedMs\":1000,"
                                + "\"usedContinue\":true,\"continueCount\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.score").value(90))
                .andExpect(jsonPath("$.deduction").value(10))
                .andExpect(jsonPath("$.usedContinue").value(true))
                .andExpect(jsonPath("$.continueCount").value(3));

        for (int index = 1; index < 5; index++) {
            mockMvc.perform(post("/api/games/{gameId}/skip", gameId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"index\":" + index + "}"))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(post("/api/games/{gameId}/finish", gameId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(90))
                .andExpect(jsonPath("$.items[0].usedContinue").value(true))
                .andExpect(jsonPath("$.items[0].continueCount").value(3))
                .andExpect(jsonPath("$.items[0].deduction").value(10));
    }

    @Test
    @DisplayName("猜歌手：任意一位歌手算对，结果返回正确歌手")
    void shouldPlaySingerMode() throws Exception {
        JsonNode start = readJson(mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":5,\"mode\":\"guess-singer\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answerKind").value("artist"))
                .andReturn());
        String gameId = start.get("gameId").asText();

        mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"测试歌手\",\"elapsedMs\":500}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.score").value(100))
                .andExpect(jsonPath("$.correctAnswer").value("测试歌手"))
                .andExpect(jsonPath("$.answerKind").value("artist"));

        for (int index = 1; index < 5; index++) {
            mockMvc.perform(post("/api/games/{gameId}/skip", gameId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"index\":" + index + "}"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(post("/api/games/{gameId}/finish", gameId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(100))
                .andExpect(jsonPath("$.mode").value("guess-singer"));
    }

    @Test
    @DisplayName("猜年代：五个选项、选项值判定、无年代数据板块拒绝开局")
    void shouldPlayEraMode() throws Exception {
        JsonNode start = readJson(mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":5,\"mode\":\"guess-era\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answerKind").value("era"))
                .andExpect(jsonPath("$.choices.length()").value(5))
                .andExpect(jsonPath("$.choices[0]").value("80s"))
                .andReturn());
        String gameId = start.get("gameId").asText();

        mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"10s\",\"elapsedMs\":1000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.score").value(100))
                .andExpect(jsonPath("$.correctAnswer").value("10年代（10s）"));

        mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":1,\"answer\":\"1990\",\"elapsedMs\":1000}"))
                .andExpect(status().isBadRequest());

        for (int index = 1; index < 5; index++) {
            mockMvc.perform(post("/api/games/{gameId}/skip", gameId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"index\":" + index + "}"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(post("/api/games/{gameId}/finish", gameId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(100));

        mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"少歌板块\",\"count\":1,\"mode\":\"guess-era\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());
    }

    @Test
    @DisplayName("急速抢答：preview10，limitSeconds 是 10")
    void shouldStartPreviewMode() throws Exception {
        mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":5,\"mode\":\"preview10\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("preview10"))
                .andExpect(jsonPath("$.answerKind").value("title"))
                .andExpect(jsonPath("$.limitSeconds").value(10));
    }

    @Test
    @DisplayName("旧 preview15 请求作为别名映射到 preview10")
    void shouldAcceptLegacyPreview15Alias() throws Exception {
        mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":5,\"mode\":\"preview15\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("preview10"))
                .andExpect(jsonPath("$.limitSeconds").value(10));
    }

    @Test
    @DisplayName("急速抢答固定分：答对 100，答错 0，继续听不参与计分")
    void shouldUseFixedScoreForPreview10() throws Exception {
        JsonNode start = readJson(mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":5,\"mode\":\"preview10\"}"))
                .andExpect(status().isOk())
                .andReturn());
        String gameId = start.get("gameId").asText();
        String title = titleOf(start.get("questions").get(0).get("audioUrl").asText());

        mockMvc.perform(post("/api/games/{gameId}/answer", gameId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"" + title + "\",\"elapsedMs\":4900,"
                                + "\"usedContinue\":true,\"continueCount\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(true))
                .andExpect(jsonPath("$.score").value(100))
                .andExpect(jsonPath("$.deduction").value(0))
                .andExpect(jsonPath("$.usedContinue").value(false))
                .andExpect(jsonPath("$.continueCount").value(0));

        for (int index = 1; index < 5; index++) {
            mockMvc.perform(post("/api/games/{gameId}/skip", gameId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"index\":" + index + "}"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(post("/api/games/{gameId}/finish", gameId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(100));

        JsonNode second = readJson(mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"测试板块\",\"count\":5,\"mode\":\"preview10\"}"))
                .andExpect(status().isOk())
                .andReturn());
        String secondId = second.get("gameId").asText();
        mockMvc.perform(post("/api/games/{gameId}/answer", secondId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"index\":0,\"answer\":\"完全不对\",\"elapsedMs\":1000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.correct").value(false))
                .andExpect(jsonPath("$.score").value(0))
                .andExpect(jsonPath("$.deduction").value(0));

        for (int index = 1; index < 5; index++) {
            mockMvc.perform(post("/api/games/{gameId}/skip", secondId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"index\":" + index + "}"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(post("/api/games/{gameId}/finish", secondId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    @DisplayName("题数超过板块歌曲数会被拒绝")
    void shouldRejectTooManyQuestions() throws Exception {
        mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"少歌板块\",\"count\":5,\"mode\":\"normal\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isNotEmpty());
    }

    @Test
    @DisplayName("不存在的板块返回 404")
    void shouldRejectUnknownBoard() throws Exception {
        mockMvc.perform(post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardId\":\"没有这个板块\",\"count\":1,\"mode\":\"normal\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("首页和 manifest 能正常访问")
    void shouldServeFrontend() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("index.html"));

        MvcResult index = mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(index.getResponse().getContentAsString(StandardCharsets.UTF_8)).contains("听歌猜歌名");

        mockMvc.perform(get("/manifest.json"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("音频按相对地址可访问，并支持 Range")
    void shouldServeAudioWithRange() throws Exception {
        String musicUrl = "/music/"
                + UriUtils.encodePathSegment("测试板块", StandardCharsets.UTF_8) + "/"
                + UriUtils.encodePathSegment("测试歌1 - 测试歌手 - 2010.mp3", StandardCharsets.UTF_8);
        URI uri = URI.create("http://music-guess.test" + musicUrl);

        mockMvc.perform(get(uri))
                .andExpect(status().isOk());

        mockMvc.perform(get(uri).header("Range", "bytes=0-3"))
                .andExpect(status().isPartialContent());
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /**
     * 从 audioUrl 反推出歌名（文件名第一段），保证测试里答的是真正的正确答案。
     */
    private String titleOf(String audioUrl) {
        String decoded = URLDecoder.decode(audioUrl, StandardCharsets.UTF_8);
        String fileName = decoded.substring(decoded.lastIndexOf('/') + 1);
        int dot = fileName.lastIndexOf('.');
        String base = dot > 0 ? fileName.substring(0, dot) : fileName;
        return base.split(" - ")[0];
    }
}
