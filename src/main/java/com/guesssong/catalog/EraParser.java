package com.guesssong.catalog;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析文件名第三段里的年代：1998、2005、90s、1990s 都可以。
 */
public final class EraParser {

    private static final Pattern YEAR = Pattern.compile("^(\\d{4})$");
    private static final Pattern SHORT_DECADE = Pattern.compile("^(80|90|00|10|20)s$");
    private static final Pattern LONG_DECADE = Pattern.compile("^(\\d{4})s$");

    private EraParser() {
    }

    public static Optional<EraBucket> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String token = raw.trim().toLowerCase().replace(" ", "");
        if (token.isEmpty()) {
            return Optional.empty();
        }

        Matcher yearMatcher = YEAR.matcher(token);
        if (yearMatcher.matches()) {
            return EraBucket.fromYear(Integer.parseInt(yearMatcher.group(1)));
        }

        if (SHORT_DECADE.matcher(token).matches()) {
            return EraBucket.fromCode(token);
        }

        Matcher longDecadeMatcher = LONG_DECADE.matcher(token);
        if (longDecadeMatcher.matches()) {
            int startYear = Integer.parseInt(longDecadeMatcher.group(1));
            if (startYear % 10 == 0) {
                return EraBucket.fromYear(startYear);
            }
        }
        return Optional.empty();
    }
}
