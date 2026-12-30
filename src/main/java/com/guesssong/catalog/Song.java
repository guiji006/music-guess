package com.guesssong.catalog;

/**
 * 一首歌 = 一道题。title/artist/era 只保存在服务端，答完题才会返回给前端。
 */
public record Song(
        String boardId,
        String boardName,
        String fileName,
        String title,
        String artist,
        String eraCode,
        String eraLabel,
        String audioUrl,
        boolean hasLyrics
) {
    public boolean hasEra() {
        return eraCode != null;
    }
}
