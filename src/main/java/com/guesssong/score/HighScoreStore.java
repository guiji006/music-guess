package com.guesssong.score;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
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
import java.util.Set;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.guesssong.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 最高分存储：data/highscores.json，key 是「板块ID|玩法|难度」，例如 周杰伦|guess-name|hard。
 * 旧版「板块|mode」及更早的扁平「板块」格式在启动时自动迁移，旧 preview15 别名也会兼容。
 * 写入采用「临时文件 + 原子替换」，避免写一半断电把文件写坏。
 */
@Component
public class HighScoreStore {

    private static final Logger log = LoggerFactory.getLogger(HighScoreStore.class);

    private static final String SEPARATOR = "|";
    private static final Set<String> GAMEPLAYS = Set.of("guess-name", "guess-singer", "guess-era", "guess-lyric");
    private static final Set<String> DIFFICULTIES = Set.of("easy", "normal", "hard");

    private final Path file;
    private final ObjectMapper objectMapper;
    private Map<String, HighScore> bestScores = new LinkedHashMap<>();

    /**
     * 兼容读取两种落盘结构：旧版有 mode 没有 gameplay/difficulty；新版有 gameplay/difficulty 没有 mode。
     * 字段用包装类型，缺失时为 null，方便判断旧结构。
     */
    private record StoredHighScore(Integer score, Integer total, Integer questionCount,
                                   String gameplay, String difficulty, String mode, String achievedAt) {
    }

    public HighScoreStore(AppProperties properties, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.file = Paths.get(properties.getDataDir()).toAbsolutePath().normalize().resolve("highscores.json");
        load();
    }

    public static String key(String boardId, String gameplay, String difficulty) {
        return boardId + SEPARATOR + gameplay + SEPARATOR + difficulty;
    }

    public synchronized Map<String, HighScore> all() {
        return Map.copyOf(bestScores);
    }

    public synchronized Optional<HighScore> best(String boardId, String gameplay, String difficulty) {
        return Optional.ofNullable(bestScores.get(key(boardId, gameplay, difficulty)));
    }

    /**
     * 记录一局成绩，只有分数高于该板块该玩法该难度的历史最高分时才算新纪录并落盘。
     *
     * @return 是否刷新了纪录
     */
    public synchronized boolean submit(String boardId, String gameplay, String difficulty,
                                       int score, int questionCount, Instant achievedAt) {
        String key = key(boardId, gameplay, difficulty);
        HighScore previous = bestScores.get(key);
        if (previous == null && score <= 0) {
            // 0 分不作为「新纪录」写入，避免结果页出现「新纪录 0 分」
            return false;
        }
        if (previous != null && previous.score() >= score) {
            return false;
        }
        HighScore highScore = new HighScore(score, 100, questionCount, gameplay, difficulty, achievedAt.toString());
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
            Map<String, StoredHighScore> loaded = objectMapper.readValue(
                    file.toFile(), new TypeReference<LinkedHashMap<String, StoredHighScore>>() {
                    });
            Map<String, HighScore> migrated = new LinkedHashMap<>();
            boolean changed = false;
            for (Map.Entry<String, StoredHighScore> entry : loaded.entrySet()) {
                StoredHighScore value = entry.getValue();
                if (value == null) {
                    continue;
                }

                String rawKey = entry.getKey();
                String boardId;
                String gameplay;
                String difficulty;
                boolean legacyValue = value.gameplay() == null || value.difficulty() == null;

                if (!legacyValue) {
                    // 新格式：key = 板块|玩法|难度；板块名本身可能含 |，所以只从右侧取两段。
                    int lastSep = rawKey.lastIndexOf(SEPARATOR);
                    int prevSep = lastSep > 0 ? rawKey.lastIndexOf(SEPARATOR, lastSep - 1) : -1;
                    boardId = prevSep >= 0 ? rawKey.substring(0, prevSep) : rawKey;
                    gameplay = normalizeGameplay(value.gameplay());
                    difficulty = normalizeDifficulty(value.difficulty());
                    if (gameplay == null || difficulty == null) {
                        log.warn("最高分记录 {}. 的玩法/难度无法识别，已跳过迁移", rawKey);
                        continue;
                    }
                } else {
                    // 旧格式：key = 板块|mode，或更早的扁平 key=板块 且 mode 在值里。
                    String legacyMode;
                    int lastSep = rawKey.lastIndexOf(SEPARATOR);
                    if (lastSep > 0) {
                        boardId = rawKey.substring(0, lastSep);
                        legacyMode = value.mode() != null && !value.mode().isBlank()
                                ? value.mode()
                                : rawKey.substring(lastSep + 1);
                    } else {
                        boardId = rawKey;
                        legacyMode = value.mode();
                    }
                    String[] mapped = mapLegacyMode(legacyMode);
                    if (mapped == null) {
                        log.warn("最高分记录 {} 的模式「{}」无法识别，已跳过迁移", rawKey, legacyMode);
                        continue;
                    }
                    gameplay = mapped[0];
                    difficulty = mapped[1];
                }

                int oldScore = value.score() == null ? 0 : value.score();
                int score = Math.max(0, Math.min(100, oldScore));
                int oldTotal = value.total() == null ? 0 : value.total();
                boolean basisChanged = false;
                if (oldTotal != 100) {
                    // 更早的旧版满分 = 题数 × 100。换算成 100 分总分制，四舍五入到整数。
                    score = oldTotal > 0
                            ? BigDecimal.valueOf(Math.max(0, oldScore))
                                    .multiply(BigDecimal.valueOf(100))
                                    .divide(BigDecimal.valueOf(oldTotal), 0, RoundingMode.HALF_UP)
                                    .intValue()
                            : 0;
                    score = Math.max(0, Math.min(100, score));
                    basisChanged = true;
                }

                HighScore normalized = new HighScore(score, 100,
                        value.questionCount() == null ? 0 : value.questionCount(),
                        gameplay, difficulty, value.achievedAt());
                String newKey = key(boardId, gameplay, difficulty);
                putBest(migrated, newKey, normalized);
                if (!newKey.equals(rawKey) || legacyValue || basisChanged
                        || !gameplay.equals(value.gameplay()) || !difficulty.equals(value.difficulty())) {
                    changed = true;
                }
            }
            bestScores = migrated;
            if (changed) {
                backupBeforeMigration();
                save();
                log.info("最高分已迁移为「板块|玩法|难度」格式（旧 normal→guess-name/normal，preview10/preview15→guess-name/hard，猜歌手/猜年代→普通），共 {} 条",
                        bestScores.size());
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
            Path backup = file.resolveSibling("highscores.json.bak-" + System.currentTimeMillis());
            Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            log.info("迁移前最高分已备份为 {}", backup.getFileName());
        } catch (IOException e) {
            log.warn("迁移前备份最高分失败：{}", e.getMessage());
        }
    }

    /** 旧 mode → [gameplay, difficulty]；不认识返回 null。 */
    private static String[] mapLegacyMode(String mode) {
        String normalized = mode == null || mode.isBlank() ? "normal" : mode.trim().toLowerCase();
        return switch (normalized) {
            case "normal" -> new String[]{"guess-name", "normal"};
            case "preview10", "preview15" -> new String[]{"guess-name", "hard"};
            case "guess-singer" -> new String[]{"guess-singer", "normal"};
            case "guess-era" -> new String[]{"guess-era", "normal"};
            default -> null;
        };
    }

    private static String normalizeGameplay(String gameplay) {
        if (gameplay == null) {
            return null;
        }
        String normalized = gameplay.trim().toLowerCase();
        return GAMEPLAYS.contains(normalized) ? normalized : null;
    }

    private static String normalizeDifficulty(String difficulty) {
        if (difficulty == null) {
            return null;
        }
        String normalized = difficulty.trim().toLowerCase();
        return DIFFICULTIES.contains(normalized) ? normalized : null;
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
