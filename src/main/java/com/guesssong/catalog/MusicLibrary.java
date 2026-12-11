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

    public MusicLibrary(List<Board> boards) {
        this.boards = List.copyOf(boards);
        Map<String, Board> byId = new LinkedHashMap<>();
        int songs = 0;
        for (Board board : this.boards) {
            byId.put(board.id(), board);
            songs += board.songs().size();
        }
        this.boardById = Collections.unmodifiableMap(byId);
        this.totalSongs = songs;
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
}
