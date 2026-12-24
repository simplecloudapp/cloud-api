package app.simplecloud.api.internal.web;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.group.GroupServerType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FilterChecksTest {

    private static final String ID = "0A000000-0000-4000-8000-00000000030f";

    @ParameterizedTest
    @ValueSource(strings = {"lobby", "lobby-1", "my lobby", "my\u00A0lobby", "lob\tby"})
    void acceptsNames(String name) {
        assertEquals(name, FilterChecks.requireName("group name", name));
        FilterChecks.checkNames("group name", List.of(name));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "\t", ",", "lobby,game", "lobby,", " lobby", "lobby ", "lobby\n", "\u2003lobby",
            "\u00A0lobby", "lobby\u202F", "\u001Flobby", "\u0085lobby", "lob\u0000by", "lobby\u007F"})
    void rejectsNamesThatTheControllerWouldReadDifferently(String name) {
        assertRejected(() -> FilterChecks.requireName("group name", name));
        assertRejected(() -> FilterChecks.checkNames("group name", Arrays.asList("lobby", name)));
    }

    @Test
    void onlyAFilterForSeveralNamesSuggestsToSeparateThem() {
        String list = assertRejected(() -> FilterChecks.checkNames("group tag", List.of("eu,us")));
        String single = assertRejected(() -> FilterChecks.requireName("group tag", "eu,us"));

        assertEquals("group tag \"eu,us\" contains a comma; pass several group tags as separate values", list);
        assertEquals("group tag \"eu,us\" contains a comma", single);
    }

    @Test
    void acceptsIds() {
        FilterChecks.checkId("group ID", ID);
        FilterChecks.checkIds("group ID", List.of(ID));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "lobby", "1-2-3-4-5", "0a000000000040008000000000000302", " " + ID, ID + "," + ID})
    void rejectsOtherIds(String id) {
        assertRejected(() -> FilterChecks.checkId("group ID", id));
        assertRejected(() -> FilterChecks.checkIds("group ID", List.of(ID, id)));
    }

    @Test
    void rejectsNullInLists() {
        assertRejected(() -> FilterChecks.checkIds("group ID", Arrays.asList(ID, null)));
        assertRejected(() -> FilterChecks.checkNoNulls("numerical ID", Arrays.asList(1, null)));
        assertRejected(() -> FilterChecks.checkKnown(
                "type", Arrays.asList(GroupServerType.PROXY, null), GroupServerType.UNKNOWN_SERVER));
    }

    @Test
    void rejectsThePlaceholderForUnknownValues() {
        FilterChecks.checkKnown("type", GroupServerType.PROXY, GroupServerType.UNKNOWN_SERVER);

        assertRejected(() -> FilterChecks.checkKnown(
                "type", GroupServerType.UNKNOWN_SERVER, GroupServerType.UNKNOWN_SERVER));
        assertRejected(() -> FilterChecks.checkKnown(
                "type", List.of(GroupServerType.UNKNOWN_SERVER), GroupServerType.UNKNOWN_SERVER));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 500})
    void acceptsLimits(int limit) {
        FilterChecks.checkLimit(limit);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 501})
    void rejectsOtherLimits(int limit) {
        assertRejected(() -> FilterChecks.checkLimit(limit));
    }

    @Test
    void rejectsValuesThatAreNotAllowed() {
        FilterChecks.checkOneOf("sort order", "asc", List.of("asc", "desc"));

        String rejection = assertRejected(() -> FilterChecks.checkOneOf("sort order", "ASC", List.of("asc", "desc")));

        assertEquals("sort order \"ASC\" is unknown; use one of asc, desc", rejection);
    }

    @Test
    void acceptsFiltersThatAreNotSet() {
        FilterChecks.checkNames("group name", null);
        FilterChecks.checkId("group ID", null);
        FilterChecks.checkIds("group ID", null);
        FilterChecks.checkKnown("type", (List<GroupServerType>) null, GroupServerType.UNKNOWN_SERVER);
        FilterChecks.checkKnown("type", (GroupServerType) null, GroupServerType.UNKNOWN_SERVER);
        FilterChecks.checkNoNulls("numerical ID", null);
        FilterChecks.checkLimit(null);
        FilterChecks.checkOneOf("sort order", null, List.of("asc", "desc"));
    }

    private static String assertRejected(Executable check) {
        CloudApiException rejection = assertThrows(CloudApiException.class, check);
        assertEquals(CloudApiException.Reason.INVALID_REQUEST, rejection.getReason());
        return rejection.getMessage();
    }
}
