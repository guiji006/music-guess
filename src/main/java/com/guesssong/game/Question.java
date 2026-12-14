package com.guesssong.game;

import com.guesssong.catalog.Song;

/**
 * 一局里的一道题，保留作答结果和「继续听」记录。
 */
public class Question {

    private final Song song;
    private boolean answered;
    private boolean skipped;
    private boolean correct;
    private long elapsedMs;
    private int score;
    private boolean usedContinue;
    private int continueCount;
    private int deduction;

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

    public int score() {
        return score;
    }

    public boolean usedContinue() {
        return usedContinue;
    }

    public int continueCount() {
        return continueCount;
    }

    public int deduction() {
        return deduction;
    }

    void resolveAnswer(boolean correct, long elapsedMs, int score,
                       boolean usedContinue, int continueCount, int deduction) {
        this.answered = true;
        this.skipped = false;
        this.correct = correct;
        this.elapsedMs = elapsedMs;
        this.score = score;
        this.usedContinue = usedContinue;
        this.continueCount = continueCount;
        this.deduction = deduction;
    }

    void resolveSkip(long elapsedMs) {
        this.answered = true;
        this.skipped = true;
        this.correct = false;
        this.elapsedMs = elapsedMs;
        this.score = 0;
        this.usedContinue = false;
        this.continueCount = 0;
        this.deduction = 0;
    }
}
