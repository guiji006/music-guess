package com.guesssong.game;

import java.math.BigDecimal;

import com.guesssong.catalog.Song;

/**
 * 一局里的一道题，保留作答结果。没有继续听状态。
 */
public class Question {

    private final Song song;
    private boolean answered;
    private boolean skipped;
    private boolean correct;
    private long elapsedMs;
    private BigDecimal score = BigDecimal.ZERO;

    Question(Song song) {
        this.song = song;
    }

    public Song song() {
        return song;
    }

    public boolean answered() {
        return answered;
    }

    public boolean skipped() {
        return skipped;
    }

    public boolean correct() {
        return correct;
    }

    public long elapsedMs() {
        return elapsedMs;
    }

    public BigDecimal score() {
        return score;
    }

    void resolveAnswer(boolean correct, long elapsedMs, BigDecimal score) {
        this.answered = true;
        this.skipped = false;
        this.correct = correct;
        this.elapsedMs = elapsedMs;
        this.score = score;
    }

    void resolveSkip(long elapsedMs) {
        this.answered = true;
        this.skipped = true;
        this.correct = false;
        this.elapsedMs = elapsedMs;
        this.score = BigDecimal.ZERO;
    }
}
