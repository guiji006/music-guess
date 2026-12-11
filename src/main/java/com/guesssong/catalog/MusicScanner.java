package com.guesssong.catalog;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.guesssong.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;

/**
 * 扫描 music/ 目录：每个一级子文件夹是一个板块，里面的音频文件是题目。
 * 文件名约定「歌名 - 歌手.mp3」，分隔符是「空格 + 减号 + 空格」。
 */
@Component
public class MusicScanner {

    private static final Logger log = LoggerFactory.getLogger(MusicScanner.class);

    /** 支持的音频扩展名（小写） */
    private static final Set<String> AUDIO_EXTENSIONS = Set.of("mp3", "wav", "m4a", "ogg");

    /** 文件名里的「歌名 - 歌手」分隔符 */
    private static final String TITLE_ARTIST_SEPARATOR = " - ";

    private final AppProperties properties;
    private volatile String lastSummary;

    public MusicScanner(AppProperties properties) {
        this.properties = properties;
    }

    public synchronized MusicLibrary scan() {
        Path root = musicRoot();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            log.warn("无法创建题库目录 {}：{}", root, e.getMessage());
        }

        List<Board> boards = new ArrayList<>();
        if (Files.isDirectory(root)) {
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(root)) {
                for (Path entry : entries) {
                    if (!Files.isDirectory(entry)) {
                        continue;
                    }
                    String name = entry.getFileName().toString();
                    if (name.startsWith(".")) {
                        continue;
                    }
                    List<Song> songs = scanSongs(entry, name);
                    if (!songs.isEmpty()) {
                        boards.add(new Board(name, name, songs));
                    } else {
                        log.debug("板块「{}」没有可用音频，已跳过", name);
                    }
                }
            } catch (IOException e) {
                log.warn("扫描题库失败 {}：{}", root, e.getMessage());
            }
        }

        Collator collator = Collator.getInstance(Locale.CHINA);
        collator.setStrength(Collator.PRIMARY);
        boards.sort(Comparator.comparing(Board::name, collator));

        MusicLibrary library = new MusicLibrary(boards);
        String summary = library.boards().size() + " 个板块 / " + library.totalSongs() + " 首歌";
        String message = "题库扫描完成：" + summary + "（" + root + "）";
        if (!summary.equals(lastSummary)) {
            lastSummary = summary;
            log.info(message);
        } else {
            log.debug(message);
        }
        return library;
    }

    private List<Song> scanSongs(Path boardDir, String boardName) {
        List<Song> songs = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(boardDir)) {
            for (Path file : files) {
                if (!Files.isRegularFile(file)) {
                    continue;
                }
                String fileName = file.getFileName().toString();
                if (fileName.startsWith(".") || fileName.startsWith("~$")) {
                    continue;
                }
                String extension = extensionOf(fileName);
                if (!AUDIO_EXTENSIONS.contains(extension)) {
                    continue;
                }
                String base = fileName.substring(0, fileName.length() - extension.length() - 1).trim();
                if (base.isEmpty()) {
                    continue;
                }

                String title = base;
                String artist = "";
                int separator = base.lastIndexOf(TITLE_ARTIST_SEPARATOR);
                if (separator > 0) {
                    String parsedTitle = base.substring(0, separator).trim();
                    String parsedArtist = base.substring(separator + TITLE_ARTIST_SEPARATOR.length()).trim();
                    if (!parsedTitle.isEmpty()) {
                        title = parsedTitle;
                        artist = parsedArtist;
                    }
                }

                songs.add(new Song(boardName, boardName, fileName, title, artist, audioUrl(boardName, fileName)));
            }
        } catch (IOException e) {
            log.warn("读取板块目录失败 {}：{}", boardDir, e.getMessage());
        }

        Collator collator = Collator.getInstance(Locale.CHINA);
        collator.setStrength(Collator.PRIMARY);
        songs.sort(Comparator.comparing(Song::title, collator).thenComparing(Song::fileName));
        return songs;
    }

    private String audioUrl(String boardName, String fileName) {
        return "music/"
                + UriUtils.encodePathSegment(boardName, StandardCharsets.UTF_8) + "/"
                + UriUtils.encodePathSegment(fileName, StandardCharsets.UTF_8);
    }

    private String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot <= 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public Path musicRoot() {
        return Paths.get(properties.getMusicDir()).toAbsolutePath().normalize();
    }

    public Path dataRoot() {
        return Paths.get(properties.getDataDir()).toAbsolutePath().normalize();
    }
}
