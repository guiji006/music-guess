package com.guesssong.score;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.guesssong.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 最高分存储：data/highscores.json，key 是「板块ID|模式」，例如 周杰伦|preview10。
 * 写入采用「临时文件 + 原子替换」，避免写一半断电把文件写坏。
 */
@Component
public class HighScoreStore {

    private static final Logger log = LoggerFactory.getLogger(HighScoreStore.class);

    /** 板块和模式之间的分隔符 */
    private static final String MODE_SEPARATOR = "|";

    private final Path file;
    private final ObjectMapper objectMapper;
    private Map<String, HighScore> bestScores = new LinkedHashMap<>();

    public HighScoreStore(AppProperties properties, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.file = Paths.get(properties.getDataDir()).toAbsolutePath().normalize().resolve("highscores.json");
        load();
    }

    public static String key(String boardId, String mode) {
        return boardId + MODE_SEPARATOR + mode;
    }

    public synchronized Map<String, HighScore> all() {
        return Map.copyOf(bestScores);
    }

    public synchronized Optional<HighScore> best(String boardId, String mode) {
        return Optional.ofNullable(bestScores.get(key(boardId, mode)));
    }

    /**
     * 记录一局成绩，只有分数高于该板块该模式的历史最高分时才算新纪录并落盘。
     *
     * @return 是否刷新了纪录
     */
    public synchronized boolean submit(String boardId, String mode, int score, int total,
                                       int questionCount, Instant achievedAt) {
        String key = key(boardId, mode);
        HighScore previous = bestScores.get(key);
        if (previous == null && score <= 0) {
            // 0 分不作为「新纪录」写入，避免结果页出现「新纪录 0 分」
            return false;
        }
        if (previous != null && previous.score() >= score) {
            return false;
        }
        HighScore highScore = new HighScore(score, total, questionCount, mode, achievedAt.toString());
        bestScores.put(key, highScore);
        save();
        return true;
    }

    Path file() {
        return file;
    }

    private void load() {
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            Map<String, HighScore> loaded = objectMapper.readValue(
                    file.toFile(), new TypeReference<LinkedHashMap<String, HighScore>>() {
                    });
            Map<String, HighScore> migrated = new LinkedHashMap<>();
            boolean changed = false;
            for (Map.Entry<String, HighScore> entry : loaded.entrySet()) {
                HighScore value = entry.getValue();
                if (value == null) {
                    continue;
                }

                String key = entry.getKey();
                String boardId;
                String mode;
                int separator = key.lastIndexOf(MODE_SEPARATOR);
                if (separator > 0) {
                    boardId = key.substring(0, separator);
                    mode = normalizeMode(key.substring(separator + 1));
                } else {
                    // 旧格式：key 只有板块，模式记在值里，迁移到「板块|模式」
                    boardId = key;
                    mode = normalizeMode(value.mode());
                }

                HighScore normalized = new HighScore(value.score(), value.total(),
                        value.questionCount(), mode, value.achievedAt());
                putBest(migrated, key(boardId, mode), normalized);
                if (!key(boardId, mode).equals(key) || !mode.equals(value.mode())) {
                    changed = true;
                }
            }
            bestScores = migrated;
            if (changed) {
                backupBeforeMigration();
                save();
                log.info("最高分已迁移为「板块|模式」格式（含 preview15 → preview10），共 {} 条", bestScores.size());
            } else {
                log.info("已载入最高分记录：{} 条（{}）", bestScores.size(), file);
            }
        } catch (Exception e) {
            log.warn("最高分文件读取失败，将备份后重建：{}", file, e);
            backupBrokenFile();
            bestScores = new LinkedHashMap<>();
        }
    }

    private void backupBeforeMigration() {
        try {
            Files.copy(file, file.resolveSibling("highscores.json.bak"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.warn("迁移前备份最高分失败：{}", e.getMessage());
        }
    }

    private static String normalizeMode(String mode) {
        if (mode == null || mode.isBlank()) {
            return "normal";
        }
        String trimmed = mode.trim();
        // 旧的 15 秒模式并入急速抢答（10 秒），历史最高分保留
        if ("preview15".equalsIgnoreCase(trimmed)) {
            return "preview10";
        }
        return trimmed;
    }

    private static void putBest(Map<String, HighScore> scores, String key, HighScore value) {
        HighScore previous = scores.get(key);
        if (previous == null || value.score() > previous.score()) {
            scores.put(key, value);
        }
    }

    private void backupBrokenFile() {
        try {
            Path backup = file.resolveSibling("highscores.json.broken-" + System.currentTimeMillis());
            Files.move(file, backup, StandardCopyOption.REPLACE_EXISTING);
            log.warn("损坏的最高分文件已备份为 {}", backup);
        } catch (IOException e) {
            log.warn("备份损坏的最高分文件失败：{}", e.getMessage());
        }
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling("highscores.json.tmp");
            String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(bestScores);
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            log.error("保存最高分失败：{}", file, e);
        }
    }
}
