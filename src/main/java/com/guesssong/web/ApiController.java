package com.guesssong.web;

import java.util.ArrayList;
import java.util.List;

import com.guesssong.catalog.Board;
import com.guesssong.catalog.MusicLibrary;
import com.guesssong.catalog.MusicScanner;
import com.guesssong.catalog.Song;
import com.guesssong.game.GameMode;
import com.guesssong.game.GameService;
import com.guesssong.game.GameSession;
import com.guesssong.game.Question;
import com.guesssong.score.HighScoreStore;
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
            views.add(new BoardView(board.id(), board.name(), board.songs().size(),
                    highScores.best(board.id()).orElse(null)));
        }
        return views;
    }

    @PostMapping("/games")
    public StartGameResponse startGame(@Valid @RequestBody StartGameRequest request) {
        GameMode mode = GameMode.fromCode(request.mode());
        GameSession session = games.create(request.boardId().trim(), request.count(), mode);

        List<QuestionView> questions = new ArrayList<>();
        for (int i = 0; i < session.questions().size(); i++) {
            questions.add(new QuestionView(i, session.questions().get(i).song().audioUrl()));
        }
        return new StartGameResponse(session.id(), session.board().id(), session.board().name(),
                session.mode().code(), session.limitSeconds(), questions.size(), questions);
    }

    @PostMapping("/games/{gameId}/answer")
    public AnswerResponse answer(@PathVariable String gameId, @Valid @RequestBody AnswerRequest request) {
        Question question = games.answer(gameId, request.index(), request.answer(), request.elapsedMs());
        Song song = question.song();
        return new AnswerResponse(request.index(), question.correct(), question.score(),
                question.elapsedMs(), song.title(), song.artist());
    }

    @PostMapping("/games/{gameId}/skip")
    public SkipResponse skip(@PathVariable String gameId, @Valid @RequestBody SkipRequest request) {
        Question question = games.skip(gameId, request.index());
        Song song = question.song();
        return new SkipResponse(request.index(), true, 0, question.elapsedMs(), song.title(), song.artist());
    }

    @PostMapping("/games/{gameId}/finish")
    public FinishResponse finish(@PathVariable String gameId) {
        GameService.FinishedGame finished = games.finish(gameId);
        GameSession session = finished.session();

        List<ResultItemView> items = new ArrayList<>();
        for (int i = 0; i < session.questions().size(); i++) {
            Question question = session.questions().get(i);
            Song song = question.song();
            items.add(new ResultItemView(i, song.title(), song.artist(), question.correct(),
                    question.skipped(), question.elapsedMs(), question.score()));
        }
        return new FinishResponse(session.board().id(), session.board().name(), session.mode().code(),
                session.questions().size(), finished.total(), finished.totalPossible(),
                session.correctCount(), session.skippedCount(), items, finished.best(), finished.newRecord());
    }
}
