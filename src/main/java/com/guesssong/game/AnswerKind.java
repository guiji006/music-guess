package com.guesssong.game;

/**
 * 每道题考什么：歌名 / 歌手 / 年代 / 歌词。
 */
public enum AnswerKind {

    TITLE("title"),
    ARTIST("artist"),
    ERA("era"),
    LYRIC("lyric");

    private final String code;

    AnswerKind(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }
}
