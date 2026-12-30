package com.guesssong.catalog;

/**
 * 一行带时间戳的歌词。
 */
public record LyricLine(long timeMs, String text) {
}