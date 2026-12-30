package com.guesssong.catalog;

import java.util.List;

/**
 * 一首歌的出题唱段：从 playStartMs 播到 pauseAtMs，
 * 期间唱完的 hintLines 会显示给玩家，目标句 targetText 是玩家要接的下一句。
 */
public record LyricsClip(List<String> hintLines, String targetText, long playStartMs, long pauseAtMs) {

    public LyricsClip {
        hintLines = List.copyOf(hintLines);
    }
}