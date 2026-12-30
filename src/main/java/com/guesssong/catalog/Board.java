package com.guesssong.catalog;

import java.util.List;

/**
 * 一个板块 = music/ 下的一个子文件夹。
 *
 * @param id    文件夹名，同时作为接口里的板块 id
 * @param name  展示名（就是文件夹名）
 * @param songs 该板块下的歌曲，按歌名排序
 */
public record Board(String id, String name, List<Song> songs) {

    public Board {
        songs = List.copyOf(songs);
    }

    /**
     * 板块名是否就是板块里歌曲的歌手名（如「周杰伦」「陈奕迅」这类歌手专题）。
     * 这种板块用于「猜歌手」会直接把答案写在脸上，选题库时应隐藏。
     */
    public boolean namedAfterArtist() {
        return name != null && songs.stream()
                .anyMatch(song -> song.artist() != null && name.equals(song.artist().trim()));
    }
}
