package com.guesssong.catalog;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 一次扫描的结果快照。
 */
public final class MusicLibrary {

    private final List<Board> boards;
    private final Map<String, Board> boardById;
    private final int totalSongs;
    private final Map<String, List<LyricLine>> lyricsByFile;
    private final int totalLyricSongs;

    public MusicLibrary(List<Board> boards) {
        this(boards, Map.of());
    }

    public MusicLibrary(List<Board> boards, Map<String, List<LyricLine>> lyricsByFile) {
        this.boards = List.copyOf(boards);
        Map<String, Board> byId = new LinkedHashMap<>();
        int songs = 0;
        for (Board board : this.boards) {
            byId.put(board.id(), board);
            songs += board.songs().size();
        }
        this.boardById = Collections.unmodifiableMap(byId);
        this.totalSongs = songs;
        this.lyricsByFile = lyricsByFile == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(lyricsByFile));
        this.totalLyricSongs = (int) this.boards.stream()
                .flatMap(board -> board.songs().stream())
                .filter(Song::hasLyrics)
                .count();
    }

    public List<Board> boards() {
        return boards;
    }

    public Optional<Board> board(String id) {
        return Optional.ofNullable(boardById.get(id));
    }

    public int totalSongs() {
        return totalSongs;
    }

    public int totalLyricSongs() {
        return totalLyricSongs;
    }

    /** 某首歌解析出的歌词行（仅当该歌 hasLyrics 时为非空）。 */
    public Optional<List<LyricLine>> lyrics(String fileName) {
        return Optional.ofNullable(lyricsByFile.get(fileName));
    }
}