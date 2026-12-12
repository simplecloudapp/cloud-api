package app.simplecloud.api.internal;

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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QueryChecksTest {

    @Test
    void aNullQueryAndAnEmptyQueryPass() {
        assertDoesNotThrow(() -> QueryChecks.checkServerQuery(null));
        assertDoesNotThrow(() -> QueryChecks.checkGroupQuery(null));
        assertDoesNotThrow(() -> QueryChecks.checkPersistentServerQuery(null));
        assertDoesNotThrow(() -> QueryChecks.checkServerQuery(ServerQuery.create()));
        assertDoesNotThrow(() -> QueryChecks.checkGroupQuery(GroupQuery.create()));
        assertDoesNotThrow(() -> QueryChecks.checkPersistentServerQuery(PersistentServerQuery.create()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "0a000000-0000-4000-8000-000000000302",
            "0A000000-0000-4000-8000-00000000030F",
            "00000000-0000-0000-0000-000000000000"
    })
    void anIdInTheUsualFormPasses(String id) {
        assertDoesNotThrow(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupId(id)));
        assertDoesNotThrow(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByPersistentServerId(id)));
        assertDoesNotThrow(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerhostId(id)));
        assertDoesNotThrow(() -> QueryChecks.checkPersistentServerQuery(PersistentServerQuery.create().filterByServerhostId(id)));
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
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupId(id)));
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByPersistentServerId(id)));
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerhostId(id)));
        assertRefused(() -> QueryChecks.checkPersistentServerQuery(PersistentServerQuery.create().filterByServerhostId(id)));
    }

    @Test
    void aNullInAnyListIsRefused() {
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupId((String) null)));
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupName("lobby", null)));
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupTags((String) null)));
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByState(ServerState.AVAILABLE, null)));
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupType((GroupServerType) null)));
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByNumericalId(1, null)));
        assertRefused(() -> QueryChecks.checkPersistentServerQuery(PersistentServerQuery.create().filterByTags((String) null)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"lobby", "Lobby", "lobby-1", "my lobby", "my\u00A0lobby", "lob\u0000by"})
    void aNameOrTagWithoutCommaOrOuterWhitespaceOrControlCharacterPasses(String name) {
        assertDoesNotThrow(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupName(name)));
        assertDoesNotThrow(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupTags(name)));
        assertDoesNotThrow(() -> QueryChecks.checkGroupQuery(GroupQuery.create().filterByTag(name)));
        assertDoesNotThrow(() -> QueryChecks.checkPersistentServerQuery(PersistentServerQuery.create().filterByTags(name)));
        assertDoesNotThrow(() -> QueryChecks.checkGroupName(name));
        assertDoesNotThrow(() -> QueryChecks.checkPersistentServerName(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t", ",", "lobby,bedwars", "lobby,", " lobby", "lobby ", "lobby\n", "\u2003lobby",
            "\u00A0lobby", "lobby\u202F", "\u2007lobby", "\u001Flobby", "\u0085lobby", "lobby\u0000", "\u0007lobby", "lobby\u007F"})
    void aBlankNameOrTagOrOneWithACommaOrOuterWhitespaceOrControlCharacterIsRefused(String name) {
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupName(name)));
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupTags(name)));
        assertRefused(() -> QueryChecks.checkGroupQuery(GroupQuery.create().filterByTag(name)));
        assertRefused(() -> QueryChecks.checkPersistentServerQuery(PersistentServerQuery.create().filterByTags(name)));
        assertRefused(() -> QueryChecks.checkGroupName(name));
        assertRefused(() -> QueryChecks.checkPersistentServerName(name));
    }

    @Test
    void aNullNameIsRefusedAndOneBadNameAmongGoodOnesIsRefused() {
        assertRefused(() -> QueryChecks.checkGroupName(null));
        assertRefused(() -> QueryChecks.checkPersistentServerName(null));
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupName("lobby", " game")));
        assertRefused(() -> QueryChecks.checkPersistentServerQuery(PersistentServerQuery.create().filterByTags("hub", "")));
    }

    @Test
    void knownStatesAndTypesPassAndThePlaceholdersAreRefused() {
        assertDoesNotThrow(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByState(ServerState.AVAILABLE, ServerState.STOPPED)));
        assertDoesNotThrow(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupType(GroupServerType.SERVER, GroupServerType.PROXY)));
        assertDoesNotThrow(() -> QueryChecks.checkGroupQuery(GroupQuery.create().filterByType(GroupServerType.PROXY)));

        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByState(ServerState.AVAILABLE, ServerState.UNKNOWN_STATE)));
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupType(GroupServerType.UNKNOWN_SERVER)));
        assertRefused(() -> QueryChecks.checkGroupQuery(GroupQuery.create().filterByType(GroupServerType.UNKNOWN_SERVER)));
    }

    @Test
    void onlyAFilterThatTakesSeveralNamesSuggestsPassingThemSeparately() {
        CloudApiException listRefusal = assertThrows(CloudApiException.class,
                () -> QueryChecks.checkServerQuery(ServerQuery.create().filterByServerGroupTags("hub,minigame")));
        CloudApiException singleTagRefusal = assertThrows(CloudApiException.class,
                () -> QueryChecks.checkGroupQuery(GroupQuery.create().filterByTag("hub,minigame")));
        CloudApiException lookupRefusal = assertThrows(CloudApiException.class, () -> QueryChecks.checkGroupName("lobby,game"));

        assertTrue(listRefusal.getMessage().contains("pass several"));
        assertFalse(singleTagRefusal.getMessage().contains("pass several"));
        assertFalse(lookupRefusal.getMessage().contains("pass several"));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 499, 500})
    void aLimitFrom1To500Passes(int limit) {
        assertDoesNotThrow(() -> QueryChecks.checkGroupQuery(GroupQuery.create().limit(limit)));
        assertDoesNotThrow(() -> QueryChecks.checkPersistentServerQuery(PersistentServerQuery.create().limit(limit)));
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, 501, Integer.MAX_VALUE})
    void aLimitOutside1To500IsRefused(int limit) {
        assertRefused(() -> QueryChecks.checkGroupQuery(GroupQuery.create().limit(limit)));
        assertRefused(() -> QueryChecks.checkPersistentServerQuery(PersistentServerQuery.create().limit(limit)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"created_at", "updated_at", "numerical_id", "state"})
    void aKnownSortFieldPasses(String sortField) {
        assertDoesNotThrow(() -> QueryChecks.checkServerQuery(ServerQuery.create().sortBy(sortField)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "name", "player_count", "STATE", " state", "created_at,state"})
    void anyOtherSortFieldIsRefused(String sortField) {
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().sortBy(sortField)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"asc", "desc"})
    void ascAndDescPassAsSortOrder(String sortOrder) {
        assertDoesNotThrow(() -> QueryChecks.checkServerQuery(ServerQuery.create().sortOrder(sortOrder)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "up", "ASC", "desc "})
    void anyOtherSortOrderIsRefused(String sortOrder) {
        assertRefused(() -> QueryChecks.checkServerQuery(ServerQuery.create().sortOrder(sortOrder)));
    }

    @Test
    void aSortFieldAndOrderSetBackToNullPass() {
        ServerQuery query = ServerQuery.create().sortBy("state").sortOrder("desc").sortBy(null).sortOrder(null);

        assertDoesNotThrow(() -> QueryChecks.checkServerQuery(query));
    }

    private static void assertRefused(Executable check) {
        CloudApiException refusal = assertThrows(CloudApiException.class, check);
        assertEquals(CloudApiException.Reason.INVALID_REQUEST, refusal.getReason());
    }
}
