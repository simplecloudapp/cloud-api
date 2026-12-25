package app.simplecloud.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CloudApiOptionsTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"not a url", "ftp://localhost", "https://localhost:65536",
            "https://controller.example ", "http://localhost:8080 "})
    void buildingOptionsRejectsAnInvalidControllerUrl(String url) {
        CloudApiOptions.Builder builder = CloudApiOptions.builder().controllerUrl(url);

        assertThrows(IllegalArgumentException.class, builder::build);
    }

    @Test
    void onlyTheFinalControllerUrlIsValidatedAndItIsKeptAsProvided() {
        String url = "https://controller.example:443/cloud";
        CloudApiOptions options = CloudApiOptions.builder()
                .controllerUrl("not a url")
                .controllerUrl(url)
                .build();

        assertEquals(url, options.getControllerUrl());
    }
}
