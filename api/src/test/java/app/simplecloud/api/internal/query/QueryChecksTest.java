package app.simplecloud.api.internal.query;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QueryChecksTest {

    @Test
    void aNullQueryStaysDistinctFromAnEmptyQuery() {
        assertNull(ServerFilters.copyOf(null));
        assertNull(GroupFilters.copyOf(null));
        assertNull(PersistentServerFilters.copyOf(null));
        assertNotNull(ServerFilters.copyOf(ServerQuery.create()));
        assertNotNull(GroupFilters.copyOf(GroupQuery.create()));
        assertNotNull(PersistentServerFilters.copyOf(PersistentServerQuery.create()));
    }

    @Test
    void filtersKeepAnImmutableCopyOfTheFirstTagsReadFromTheQuery() {
        PersistentServerQuery query = new PersistentServerQuery() {
            private int reads;

            @Override
            public List<String> getTags() {
                reads++;
                return reads == 1 ? super.getTags() : List.of("hub,game");
            }
        };
        query.filterByTags("hub");

        PersistentServerFilters filters = PersistentServerFilters.copyOf(query);
        query.filterByTags("game");

        assertEquals(List.of("hub"), filters.tags());
        assertThrows(UnsupportedOperationException.class, filters.tags()::clear);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "0a000000-0000-4000-8000-000000000302",
            "0A000000-0000-4000-8000-00000000030F",
            "00000000-0000-0000-0000-000000000000"
    })
    void anIdInTheUsualFormPasses(String id) {
        assertDoesNotThrow(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupId(id)));
        assertDoesNotThrow(() -> ServerFilters.copyOf(ServerQuery.create().filterByPersistentServerId(id)));
        assertDoesNotThrow(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerhostId(id)));
        assertDoesNotThrow(() -> PersistentServerFilters.copyOf(PersistentServerQuery.create().filterByServerhostId(id)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "lobby",
            "1-2-3-4-5",
            "0a000000000040008000000000000302",
            "0a000000_0000_4000_8000_000000000302",
            " 0a000000-0000-4000-8000-000000000302",
            "0a000000-0000-4000-8000-00000000030",
            "0a000000-0000-4000-8000-0000000003020",
            "0g000000-0000-4000-8000-000000000302",
            "0a000000-0000-4000-8000-000000000302,05000000-0000-4000-8000-000000000304"
    })
    void anIdInAnyOtherFormIsRefused(String id) {
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupId(id)));
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByPersistentServerId(id)));
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerhostId(id)));
        assertRefused(() -> PersistentServerFilters.copyOf(PersistentServerQuery.create().filterByServerhostId(id)));
    }

    @Test
    void aNullInAnyListIsRefused() {
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupId((String) null)));
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupName("lobby", null)));
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupTags((String) null)));
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByState(ServerState.AVAILABLE, null)));
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupType((GroupServerType) null)));
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByNumericalId(1, null)));
        assertRefused(() -> PersistentServerFilters.copyOf(PersistentServerQuery.create().filterByTags((String) null)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"lobby", "Lobby", "lobby-1", "my lobby", "my\u00A0lobby", "lob\tby", "lobby-0"})
    void validNamesAndTagsPass(String name) {
        assertDoesNotThrow(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupName(name)));
        assertDoesNotThrow(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupTags(name)));
        assertDoesNotThrow(() -> GroupFilters.copyOf(GroupQuery.create().filterByTag(name)));
        assertDoesNotThrow(() -> PersistentServerFilters.copyOf(PersistentServerQuery.create().filterByTags(name)));
        assertDoesNotThrow(() -> QueryChecks.checkGroupName(name));
        assertDoesNotThrow(() -> QueryChecks.checkPersistentServerName(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t", ",", "lobby,bedwars", "lobby,", " lobby", "lobby ", "lobby\n", "\u2003lobby",
            "\u00A0lobby", "lobby\u202F", "\u2007lobby", "\u001Flobby", "\u0085lobby", "lobby\u0000", "lob\u0000by", "\u0007lobby", "lobby\u007F"})
    void invalidNamesAndTagsAreRefused(String name) {
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupName(name)));
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupTags(name)));
        assertRefused(() -> GroupFilters.copyOf(GroupQuery.create().filterByTag(name)));
        assertRefused(() -> PersistentServerFilters.copyOf(PersistentServerQuery.create().filterByTags(name)));
        assertRefused(() -> QueryChecks.checkGroupName(name));
        assertRefused(() -> QueryChecks.checkPersistentServerName(name));
    }

    @Test
    void aNullNameIsRefusedAndOneBadNameAmongGoodOnesIsRefused() {
        assertRefused(() -> QueryChecks.checkGroupName(null));
        assertRefused(() -> QueryChecks.checkPersistentServerName(null));
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupName("lobby", " game")));
        assertRefused(() -> PersistentServerFilters.copyOf(PersistentServerQuery.create().filterByTags("hub", "")));
    }

    @Test
    void knownStatesAndTypesPassAndThePlaceholdersAreRefused() {
        assertDoesNotThrow(() -> ServerFilters.copyOf(ServerQuery.create().filterByState(ServerState.AVAILABLE, ServerState.STOPPED)));
        assertDoesNotThrow(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupType(GroupServerType.SERVER, GroupServerType.PROXY)));
        assertDoesNotThrow(() -> GroupFilters.copyOf(GroupQuery.create().filterByType(GroupServerType.PROXY)));

        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByState(ServerState.AVAILABLE, ServerState.UNKNOWN_STATE)));
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupType(GroupServerType.UNKNOWN_SERVER)));
        assertRefused(() -> GroupFilters.copyOf(GroupQuery.create().filterByType(GroupServerType.UNKNOWN_SERVER)));
    }

    @Test
    void onlyAFilterThatTakesSeveralNamesSuggestsPassingThemSeparately() {
        CloudApiException listRefusal = assertThrows(CloudApiException.class,
                () -> ServerFilters.copyOf(ServerQuery.create().filterByServerGroupTags("hub,minigame")));
        CloudApiException singleTagRefusal = assertThrows(CloudApiException.class,
                () -> GroupFilters.copyOf(GroupQuery.create().filterByTag("hub,minigame")));
        CloudApiException lookupRefusal = assertThrows(CloudApiException.class, () -> QueryChecks.checkGroupName("lobby,game"));

        assertTrue(listRefusal.getMessage().contains("pass several"));
        assertFalse(singleTagRefusal.getMessage().contains("pass several"));
        assertFalse(lookupRefusal.getMessage().contains("pass several"));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 499, 500})
    void aLimitFrom1To500Passes(int limit) {
        assertDoesNotThrow(() -> GroupFilters.copyOf(GroupQuery.create().limit(limit)));
        assertDoesNotThrow(() -> PersistentServerFilters.copyOf(PersistentServerQuery.create().limit(limit)));
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, 501, Integer.MAX_VALUE})
    void aLimitOutside1To500IsRefused(int limit) {
        assertRefused(() -> GroupFilters.copyOf(GroupQuery.create().limit(limit)));
        assertRefused(() -> PersistentServerFilters.copyOf(PersistentServerQuery.create().limit(limit)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"created_at", "updated_at", "numerical_id", "state"})
    void aKnownSortFieldPasses(String sortField) {
        assertDoesNotThrow(() -> ServerFilters.copyOf(ServerQuery.create().sortBy(sortField)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "name", "player_count", "STATE", " state", "created_at,state"})
    void anyOtherSortFieldIsRefused(String sortField) {
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().sortBy(sortField)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"asc", "desc"})
    void ascAndDescPassAsSortOrder(String sortOrder) {
        assertDoesNotThrow(() -> ServerFilters.copyOf(ServerQuery.create().sortOrder(sortOrder)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "up", "ASC", "desc "})
    void anyOtherSortOrderIsRefused(String sortOrder) {
        assertRefused(() -> ServerFilters.copyOf(ServerQuery.create().sortOrder(sortOrder)));
    }

    @Test
    void aSortFieldAndOrderSetBackToNullPass() {
        ServerQuery query = ServerQuery.create().sortBy("state").sortOrder("desc").sortBy(null).sortOrder(null);

        assertDoesNotThrow(() -> ServerFilters.copyOf(query));
    }

    private static void assertRefused(Executable check) {
        CloudApiException refusal = assertThrows(CloudApiException.class, check);
        assertEquals(CloudApiException.Reason.INVALID_REQUEST, refusal.getReason());
    }
}
