package com.guesssong.catalog;

import java.util.List;
import java.util.Optional;

/**
 * 猜年代模式的五个年代段。
 */
public enum EraBucket {

    E80S("80s", "80年代", 1980),
    E90S("90s", "90年代", 1990),
    E00S("00s", "00年代", 2000),
    E10S("10s", "10年代", 2010),
    E20S("20s", "20年代", 2020);

    private final String code;
    private final String label;
    private final int startYear;

    EraBucket(String code, String label, int startYear) {
        this.code = code;
        this.label = label;
        this.startYear = startYear;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    public int startYear() {
        return startYear;
    }

    public int endYear() {
        return startYear + 9;
    }

    public static Optional<EraBucket> fromYear(int year) {
        for (EraBucket bucket : values()) {
            if (year >= bucket.startYear && year <= bucket.endYear()) {
                return Optional.of(bucket);
            }
        }
        return Optional.empty();
    }

    public static Optional<EraBucket> fromCode(String code) {
        if (code == null) {
            return Optional.empty();
        }
        String normalized = code.trim().toLowerCase();
        for (EraBucket bucket : values()) {
            if (bucket.code.equals(normalized)) {
                return Optional.of(bucket);
            }
        }
        return Optional.empty();
    }

    public static List<EraBucket> all() {
        return List.of(values());
    }

    public static List<String> codes() {
        return all().stream().map(EraBucket::code).toList();
    }
}
