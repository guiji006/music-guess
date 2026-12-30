package com.guesssong.catalog;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.guesssong.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;

/**
 * 扫描 music/ 目录：每个一级子文件夹是一个板块，里面的音频文件是题目。
 * 文件名约定「歌名 - 歌手.mp3」或「歌名 - 歌手 - 年代.mp3」。
 */
@Component
public class MusicScanner {

    private static final Logger log = LoggerFactory.getLogger(MusicScanner.class);

    /** 支持的音频扩展名（小写） */
    private static final Set<String> AUDIO_EXTENSIONS = Set.of("mp3", "wav", "m4a", "ogg");

    /** 歌词文件扩展名（小写） */
    private static final String LRC_EXTENSION = "lrc";

    /** 文件名里的分隔符：「空格 + 减号 + 空格」 */
    private static final String SEPARATOR = " - ";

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

        Map<String, List<LyricLine>> lyricsByFile = new LinkedHashMap<>();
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
                    List<Song> songs = scanSongs(entry, name, lyricsByFile);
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

        MusicLibrary library = new MusicLibrary(boards, lyricsByFile);
        String summary = library.boards().size() + " 个板块 / " + library.totalSongs() + " 首歌"
                + " / 带歌词 " + library.totalLyricSongs() + " 首";
        String message = "题库扫描完成：" + summary + "（" + root + "）";
        if (!summary.equals(lastSummary)) {
            lastSummary = summary;
            log.info(message);
        } else {
            log.debug(message);
        }
        return library;
    }

    private List<Song> scanSongs(Path boardDir, String boardName, Map<String, List<LyricLine>> lyricsByFile) {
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

                ParsedName parsed = parseName(base);
                if (parsed == null) {
                    continue;
                }
                boolean hasLyrics = loadLyrics(lyricsByFile, boardDir, base, fileName);
                songs.add(new Song(boardName, boardName, fileName, parsed.title(), parsed.artist(),
                        parsed.eraCode(), parsed.eraLabel(), audioUrl(boardName, fileName), hasLyrics));
            }
        } catch (IOException e) {
            log.warn("读取板块目录失败 {}：{}", boardDir, e.getMessage());
        }

        Collator collator = Collator.getInstance(Locale.CHINA);
        collator.setStrength(Collator.PRIMARY);
        songs.sort(Comparator.comparing(Song::title, collator).thenComparing(Song::fileName));
        return songs;
    }

    /**
     * 找同目录下与音频同名的 .lrc 歌词文件，解析出可用的出题唱段才算「带歌词」。
     */
    private boolean loadLyrics(Map<String, List<LyricLine>> lyricsByFile, Path boardDir, String base, String fileName) {
        Path lrc = boardDir.resolve(base + "." + LRC_EXTENSION);
        if (!Files.isRegularFile(lrc)) {
            return false;
        }
        try {
            List<LyricLine> lines = LrcParser.parse(Files.readString(lrc, StandardCharsets.UTF_8));
            if (!ChorusFinder.locateAll(lines).isEmpty()) {
                lyricsByFile.put(fileName, lines);
                return true;
            }
        } catch (IOException e) {
            log.warn("读取歌词文件失败 {}：{}", lrc, e.getMessage());
        }
        return false;
    }

    /**
     * 「歌名 - 歌手」或「歌名 - 歌手 - 年代」。
     * 最后一段能解析成年代时作为年代，第一段是歌名，中间全部拼回歌手
     * （这样歌手里带「 - 」也不会被截断）。
     */
    static ParsedName parseName(String base) {
        List<String> parts = new ArrayList<>(Arrays.stream(base.split(java.util.regex.Pattern.quote(SEPARATOR)))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .toList());
        if (parts.isEmpty()) {
            return null;
        }

        String eraCode = null;
        String eraLabel = null;
        if (parts.size() >= 3) {
            Optional<EraBucket> era = EraParser.parse(parts.get(parts.size() - 1));
            if (era.isPresent()) {
                eraCode = era.get().code();
                eraLabel = era.get().label();
                parts.remove(parts.size() - 1);
            }
        }

        String title = parts.get(0);
        String artist = parts.size() > 1
                ? String.join(SEPARATOR, parts.subList(1, parts.size()))
                : "";
        return new ParsedName(title, artist, eraCode, eraLabel);
    }

    record ParsedName(String title, String artist, String eraCode, String eraLabel) {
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
