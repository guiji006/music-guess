package com.guesssong.game;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

import com.guesssong.catalog.Board;
import com.guesssong.catalog.EraBucket;
import com.guesssong.catalog.MusicLibrary;
import com.guesssong.catalog.MusicScanner;
import com.guesssong.catalog.Song;
import com.guesssong.config.AppProperties;
import com.guesssong.score.HighScore;
import com.guesssong.score.HighScoreStore;
import com.guesssong.web.ApiExceptions.BadRequestException;
import com.guesssong.web.ApiExceptions.ConflictException;
import com.guesssong.web.ApiExceptions.NotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 对局管理：抽题、作答、跳过、结算。全部状态在内存里。
 */
@Service
public class GameService {

    private static final Logger log = LoggerFactory.getLogger(GameService.class);

    /** 一局最多多少题，防止手滑输入个 100000 */
    private static final int MAX_QUESTIONS_PER_GAME = 100;

    /** 客户端上报用时最多认 30 分钟，防止乱传 */
    private static final long MAX_ELAPSED_MS = 30L * 60L * 1000L;

    /** 继续听次数的合理上限，防止乱传 */
    private static final int MAX_CONTINUE_COUNT = 99;

    private final Map<String, GameSession> sessions = new ConcurrentHashMap<>();
    private final MusicScanner scanner;
    private final HighScoreStore highScores;
    private final TitleMatcher titleMatcher;
    private final ArtistMatcher artistMatcher;
    private final AppProperties properties;

    public GameService(MusicScanner scanner,
                       HighScoreStore highScores,
                       TitleMatcher titleMatcher,
                       ArtistMatcher artistMatcher,
                       AppProperties properties) {
        this.scanner = scanner;
        this.highScores = highScores;
        this.titleMatcher = titleMatcher;
        this.artistMatcher = artistMatcher;
        this.properties = properties;
    }

    public GameSession create(String boardId, int count, GameMode mode) {
        MusicLibrary library = scanner.scan();
        Board board = library.board(boardId)
                .orElseThrow(() -> new NotFoundException("板块不存在：" + boardId));

        if (board.songs().isEmpty()) {
            throw new BadRequestException("该板块还没有歌曲");
        }

        List<Song> pool = board.songs().stream().filter(mode::accepts).toList();
        if (pool.isEmpty()) {
            throw new BadRequestException(mode == GameMode.GUESS_ERA
                    ? "该板块没有带年代信息的歌曲"
                    : "该板块没有可用于这个模式的歌曲");
        }
        if (count < 1) {
            throw new BadRequestException("题数至少为 1");
        }
        if (count > pool.size()) {
            throw new BadRequestException("该板块这个模式只有 " + pool.size() + " 首歌，题数不能超过它");
        }
        if (count > MAX_QUESTIONS_PER_GAME) {
            throw new BadRequestException("一局最多 " + MAX_QUESTIONS_PER_GAME + " 题");
        }

        List<Song> shuffled = new ArrayList<>(pool);
        Collections.shuffle(shuffled, ThreadLocalRandom.current());
        List<Question> questions = shuffled.subList(0, count).stream().map(Question::new).toList();

        int limitSeconds = mode.preview() ? properties.getPreviewSeconds() : 0;
        GameSession session = new GameSession(UUID.randomUUID().toString(), board, mode, limitSeconds, questions);
        sessions.put(session.id(), session);

        log.info("新对局 {}：板块「{}」，{} 题，模式 {}，可选题库 {} 首",
                session.id(), board.name(), count, mode.code(), pool.size());
        return session;
    }

    public Question answer(String gameId, int index, String answer, long elapsedMs,
                           boolean usedContinue, int continueCount) {
        GameSession session = requireSession(gameId);
        Question question;
        synchronized (session) {
            if (session.allAnswered()) {
                throw new ConflictException("这一局所有题目都已作答");
            }
            question = session.question(index);
            if (question.answered()) {
                throw new ConflictException("第 " + (index + 1) + " 题已经作答过了");
            }

            Song song = question.song();
            boolean correct = judge(session.mode(), song, answer);

            long safeElapsed = Math.max(0L, Math.min(elapsedMs, MAX_ELAPSED_MS));
            boolean allowContinue = session.mode().allowsContinue();
            boolean safeUsed = allowContinue && (usedContinue || continueCount > 0);
            int safeCount = safeUsed
                    ? Math.max(1, Math.min(continueCount > 0 ? continueCount : 1, MAX_CONTINUE_COUNT))
                    : 0;

            int score;
            int deduction;
            if (session.mode().fixedScore()) {
                // 急速抢答：答对固定 100，答错/跳过 0；用时和继续听都不参与计分
                score = ScoreCalculator.fixedScore(correct);
                deduction = 0;
                safeUsed = false;
                safeCount = 0;
            } else {
                score = ScoreCalculator.finalScore(correct, safeElapsed, safeUsed);
                deduction = ScoreCalculator.deduction(correct, safeUsed);
            }
            question.resolveAnswer(correct, safeElapsed, score, safeUsed, safeCount, deduction);

            log.info("对局 {} 第 {} 题（{}）：{}，用时 {}ms，继续听 {} 次，得分 {}",
                    gameId, index + 1, session.mode().code(),
                    correct ? "答对" : "答错", safeElapsed, safeCount, score);
        }
        return question;
    }

    private boolean judge(GameMode mode, Song song, String answer) {
        return switch (mode.answerKind()) {
            case TITLE -> titleMatcher.matches(answer, song.title());
            case ARTIST -> artistMatcher.matches(answer, song.artist());
            case ERA -> {
                String normalized = answer == null ? "" : answer.trim().toLowerCase();
                if (EraBucket.fromCode(normalized).isEmpty()) {
                    throw new BadRequestException("年代选项不合法");
                }
                yield song.eraCode() != null && song.eraCode().equals(normalized);
            }
        };
    }

    public Question skip(String gameId, int index) {
        GameSession session = requireSession(gameId);
        Question question;
        synchronized (session) {
            question = session.question(index);
            if (question.answered()) {
                throw new ConflictException("第 " + (index + 1) + " 题已经作答过了");
            }
            question.resolveSkip(0L);
            log.info("对局 {} 第 {} 题：跳过", gameId, index + 1);
        }
        return question;
    }

    public FinishedGame finish(String gameId) {
        GameSession session = requireSession(gameId);
        synchronized (session) {
            if (!session.allAnswered()) {
                throw new ConflictException("还有题目没有作答，无法结算");
            }

            int total = session.totalScore();
            int totalPossible = session.questions().size() * 100;
            boolean newRecord = highScores.submit(
                    session.board().id(), session.mode().code(), total, totalPossible,
                    session.questions().size(), Instant.now());

            sessions.remove(gameId);
            HighScore best = highScores.best(session.board().id(), session.mode().code()).orElse(null);
            log.info("对局 {} 结算：模式 {}，总分 {} / {}，新纪录={}",
                    gameId, session.mode().code(), total, totalPossible, newRecord);

            return new FinishedGame(session, total, totalPossible, best, newRecord);
        }
    }

    public GameSession requireSession(String gameId) {
        GameSession session = sessions.get(gameId);
        if (session == null) {
            throw new NotFoundException("对局不存在或已经结束，请重新开一局");
        }
        return session;
    }

    @Scheduled(fixedDelay = 10 * 60 * 1000L)
    public void evictExpiredSessions() {
        Instant cutoff = Instant.now().minus(Duration.ofMinutes(Math.max(10, properties.getSessionTtlMinutes())));
        int before = sessions.size();
        sessions.entrySet().removeIf(entry -> entry.getValue().createdAt().isBefore(cutoff));
        int removed = before - sessions.size();
        if (removed > 0) {
            log.info("回收过期对局 {} 个", removed);
        }
    }

    /**
     * 结算结果，控制器再转成接口 DTO。
     */
    public record FinishedGame(GameSession session, int total, int totalPossible, HighScore best, boolean newRecord) {
    }
}
