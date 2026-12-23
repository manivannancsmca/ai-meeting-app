package com.nibe.meeting.insight;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DueDatesTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            by tomorrow                | 2026-12-23
            this afternoon             | 2026-12-22
            by Friday                  | 2026-12-25
            on Tuesday                 | 2026-12-29
            by the 18th of January     | 2027-01-18
            December 24                | 2026-12-24
            on 3 March 2027            | 2027-03-03
            by 2027-02-01              | 2027-02-01
            within two weeks           | 2027-01-05
            by the end of the month    | 2026-12-31
            """)
    void readsClearDeadlines(String words, LocalDate expected) {
        assertThat(DueDates.parse(words, LocalDate.of(2026, 12, 22))).isEqualTo(expected); // a Tuesday
    }

    @ParameterizedTest
    @CsvSource({"next Friday", "before the holidays", "soon", "after Monday", "maybe tomorrow", "31 February", "the day after tomorrow", "ASAP"})
    void doesNotGuess(String words) {
        assertThat(DueDates.parse(words, LocalDate.of(2026, 12, 22))).isNull();
    }
}
