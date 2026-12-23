package com.nibe.meeting.llm;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class PersonalDataTest {

    private static final List<String> NAMES = List.of("Ana Silva", "Ana Costa", "Will O'Brien", "Speaker 1", "سالم الحارثي", "Anna-Lena Groß");

    @Test
    void hidesNamesButKeepsWhoIsWho() {
        assertThat(mask("Ana Silva: I agree with Ana Costa.")).isEqualTo("PERSON_1 SURNAME_1: I agree with PERSON_1 SURNAME_2.");
        assertThat(mask("Will will ask ANA's team. Anas Vorschlag")).isEqualTo("PERSON_2 will ask PERSON_1's team. PERSON_1s Vorschlag");
        assertThat(mask("Speaker 1: Anna-Lena Groß, O'Brien")).isEqualTo("Speaker 1: PERSON_4-SURNAME_5 SURNAME_6, O'SURNAME_3");
        assertThat(mask("قال سالم نعم")).isEqualTo("قال PERSON_3 نعم");
        assertThat(mask("Anagram, Maria")).isEqualTo("Anagram, Maria"); // nobody entered Maria
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "ana.silva+x@mail.example.com", "+968 9123 4567", "9123 4567", "91234567", "(0711) 123456", "0711/1234567", "01 23 45 67 89",
        "4111 1111 1111 1111", "4111-1111-1111-1111", "123-45-6789", "DE89 3704 0044 0532 0130 00", "DE89370400440532013000"
    })
    void hidesAddressesAndNumbers(String value) {
        String masked = mask("Use " + value + " from 23.12.2026, please.");
        assertThat(masked).matches("Use (EMAIL|NUMBER|ACCOUNT)_1 from 23\\.12\\.2026, please\\.");
        assertThat(mask("Use " + value + ".")).matches("Use (EMAIL|NUMBER|ACCOUNT)_1\\.");
        assertThat(mask(value + " 2026-12-23")).matches("(EMAIL|NUMBER|ACCOUNT)_1 2026-12-23");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "[12] We meet on 2026-12-23 at 10:30.", "From 01.12.2026 to 5/1/2027", "The budget is $12,000 or 1.000.000 euros.",
        "It costs $1500000.", "Between 2025 and 2026, 2025-2026, 2025 2026", "Version 1.2.3 has 240 tests, 12 failed."
    })
    void keepsDatesAndAmounts(String text) {
        assertThat(mask(text)).isEqualTo(text);
    }

    @Test
    void theAnswerGetsTheRealValuesBack() {
        PersonalData data = new PersonalData("Dan \"D\" Fox: write to dan@example.com or 91234567", List.of("Dan \"D\" Fox"));
        assertThat(data.text()).doesNotContain("Dan").doesNotContain("Fox").doesNotContain("dan@").doesNotContain("9123");
        assertThat(data.restore("{\"text\":\"person_1 SURNAME_1's EMAIL_1, NUMBER_1, PERSON_9\"}"))
                .isEqualTo("{\"text\":\"Dan Fox's dan@example.com, 91234567, PERSON_9\"}");

        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            many.append("user").append(i).append("@example.com ");
        }
        PersonalData emails = new PersonalData(many.toString(), List.of());
        assertThat(emails.restore(emails.text())).isEqualTo(many.toString()); // EMAIL_1 is not the beginning of EMAIL_12
    }

    @Test
    void restoredAnswersStayValidJson() {
        PersonalData data = new PersonalData("x", List.of("Quote"));
        assertThat(new JsonMapper().readTree(data.restore("{\"a\":\"PERSON_1\"}")).path("a").asString()).isEqualTo("Quote");
    }

    private static String mask(String text) {
        return new PersonalData(text, NAMES).text();
    }
}
