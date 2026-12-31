package com.guesssong.game;

import java.math.BigDecimal;
import java.util.List;

import com.guesssong.catalog.LyricsClip;
import com.guesssong.catalog.Song;

/**
 * 一局里的一道题，保留作答结果。没有继续听状态。
 */
public class Question {

    private final Song song;

    /** 歌词玩法的提示句（已唱出的 1~2 句），其他玩法为空。 */
    private final List<String> hintLines;

    /** 歌词玩法要接的下一句歌词，其他玩法为 null。 */
    private final String lyricTarget;

    /** 歌词玩法：从哪开始播（毫秒）。 */
    private final long playStartMs;

    /** 歌词玩法：播到哪停（毫秒，目标句起点）。 */
    private final long pauseAtMs;

    /** 简易玩法：已打乱的四个歌名选项（包含正确答案），其他玩法为空。 */
    private final List<String> options;

    private boolean answered;
    private boolean skipped;
    private boolean correct;
    private long elapsedMs;
    private BigDecimal score = BigDecimal.ZERO;

    Question(Song song) {
        this(song, null, List.of());
    }

    Question(Song song, LyricsClip clip) {
        this(song, clip, List.of());
    }

    Question(Song song, List<String> options) {
        this(song, null, options);
    }

    private Question(Song song, LyricsClip clip, List<String> options) {
        this.song = song;
        this.options = options == null ? List.of() : List.copyOf(options);
        if (clip == null) {
            this.hintLines = List.of();
            this.lyricTarget = null;
            this.playStartMs = 0L;
            this.pauseAtMs = 0L;
        } else {
            this.hintLines = clip.hintLines();
            this.lyricTarget = clip.targetText();
            this.playStartMs = clip.playStartMs();
            this.pauseAtMs = clip.pauseAtMs();
        }
    }

    public Song song() {
        return song;
    }

    public List<String> hintLines() {
        return hintLines;
    }

    public String lyricTarget() {
        return lyricTarget;
    }

    public long playStartMs() {
        return playStartMs;
    }

    public long pauseAtMs() {
        return pauseAtMs;
    }

    public List<String> options() {
        return options;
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
