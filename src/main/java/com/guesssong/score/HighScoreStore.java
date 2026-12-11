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
 * 最高分存储：data/highscores.json，结构是 { "板块名": { ... } }。
 * 写入采用「临时文件 + 原子替换」，避免写一半断电把文件写坏。
 */
@Component
public class HighScoreStore {

    private static final Logger log = LoggerFactory.getLogger(HighScoreStore.class);

    private final Path file;
    private final ObjectMapper objectMapper;
    private Map<String, HighScore> bestScores = new LinkedHashMap<>();

    public HighScoreStore(AppProperties properties, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.file = Paths.get(properties.getDataDir()).toAbsolutePath().normalize().resolve("highscores.json");
        load();
    }

    public synchronized Map<String, HighScore> all() {
        return Map.copyOf(bestScores);
    }

    public synchronized Optional<HighScore> best(String boardId) {
        return Optional.ofNullable(bestScores.get(boardId));
    }

    /**
     * 记录一局成绩，只有分数高于历史最高分时才算新纪录并落盘。
     *
     * @return 是否刷新了纪录
     */
    public synchronized boolean submit(String boardId, int score, int total, int questionCount, String mode, Instant achievedAt) {
        HighScore previous = bestScores.get(boardId);
        if (previous != null && previous.score() >= score) {
            return false;
        }
        HighScore highScore = new HighScore(score, total, questionCount, mode, achievedAt.toString());
        bestScores.put(boardId, highScore);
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
            bestScores = new LinkedHashMap<>(loaded);
            log.info("已载入最高分记录：{} 个板块（{}）", bestScores.size(), file);
        } catch (Exception e) {
            log.warn("最高分文件读取失败，将备份后重建：{}", file, e);
            backupBrokenFile();
            bestScores = new LinkedHashMap<>();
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
