package com.guesssong;

import com.guesssong.catalog.EraBucket;
import com.guesssong.catalog.EraParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EraParserTest {

    @Test
    @DisplayName("四位年份按十年段归档")
    void shouldParseYear() {
        assertThat(EraParser.parse("1998")).contains(EraBucket.E90S);
        assertThat(EraParser.parse("1980")).contains(EraBucket.E80S);
        assertThat(EraParser.parse("2000")).contains(EraBucket.E00S);
        assertThat(EraParser.parse("2010")).contains(EraBucket.E10S);
        assertThat(EraParser.parse("2024")).contains(EraBucket.E20S);
    }

    @Test
    @DisplayName("90s / 1990s 两种写法都支持")
    void shouldParseDecade() {
        assertThat(EraParser.parse("90s")).contains(EraBucket.E90S);
        assertThat(EraParser.parse("00s")).contains(EraBucket.E00S);
        assertThat(EraParser.parse("10s")).contains(EraBucket.E10S);
        assertThat(EraParser.parse("20s")).contains(EraBucket.E20S);
        assertThat(EraParser.parse("1990s")).contains(EraBucket.E90S);
        assertThat(EraParser.parse(" 2010S ")).contains(EraBucket.E10S);
    }

    @Test
    @DisplayName("1980 以前、2029 以后和普通文字都算无年代数据")
    void shouldRejectOutOfRange() {
        assertThat(EraParser.parse("1979")).isEmpty();
        assertThat(EraParser.parse("2031")).isEmpty();
        assertThat(EraParser.parse("Live")).isEmpty();
        assertThat(EraParser.parse("")).isEmpty();
        assertThat(EraParser.parse(null)).isEmpty();
    }
}
