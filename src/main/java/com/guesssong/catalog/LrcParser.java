package com.guesssong.catalog;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析 LRC 歌词文本。支持 [mm:ss.xx]、[mm:ss]、[hh:mm:ss.xx] 时间戳、
 * 一行多个时间戳（译为多行）、[offset:±毫秒] 整体偏移、无时间戳的元数据/注释行跳过。
 */
public final class LrcParser {

    /** [mm:ss.xx]、[mm:ss]、[hh:mm:ss.xx]（小时分支用于超长歌曲） */
    private static final Pattern TIMESTAMP = Pattern.compile(
            "\\[(?:(\\d{1,2}):(\\d{1,2}):(\\d{1,2})(?:[.:](\\d{1,3}))?|(\\d{1,2}):(\\d{1,2})(?:[.:](\\d{1,3}))?)\\]");

    /**
     * 歌词文件开头/结尾常见带时间戳的词曲作者、制作、版权等说明行（如「作词 : 林夕」），
     * 它们不是歌词，不能拿来出题。这里只看冒号前的前缀是否含这些关键词。
     */
    private static final Pattern CREDIT_LABEL = Pattern.compile(
            "作词|作詞|作曲|编曲|編曲|编配|制作|製作|监制|監製|出品|发行|發行|统筹|統籌|策划|策劃|混音|母带|母帶"
                    + "|录音|錄音|和声|和聲|和音|合声|合聲|吉他|贝斯|貝斯|鼓|弦乐|弦樂|钢琴|鋼琴|键盘|鍵盤|口琴|二胡|陶笛"
                    + "|大提琴|小提琴|中提琴|人声|人聲|音频|音頻|后期|後期|宣发|版权|版權|主唱|原唱|原曲|合唱|幕后|幕後"
                    + "|Rap|Producer|Produced|Arranger|Arragement|Arrangement|Mixing|Mastering|Mastered|Recorded"
                    + "|Recording|Vocals|Vocal|Guitar|Bass|Drums|Drum|Piano|Keyboards|Keyboard|Strings|Written|Engineer"
                    + "|Studio|Designer|Design|Artwork|Publisher|Production|Program|Percussion|Harmony|Hormony|Backing"
                    + "|Musicians|Loop|Sound Produce|OP|SP|词|詞|曲|演唱|配唱|伴奏|指导|总监|協力|协力|行政|翻译|宣傳|宣传"
                    + "|录制|錄製|工程师|工程師|编程|編程|编辑|編輯|填词|填詞");

    private LrcParser() {
    }

    /**
     * @return 按时间升序的歌词行；内容为空或无法解析时返回空列表
     */
    public static List<LyricLine> parse(String content) {
        if (content == null || content.isBlank()) {
            return List.of();
        }
        List<LyricLine> lines = new ArrayList<>();
        long offsetMs = 0L;
        for (String rawLine : content.split("\\R")) {
            String line = rawLine.trim();
            if (line.startsWith("\uFEFF")) {
                line = line.substring(1).trim();
            }
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("[offset:")) {
                int end = line.indexOf(']');
                if (end > 0) {
                    try {
                        offsetMs = Long.parseLong(line.substring("[offset:".length(), end).trim());
                    } catch (NumberFormatException ignored) {
                        // 非法 offset 忽略
                    }
                }
                continue;
            }
            Matcher matcher = TIMESTAMP.matcher(line);
            List<Long> times = new ArrayList<>();
            int lastEnd = 0;
            while (matcher.find()) {
                // 时间戳必须连续出现在行首，中间不能夹文本
                if (matcher.start() != lastEnd) {
                    break;
                }
                times.add(toMillis(matcher));
                lastEnd = matcher.end();
            }
            if (times.isEmpty()) {
                continue; // 无时间戳的元数据/注释行
            }
            String text = lyricText(line.substring(lastEnd));
            if (text == null) {
                continue;
            }
            for (long time : times) {
                lines.add(new LyricLine(Math.max(0L, time + offsetMs), text));
            }
        }
        lines.sort(Comparator.comparingLong(LyricLine::timeMs));
        return List.copyOf(lines);
    }

    /**
     * 把带时间戳的原始文本整理成可出题的歌词：丢掉制作人员/版权信息行，丢掉只有
     * 「男 :」「合 :」这类演唱者标签的行，并去掉「汪：摘一颗苹果」前面的演唱者前缀。
     *
     * @return 整理后的歌词文本；这一行不是歌词时返回 null
     */
    private static String lyricText(String raw) {
        String text = raw.trim();
        if (text.isEmpty()) {
            return null;
        }
        if (isIsrcLine(text)) {
            return null; // 「ISRC TW-A45-00-653-01」这类唱片编码，不是歌词
        }
        int colon = firstColon(text);
        if (colon >= 0) {
            String label = text.substring(0, colon).trim();
            String rest = text.substring(colon + 1).trim();
            if (rest.isEmpty()) {
                return null; // 「男 :」「合 :」这类只有演唱者标签、没有歌词内容的行
            }
            if (!label.isEmpty() && CREDIT_LABEL.matcher(label).find()) {
                return null; // 作词/作曲/编曲/制作人/录音室……不是歌词
            }
            if (isSpeakerLabel(label)) {
                return rest; // 「汪：摘一颗苹果」→「摘一颗苹果」
            }
        }
        return text;
    }

    /** 唱片编码行（通常是「ISRC TW-A45-00-653-01」），只在结尾或开头出现，不能当成歌词正文。 */
    private static boolean isIsrcLine(String text) {
        String upper = text.toUpperCase(java.util.Locale.ROOT);
        return upper.startsWith("ISRC ") || upper.startsWith("ISRC:") || upper.startsWith("ISRC：");
    }

    private static int firstColon(String text) {
        int full = text.indexOf('：');
        int half = text.indexOf(':');
        if (full < 0) {
            return half;
        }
        return half < 0 ? full : Math.min(full, half);
    }

    /** 「汪」「合」「BY2」「伊西永藏+付小墨」这类短名字（只有字母数字、汉字、+、&）才算演唱者标签。 */
    private static boolean isSpeakerLabel(String label) {
        if (label.isEmpty() || label.length() > 16) {
            return false;
        }
        for (int i = 0; i < label.length(); i++) {
            char c = label.charAt(i);
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                return false;
            }
            if (!(Character.isLetterOrDigit(c) || c == '+' || c == '&')) {
                return false;
            }
        }
        return true;
    }

    private static long toMillis(Matcher matcher) {
        long millis = 0L;
        if (matcher.group(1) != null) {
            // hh:mm:ss.xx
            millis += Long.parseLong(matcher.group(1)) * 3_600_000L;
            millis += Long.parseLong(matcher.group(2)) * 60_000L;
            millis += Long.parseLong(matcher.group(3)) * 1_000L;
            millis += fractionMillis(matcher.group(4));
            return millis;
        }
        // mm:ss.xx
        millis += Long.parseLong(matcher.group(5)) * 60_000L;
        millis += Long.parseLong(matcher.group(6)) * 1_000L;
        millis += fractionMillis(matcher.group(7));
        return millis;
    }

    private static long fractionMillis(String fraction) {
        if (fraction == null) {
            return 0L;
        }
        return switch (fraction.length()) {
            case 1 -> Long.parseLong(fraction) * 100L;
            case 2 -> Long.parseLong(fraction) * 10L;
            default -> Long.parseLong(fraction);
        };
    }
}
