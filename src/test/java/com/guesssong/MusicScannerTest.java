package com.guesssong;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import com.guesssong.catalog.Board;
import com.guesssong.catalog.MusicLibrary;
import com.guesssong.catalog.MusicScanner;
import com.guesssong.catalog.Song;
import com.guesssong.config.AppProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class MusicScannerTest {

    @TempDir
    Path tempDir;

    private MusicScanner scanner;
    private Path musicDir;

    @BeforeEach
    void setUp() throws IOException {
        musicDir = tempDir.resolve("music");
        Path dataDir = tempDir.resolve("data");

        Files.createDirectories(musicDir.resolve("华语经典"));
        Files.createDirectories(musicDir.resolve("动漫歌曲"));
        Files.createDirectories(musicDir.resolve("空板块"));
        Files.createDirectories(musicDir.resolve(".隐藏目录"));

        Files.writeString(musicDir.resolve("华语经典").resolve("七里香 - 周杰伦.mp3"), "x");
        Files.writeString(musicDir.resolve("华语经典").resolve("夜曲 - 周杰伦.WAV"), "x");
        Files.writeString(musicDir.resolve("华语经典").resolve("晴天 - 周杰伦 - 2004.mp3"), "x");
        Files.writeString(musicDir.resolve("动漫歌曲").resolve("only title.ogg"), "x");
        Files.writeString(musicDir.resolve("动漫歌曲").resolve("封面.jpg"), "x");
        Files.writeString(musicDir.resolve("封面.jpg"), "x");
        Files.writeString(musicDir.resolve(".隐藏目录").resolve("secret.mp3"), "x");

        AppProperties properties = new AppProperties();
        properties.setMusicDir(musicDir.toString());
        properties.setDataDir(dataDir.toString());
        scanner = new MusicScanner(properties);
    }

    @Test
    @DisplayName("子文件夹是板块，空板块和隐藏目录不出现")
    void shouldScanBoards() {
        MusicLibrary library = scanner.scan();

        assertThat(library.boards()).extracting(Board::name)
                .containsExactlyInAnyOrder("华语经典", "动漫歌曲");
        assertThat(library.totalSongs()).isEqualTo(4);
    }

    @Test
    @DisplayName("文件名按「歌名 - 歌手」拆分，扩展名不区分大小写")
    void shouldParseTitleAndArtist() {
        MusicLibrary library = scanner.scan();
        Board board = library.board("华语经典").orElseThrow();

        Song qilixiang = board.songs().stream().filter(s -> s.title().equals("七里香")).findFirst().orElseThrow();
        assertThat(qilixiang.artist()).isEqualTo("周杰伦");
        assertThat(qilixiang.fileName()).isEqualTo("七里香 - 周杰伦.mp3");

        Song yeqv = board.songs().stream().filter(s -> s.title().equals("夜曲")).findFirst().orElseThrow();
        assertThat(yeqv.artist()).isEqualTo("周杰伦");
    }

    @Test
    @DisplayName("第三段是年代时，歌名/歌手不会被年份污染")
    void shouldParseEraSegment() {
        MusicLibrary library = scanner.scan();
        Board board = library.board("华语经典").orElseThrow();

        Song qingtian = board.songs().stream().filter(s -> s.title().equals("晴天")).findFirst().orElseThrow();
        assertThat(qingtian.artist()).isEqualTo("周杰伦");
        assertThat(qingtian.eraCode()).isEqualTo("00s");
        assertThat(qingtian.eraLabel()).isEqualTo("00年代");
        assertThat(qingtian.hasEra()).isTrue();

        Song qilixiang = board.songs().stream().filter(s -> s.title().equals("七里香")).findFirst().orElseThrow();
        assertThat(qilixiang.eraCode()).isNull();
    }

    @Test
    @DisplayName("没有分隔符时整个文件名当歌名")
    void shouldFallbackWhenNoSeparator() {
        MusicLibrary library = scanner.scan();
        Board board = library.board("动漫歌曲").orElseThrow();

        assertThat(board.songs()).hasSize(1);
        Song song = board.songs().get(0);
        assertThat(song.title()).isEqualTo("only title");
        assertThat(song.artist()).isEmpty();
        assertThat(song.eraCode()).isNull();
    }

    @Test
    @DisplayName("音频地址是相对路径，中文按 URL 编码")
    void shouldBuildRelativeEncodedAudioUrl() {
        MusicLibrary library = scanner.scan();
        Song song = library.board("华语经典").orElseThrow().songs().stream()
                .filter(s -> s.title().equals("七里香")).findFirst().orElseThrow();

        assertThat(song.audioUrl()).startsWith("music/");
        assertThat(song.audioUrl()).doesNotContain("http");
        assertThat(song.audioUrl()).contains("%E4%B8%83%E9%87%8C%E9%A6%99");
        assertThat(song.audioUrl()).endsWith(".mp3");
    }

    @Test
    @DisplayName("题库目录不存在时自动创建，返回空板块列表")
    void shouldHandleMissingMusicDir() {
        AppProperties properties = new AppProperties();
        properties.setMusicDir(tempDir.resolve("不存在的目录").toString());
        properties.setDataDir(tempDir.resolve("data").toString());

        MusicLibrary library = new MusicScanner(properties).scan();

        assertThat(library.boards()).isEmpty();
        assertThat(tempDir.resolve("不存在的目录")).exists();
    }
}
