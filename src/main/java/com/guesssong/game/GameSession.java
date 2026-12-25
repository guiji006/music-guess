package com.guesssong.game;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.guesssong.catalog.Board;

/**
 * 服务端保存的一局游戏状态（只在内存里，不落库）。
 */
public class GameSession {

    private final String id;
    private final Board board;
    private final GameMode mode;
    private final int limitSeconds;
    private final List<Question> questions;
    private final Instant createdAt;

    GameSession(String id, Board board, GameMode mode, int limitSeconds, List<Question> questions) {
        this.id = id;
        this.board = board;
        this.mode = mode;
        this.limitSeconds = limitSeconds;
        this.questions = List.copyOf(questions);
        this.createdAt = Instant.now();
    }

    public String id() {
        return id;
    }

    public Board board() {
        return board;
    }

    public GameMode mode() {
        return mode;
    }

    public int limitSeconds() {
        return limitSeconds;
    }

    public List<Question> questions() {
        return questions;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Question question(int index) {
        if (index < 0 || index >= questions.size()) {
            throw new IllegalArgumentException("题号超出范围：" + index);
        }
        return questions.get(index);
    }

    public boolean allAnswered() {
        return questions.stream().allMatch(Question::answered);
    }

    public BigDecimal totalScore() {
        return questions.stream().map(Question::score).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public int correctCount() {
        return (int) questions.stream().filter(Question::correct).count();
    }

    public int skippedCount() {
        return (int) questions.stream().filter(Question::skipped).count();
    }
}
