package com.guesssong.game;

import java.math.BigDecimal;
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
import com.guesssong.catalog.LyricLine;
import com.guesssong.catalog.LyricVariants;
import com.guesssong.catalog.LyricsClip;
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

    private final Map<String, GameSession> sessions = new ConcurrentHashMap<>();
    private final MusicScanner scanner;
    private final HighScoreStore highScores;
    private final TitleMatcher titleMatcher;
    private final ArtistMatcher artistMatcher;
    private final LyricMatcher lyricMatcher;
    private final TitleChoiceOptions titleChoiceOptions;
    private final AppProperties properties;

    public GameService(MusicScanner scanner,
                       HighScoreStore highScores,
                       TitleMatcher titleMatcher,
                       ArtistMatcher artistMatcher,
                       LyricMatcher lyricMatcher,
                       TitleChoiceOptions titleChoiceOptions,
                       AppProperties properties) {
        this.scanner = scanner;
        this.highScores = highScores;
        this.titleMatcher = titleMatcher;
        this.artistMatcher = artistMatcher;
        this.lyricMatcher = lyricMatcher;
        this.titleChoiceOptions = titleChoiceOptions;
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
            throw new BadRequestException(mode.gameplay() == Gameplay.GUESS_ERA
                    ? "该板块没有带年代信息的歌曲"
                    : mode.gameplay() == Gameplay.GUESS_LYRIC
                            ? "该板块没有带歌词的歌曲"
                            : "该板块没有可用于这个玩法的歌曲");
        }
        if (count < 1) {
            throw new BadRequestException("题数至少为 1");
        }
        if (count > pool.size()) {
            throw new BadRequestException("该板块这个玩法只有 " + pool.size() + " 首歌，题数不能超过它");
        }
        if (count > MAX_QUESTIONS_PER_GAME) {
            throw new BadRequestException("一局最多 " + MAX_QUESTIONS_PER_GAME + " 题");
        }
        if (mode.answerKind() == AnswerKind.TITLE_CHOICE && !titleChoiceOptions.hasEnoughTitles(library)) {
            throw new BadRequestException("题库里至少要有 4 个不同的歌名，才能玩简易难度");
        }

        List<Song> shuffled = new ArrayList<>(pool);
        Collections.shuffle(shuffled, ThreadLocalRandom.current());
        List<Question> questions = shuffled.subList(0, count).stream()
                .map(song -> questionFor(song, mode, library))
                .toList();

        int limitSeconds = mode.difficulty() == Difficulty.HARD ? properties.getPreviewSeconds() : 0;
        GameSession session = new GameSession(UUID.randomUUID().toString(), board, mode, limitSeconds, questions);
        sessions.put(session.id(), session);

        log.info("新对局 {}：板块「{}」，{} 题，玩法 {}，难度 {}，可选题库 {} 首",
                session.id(), board.name(), count, mode.gameplay().code(), mode.difficulty().code(), pool.size());
        return session;
    }

    private Question questionFor(Song song, GameMode mode, MusicLibrary library) {
        if (mode.answerKind() == AnswerKind.TITLE_CHOICE) {
            return new Question(song, titleChoiceOptions.build(song, library));
        }
        return song.hasLyrics() ? lyricQuestion(song, library) : new Question(song);
    }

    public Question answer(String gameId, int index, String answer, long elapsedMs) {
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

            boolean correct = judge(session.mode(), question, answer);

            long safeElapsed = Math.max(0L, Math.min(elapsedMs, MAX_ELAPSED_MS));
            int questionCount = session.questions().size();
            BigDecimal score;
            if (session.mode().fixedScore()) {
                // 困难难度：答对得到单题满分 100/N，答错 0；用时和暂停都不参与计分
                score = ScoreCalculator.fixedScore(correct, questionCount);
            } else {
                score = ScoreCalculator.finalScore(correct, safeElapsed, questionCount);
            }
            question.resolveAnswer(correct, safeElapsed, score);

            log.info("对局 {} 第 {} 题（{}）：{}，用时 {}ms，得分 {}",
                    gameId, index + 1, session.mode().code(),
                    correct ? "答对" : "答错", safeElapsed, score);
        }
        return question;
    }

    private boolean judge(GameMode mode, Question question, String answer) {
        return switch (mode.answerKind()) {
            case TITLE, TITLE_CHOICE -> titleMatcher.matches(answer, question.song().title());
            case ARTIST -> artistMatcher.matches(answer, question.song().artist());
            case LYRIC -> lyricMatcher.matches(answer, question.lyricTarget());
            case ERA -> {
                String normalized = answer == null ? "" : answer.trim().toLowerCase();
                if (EraBucket.fromCode(normalized).isEmpty()) {
                    throw new BadRequestException("年代选项不合法");
                }
                yield question.song().eraCode() != null && question.song().eraCode().equals(normalized);
            }
        };
    }

    /**
     * 歌词玩法：每首歌有三种出题唱段——前奏后开头的两句（答案为第三句）和两种副歌起唱段，
     * 每次抽到这首歌都从这三种里等概率随机选一种，避免同一首歌反复出现时总是同一段、同一句话。
     */
    private Question lyricQuestion(Song song, MusicLibrary library) {
        List<LyricLine> lines = library.lyrics(song.fileName()).orElse(List.of());
        List<LyricsClip> clips = LyricVariants.build(lines);
        if (clips.isEmpty()) {
            return new Question(song);
        }
        LyricsClip clip = clips.get(ThreadLocalRandom.current().nextInt(clips.size()));
        return new Question(song, clip);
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

            int total = ScoreCalculator.roundedTotal(session.totalScore());
            int totalPossible = 100;
            GameMode mode = session.mode();
            boolean newRecord = highScores.submit(
                    session.board().id(), mode.gameplay().code(), mode.difficulty().code(), total,
                    session.questions().size(), Instant.now());

            sessions.remove(gameId);
            HighScore best = highScores.best(session.board().id(),
                    mode.gameplay().code(), mode.difficulty().code()).orElse(null);
            log.info("对局 {} 结算：玩法 {}，难度 {}，总分 {} / {}，新纪录={}",
                    gameId, mode.gameplay().code(), mode.difficulty().code(), total, totalPossible, newRecord);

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
