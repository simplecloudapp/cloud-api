package app.simplecloud.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;

class CloudApiOptionsTest {

    private static final Duration DEFAULT = Duration.ofSeconds(30);

    @ParameterizedTest
    @CsvSource({"500ms, PT0.5S", "45s, PT45S", "2m, PT2M", "1H, PT1H", "' PT10S ', PT10S"})
    void durationsAreParsedInShortAndIsoForm(String raw, Duration expected) {
        assertEquals(expected, CloudApiOptions.parseDuration(raw, DEFAULT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"30sec", "-PT5S", "99999999999999999999s", "9999999999999999h"})
    void invalidDurationsFallBackToTheDefault(String raw) {
        assertEquals(DEFAULT, CloudApiOptions.parseDuration(raw, DEFAULT));
    }
}
