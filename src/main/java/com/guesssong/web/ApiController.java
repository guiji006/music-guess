package com.guesssong.web;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.guesssong.catalog.Board;
import com.guesssong.catalog.EraBucket;
import com.guesssong.catalog.MusicLibrary;
import com.guesssong.catalog.MusicScanner;
import com.guesssong.catalog.Song;
import com.guesssong.game.AnswerKind;
import com.guesssong.game.GameMode;
import com.guesssong.game.GameService;
import com.guesssong.game.GameSession;
import com.guesssong.game.Question;
import com.guesssong.score.HighScore;
import com.guesssong.score.HighScoreStore;
import com.guesssong.web.ApiExceptions.BadRequestException;
import com.guesssong.web.dto.ApiDtos.AnswerRequest;
import com.guesssong.web.dto.ApiDtos.AnswerResponse;
import com.guesssong.web.dto.ApiDtos.BoardView;
import com.guesssong.web.dto.ApiDtos.FinishResponse;
import com.guesssong.web.dto.ApiDtos.QuestionView;
import com.guesssong.web.dto.ApiDtos.ResultItemView;
import com.guesssong.web.dto.ApiDtos.SkipRequest;
import com.guesssong.web.dto.ApiDtos.SkipResponse;
import com.guesssong.web.dto.ApiDtos.StartGameRequest;
import com.guesssong.web.dto.ApiDtos.StartGameResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ApiController {

    private final MusicScanner scanner;
    private final GameService games;
    private final HighScoreStore highScores;

    public ApiController(MusicScanner scanner, GameService games, HighScoreStore highScores) {
        this.scanner = scanner;
        this.games = games;
        this.highScores = highScores;
    }

    /** 每次调用都重新扫描 music/，所以加歌后刷新页面就能看到。 */
    @GetMapping("/boards")
    public List<BoardView> boards() {
        MusicLibrary library = scanner.scan();
        List<BoardView> views = new ArrayList<>();
        for (Board board : library.boards()) {
            int singerCount = (int) board.songs().stream()
                    .filter(song -> song.artist() != null && !song.artist().isBlank())
                    .count();
            int eraCount = (int) board.songs().stream().filter(Song::hasEra).count();
            int lyricCount = (int) board.songs().stream().filter(Song::hasLyrics).count();

            Map<String, HighScore> bestByMode = new LinkedHashMap<>();
            for (GameMode mode : GameMode.all()) {
                highScores.best(board.id(), mode.gameplay().code(), mode.difficulty().code())
                        .ifPresent(best -> bestByMode.put(mode.code(), best));
            }
            views.add(new BoardView(board.id(), board.name(), board.songs().size(),
                    singerCount, eraCount, lyricCount, board.namedAfterArtist(), bestByMode));
        }
        return views;
    }

    @PostMapping("/games")
    public StartGameResponse startGame(@Valid @RequestBody StartGameRequest request) {
        GameMode mode = resolveMode(request);
        GameSession session = games.create(request.boardId().trim(), request.count(), mode);

        List<QuestionView> questions = new ArrayList<>();
        for (int i = 0; i < session.questions().size(); i++) {
            Question question = session.questions().get(i);
            questions.add(new QuestionView(i, question.song().audioUrl(), question.hintLines(),
                    question.playStartMs() / 1000.0, question.pauseAtMs() / 1000.0, question.options()));
        }
        List<String> choices = mode.answerKind() == AnswerKind.ERA
                ? EraBucket.codes()
                : List.of();
        return new StartGameResponse(session.id(), session.board().id(), session.board().name(),
                mode.gameplay().code(), mode.difficulty().code(), mode.code(),
                mode.answerKind().code(), session.limitSeconds(),
                questions.size(), choices, questions);
    }

    @PostMapping("/games/{gameId}/answer")
    public AnswerResponse answer(@PathVariable String gameId, @Valid @RequestBody AnswerRequest request) {
        GameSession session = games.requireSession(gameId);
        Question question = games.answer(gameId, request.index(), request.answer(), request.elapsedMs());
        Song song = question.song();
        return new AnswerResponse(request.index(), question.correct(), question.score(),
                question.elapsedMs(), song.title(), song.artist(), song.eraCode(), song.eraLabel(),
                correctAnswer(session.mode(), question), session.mode().answerKind().code());
    }

    @PostMapping("/games/{gameId}/skip")
    public SkipResponse skip(@PathVariable String gameId, @Valid @RequestBody SkipRequest request) {
        GameSession session = games.requireSession(gameId);
        Question question = games.skip(gameId, request.index());
        Song song = question.song();
        return new SkipResponse(request.index(), true, BigDecimal.ZERO, question.elapsedMs(),
                song.title(), song.artist(), song.eraCode(), song.eraLabel(),
                correctAnswer(session.mode(), question), session.mode().answerKind().code());
    }

    @PostMapping("/games/{gameId}/finish")
    public FinishResponse finish(@PathVariable String gameId) {
        GameService.FinishedGame finished = games.finish(gameId);
        GameSession session = finished.session();

        List<ResultItemView> items = new ArrayList<>();
        for (int i = 0; i < session.questions().size(); i++) {
            Question question = session.questions().get(i);
            Song song = question.song();
            items.add(new ResultItemView(i, song.title(), song.artist(), song.eraCode(), song.eraLabel(),
                    question.correct(), question.skipped(), question.elapsedMs(), question.score(),
                    correctAnswer(session.mode(), question), session.mode().answerKind().code()));
        }
        return new FinishResponse(session.board().id(), session.board().name(),
                session.mode().gameplay().code(), session.mode().difficulty().code(),
                session.mode().answerKind().code(), session.questions().size(), finished.total(),
                finished.totalPossible(), session.correctCount(), session.skippedCount(), items,
                finished.best(), finished.newRecord());
    }

    /**
     * 新请求优先使用 gameplay + difficulty；两者都为空时才回退到旧 mode 别名。
     */
    private GameMode resolveMode(StartGameRequest request) {
        boolean hasGameplay = request.gameplay() != null && !request.gameplay().isBlank();
        boolean hasDifficulty = request.difficulty() != null && !request.difficulty().isBlank();
        if (hasGameplay || hasDifficulty) {
            if (!hasGameplay || !hasDifficulty) {
                throw new BadRequestException("请同时选择玩法和难度");
            }
            return GameMode.of(request.gameplay(), request.difficulty());
        }
        return GameMode.fromLegacyCode(request.mode());
    }

    private String correctAnswer(GameMode mode, Question question) {
        return switch (mode.answerKind()) {
            case TITLE, TITLE_CHOICE -> question.song().title();
            case ARTIST -> question.song().artist();
            case ERA -> question.song().eraLabel() == null
                    ? question.song().eraCode()
                    : question.song().eraLabel() + "（" + question.song().eraCode() + "）";
            case LYRIC -> question.lyricTarget();
        };
    }
}
