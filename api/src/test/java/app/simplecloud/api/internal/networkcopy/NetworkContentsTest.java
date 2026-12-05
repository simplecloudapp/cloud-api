package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.server.ServerState;
import app.simplecloud.api.web.models.ModelsPersistentServerInfo;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsServerGroupInfo;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsServerSummary;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Runs the controller's shared list cases against contents built from the case file.
 */
class NetworkContentsTest {

    private static final String DEFAULT_ORDER = "NetworkContents gets its lists in the default order, so the case would only check the test";
    private static final String NO_SERVER_ID_FILTER = "ServerQuery has no server id filter";
    private static final String STATES_ARE_ENUM_CONSTANTS = "ServerQuery states are ServerState constants, which have no spaces and no such name";
    private static final String TYPES_ARE_ENUM_CONSTANTS = "the query types are GroupServerType constants, which are upper case";
    private static final String NUMERICAL_IDS_ARE_INTEGERS = "ServerQuery numerical ids are Integers";
    private static final String NO_SERVER_LIMIT = "ServerQuery has no limit or offset";
    private static final String NO_GROUP_ID_FILTER = "GroupQuery has no id filter";
    private static final String NO_GROUP_NAME_FILTER = "GroupQuery has no name filter";
    private static final String NO_OFFSET = "the query types have no offset";
    private static final String NO_PERSISTENT_SERVER_ID_FILTER = "PersistentServerQuery has no id filter";
    private static final String NO_PERSISTENT_SERVER_NAME_FILTER = "PersistentServerQuery has no name filter";
    private static final String ONLY_POSTGRES_REFUSES = "only Postgres refuses it, as it cannot store a NUL character; the copy finds no such name";
    private static final String UNKNOWN_ENUM_CONSTANTS_FIND_NOTHING = "the library checks no ServerState constant; the copy finds no server in UNKNOWN_STATE";

    // The cases the replay leaves out, each with the reason.
    private static final Map<String, String> REASONS_BY_LEFT_OUT_CASE = Map.ofEntries(
            Map.entry("servers: default order: groups by id bytes, then numerical id, persistent servers last by id", DEFAULT_ORDER),
            Map.entry("server-groups: default order: created_at descending, then id bytes", DEFAULT_ORDER),
            Map.entry("persistent-servers: default order: created_at descending, then id bytes", DEFAULT_ORDER),
            Map.entry("servers: an empty or blank parameter does not filter", NO_SERVER_ID_FILTER),
            Map.entry("servers: states with spaces and empty parts", STATES_ARE_ENUM_CONSTANTS),
            Map.entry("servers: a state between a no-break space and an ideographic space, which Go trims", STATES_ARE_ENUM_CONSTANTS),
            Map.entry("servers: a lowercase state is refused", STATES_ARE_ENUM_CONSTANTS),
            Map.entry("servers: a state cloud-api knows but the controller does not is refused", UNKNOWN_ENUM_CONSTANTS_FIND_NOTHING),
            Map.entry("servers: an unknown state beside a known one is refused", STATES_ARE_ENUM_CONSTANTS),
            Map.entry("servers: a numerical id with a non-ASCII digit is refused", NUMERICAL_IDS_ARE_INTEGERS),
            Map.entry("servers: a numerical id beyond int32 is refused", NUMERICAL_IDS_ARE_INTEGERS),
            Map.entry("servers: a server id", NO_SERVER_ID_FILTER),
            Map.entry("servers: a server id in upper case", NO_SERVER_ID_FILTER),
            Map.entry("servers: a server id without dashes", NO_SERVER_ID_FILTER),
            Map.entry("servers: a server id with other characters where the dashes go", NO_SERVER_ID_FILTER),
            Map.entry("servers: a server id one character short is refused", NO_SERVER_ID_FILTER),
            Map.entry("servers: a server id that is not a UUID is refused", NO_SERVER_ID_FILTER),
            Map.entry("servers: an unknown server id is a missed lookup", NO_SERVER_ID_FILTER),
            Map.entry("servers: a server id beyond the page is a missed lookup", NO_SERVER_ID_FILTER),
            Map.entry("servers: a lowercase type is refused", TYPES_ARE_ENUM_CONSTANTS),
            Map.entry("servers: a limit", NO_SERVER_LIMIT),
            Map.entry("servers: a limit and an offset", NO_SERVER_LIMIT),
            Map.entry("servers: an offset past the end", NO_SERVER_LIMIT),
            Map.entry("servers: the largest limit", NO_SERVER_LIMIT),
            Map.entry("servers: an offset without a limit is refused", NO_SERVER_LIMIT),
            Map.entry("servers: a limit of 0 is refused", NO_SERVER_LIMIT),
            Map.entry("servers: a limit above 500 is refused", NO_SERVER_LIMIT),
            Map.entry("servers: a negative offset is refused", NO_SERVER_LIMIT),
            Map.entry("servers: a name with a NUL character fails in Postgres", ONLY_POSTGRES_REFUSES),
            Map.entry("server-groups: a name", NO_GROUP_NAME_FILTER),
            Map.entry("server-groups: several names", NO_GROUP_NAME_FILTER),
            Map.entry("server-groups: a name compares exactly, and a missed name is a missed lookup", NO_GROUP_NAME_FILTER),
            Map.entry("server-groups: an id", NO_GROUP_ID_FILTER),
            Map.entry("server-groups: an id without dashes", NO_GROUP_ID_FILTER),
            Map.entry("server-groups: an unknown id is a missed lookup", NO_GROUP_ID_FILTER),
            Map.entry("server-groups: an id that does not parse is refused", NO_GROUP_ID_FILTER),
            Map.entry("server-groups: a lowercase type is refused", TYPES_ARE_ENUM_CONSTANTS),
            Map.entry("server-groups: a limit and an offset", NO_OFFSET),
            Map.entry("server-groups: an offset past the end", NO_OFFSET),
            Map.entry("server-groups: an offset without a limit is refused", NO_OFFSET),
            Map.entry("persistent-servers: a name", NO_PERSISTENT_SERVER_NAME_FILTER),
            Map.entry("persistent-servers: a missed name is a missed lookup", NO_PERSISTENT_SERVER_NAME_FILTER),
            Map.entry("persistent-servers: an id", NO_PERSISTENT_SERVER_ID_FILTER),
            Map.entry("persistent-servers: an id without dashes", NO_PERSISTENT_SERVER_ID_FILTER),
            Map.entry("persistent-servers: an id that does not parse is refused", NO_PERSISTENT_SERVER_ID_FILTER),
            Map.entry("persistent-servers: a limit and an offset", NO_OFFSET)
    );

    private static final JsonObject CASE_FILE = readCaseFile();
    private static final Map<String, String> IDS_BY_KEY = readIdsByKey();
    private static final NetworkContents CONTENTS = buildContentsFromCaseFile();

    @ParameterizedTest(name = "{0}")
    @MethodSource("listServerCases")
    void serverListCase(String caseName, JsonObject parameters, JsonElement expected) {
        ServerQuery query = buildServerQuery(parameters);

        if (isRejected(expected)) {
            assertInvalidRequest(() -> CONTENTS.listServerSummaries(query));
            return;
        }
        List<String> ids = new ArrayList<>();
        for (ModelsServerSummary serverSummary : CONTENTS.listServerSummaries(query)) {
            ids.add(serverSummary.getServerId());
        }
        assertEquals(listExpectedIds(expected), ids);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("listGroupCases")
    void groupListCase(String caseName, JsonObject parameters, JsonElement expected) {
        GroupQuery query = buildGroupQuery(parameters);

        if (isRejected(expected)) {
            assertInvalidRequest(() -> CONTENTS.listGroupSummaries(query));
            return;
        }
        List<String> ids = new ArrayList<>();
        for (ModelsServerGroupSummary groupSummary : CONTENTS.listGroupSummaries(query)) {
            ids.add(groupSummary.getServerGroupId());
        }
        assertEquals(listExpectedIds(expected), ids);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("listPersistentServerCases")
    void persistentServerListCase(String caseName, JsonObject parameters, JsonElement expected) {
        PersistentServerQuery query = buildPersistentServerQuery(parameters);

        if (isRejected(expected)) {
            assertInvalidRequest(() -> CONTENTS.listPersistentServerSummaries(query));
            return;
        }
        List<String> ids = new ArrayList<>();
        for (ModelsPersistentServerSummary persistentServerSummary : CONTENTS.listPersistentServerSummaries(query)) {
            ids.add(persistentServerSummary.getPersistentServerId());
        }
        assertEquals(listExpectedIds(expected), ids);
    }

    @Test
    void everyLeftOutCaseIsInTheCaseFile() {
        Set<String> caseNames = new HashSet<>();
        for (JsonElement element : CASE_FILE.getAsJsonArray("cases")) {
            JsonObject listCase = element.getAsJsonObject();
            caseNames.add(listCase.get("route").getAsString() + ": " + listCase.get("name").getAsString());
        }

        Set<String> missingCaseNames = new HashSet<>(REASONS_BY_LEFT_OUT_CASE.keySet());
        missingCaseNames.removeAll(caseNames);
        assertEquals(Set.of(), missingCaseNames);
    }

    @Test
    void groupLimitBelowOneIsRefused() {
        GroupQuery query = GroupQuery.create().limit(0);

        assertInvalidRequest(() -> CONTENTS.listGroupSummaries(query));
    }

    @Test
    void persistentServerLimitBelowOneIsRefused() {
        PersistentServerQuery query = PersistentServerQuery.create().limit(0);

        assertInvalidRequest(() -> CONTENTS.listPersistentServerSummaries(query));
    }

    @Test
    void groupAndPersistentServerLimitsStopAt500() {
        int allGroupCount = CONTENTS.listGroupSummaries(null).size();
        int allPersistentServerCount = CONTENTS.listPersistentServerSummaries(null).size();

        assertEquals(allGroupCount, CONTENTS.listGroupSummaries(GroupQuery.create().limit(500)).size());
        assertEquals(allPersistentServerCount, CONTENTS.listPersistentServerSummaries(PersistentServerQuery.create().limit(500)).size());
        assertInvalidRequest(() -> CONTENTS.listGroupSummaries(GroupQuery.create().limit(501)));
        assertInvalidRequest(() -> CONTENTS.listPersistentServerSummaries(PersistentServerQuery.create().limit(501)));
    }

    @Test
    void serverNameAndTagFiltersAreSplitOnCommasAndTrimmed() {
        List<String> lobbyIds = listIdsInDefaultOrder("servers", "s1", "s2", "s3", "s8");
        List<String> lobbyAndGameIds = listIdsInDefaultOrder("servers", "s1", "s2", "s3", "s4", "s5", "s8");
        List<String> gameIds = listIdsInDefaultOrder("servers", "s4", "s5");

        assertEquals(lobbyIds, listServerIds(ServerQuery.create().filterByServerGroupName(" lobby")));
        assertEquals(lobbyAndGameIds, listServerIds(ServerQuery.create().filterByServerGroupName("lobby, game")));
        assertEquals(gameIds, listServerIds(ServerQuery.create().filterByServerGroupTags("minigame,x")));
        assertEquals(gameIds, listServerIds(ServerQuery.create().filterByServerGroupTags("", " minigame ")));
    }

    @Test
    void filtersTrimWhatGoTrimsAndNothingElse() {
        List<String> lobbyIds = listIdsInDefaultOrder("servers", "s1", "s2", "s3", "s8");

        assertEquals(lobbyIds, listServerIds(ServerQuery.create().filterByServerGroupName("\u00A0lobby\u3000")));
        assertEquals(List.of(), listServerIds(ServerQuery.create().filterByServerGroupName("\u001Flobby")));
    }

    @Test
    void blankNameAndTagFiltersFilterNothing() {
        List<String> allServerIds = listIdsInDefaultOrder("servers");
        List<String> allGroupIds = listIdsInDefaultOrder("server-groups");
        List<String> allPersistentServerIds = listIdsInDefaultOrder("persistent-servers");

        assertEquals(allServerIds, listServerIds(ServerQuery.create().filterByServerGroupName("")));
        assertEquals(allServerIds, listServerIds(ServerQuery.create().filterByServerGroupName(" ", ",")));
        assertEquals(allServerIds, listServerIds(ServerQuery.create().filterByServerGroupTags(" , ")));
        assertEquals(allGroupIds, listGroupIds(GroupQuery.create().filterByTag(" ")));
        assertEquals(allPersistentServerIds, listPersistentServerIds(PersistentServerQuery.create().filterByTags("")));
    }

    @Test
    void groupAndPersistentServerTagFiltersAreSplitOnCommasAndTrimmed() {
        List<String> hubGroupIds = listIdsInDefaultOrder("server-groups", "lobby", "empty");
        List<String> hubAndMinigameGroupIds = listIdsInDefaultOrder("server-groups", "lobby", "game", "empty");
        List<String> mainAndHubPersistentServerIds = listIdsInDefaultOrder("persistent-servers", "survival", "lobby-ps");

        assertEquals(hubGroupIds, listGroupIds(GroupQuery.create().filterByTag(" hub")));
        assertEquals(hubAndMinigameGroupIds, listGroupIds(GroupQuery.create().filterByTag("hub,minigame")));
        assertEquals(mainAndHubPersistentServerIds, listPersistentServerIds(PersistentServerQuery.create().filterByTags("main, hub")));
    }

    @Test
    void idFiltersMatchTheUuidHoweverItIsWritten() {
        String gameId = IDS_BY_KEY.get("game");
        String survivalId = IDS_BY_KEY.get("survival");
        String serverhostId = IDS_BY_KEY.get("h1");
        String gameIdUpperCaseWithoutDashes = gameId.replace("-", "").toUpperCase();
        String survivalIdWithOtherCharactersForDashes = survivalId.replace('-', 'x');

        assertEquals(listIdsInDefaultOrder("servers", "s4", "s5"),
                listServerIds(ServerQuery.create().filterByServerGroupId(gameIdUpperCaseWithoutDashes)));
        assertEquals(listIdsInDefaultOrder("servers", "s7"),
                listServerIds(ServerQuery.create().filterByPersistentServerId(" " + survivalIdWithOtherCharactersForDashes)));
        assertEquals(listIdsInDefaultOrder("servers", "s1", "s2", "s7"),
                listServerIds(ServerQuery.create().filterByServerhostId(serverhostId.replace("-", ""))));
        assertEquals(listIdsInDefaultOrder("persistent-servers", "survival"),
                listPersistentServerIds(PersistentServerQuery.create().filterByServerhostId(serverhostId.toUpperCase() + ",")));
    }

    @Test
    void idFiltersThatAreNoUuidAreRefused() {
        String gameId = IDS_BY_KEY.get("game");
        String oneCharacterShort = gameId.substring(1);

        assertInvalidRequest(() -> CONTENTS.listServerSummaries(ServerQuery.create().filterByServerGroupId("game")));
        assertInvalidRequest(() -> CONTENTS.listServerSummaries(ServerQuery.create().filterByServerGroupId(gameId, oneCharacterShort)));
        assertInvalidRequest(() -> CONTENTS.listServerSummaries(ServerQuery.create().filterByPersistentServerId("survival")));
        assertInvalidRequest(() -> CONTENTS.listServerSummaries(ServerQuery.create().filterByServerhostId(gameId.replace('0', 'g'))));
        assertInvalidRequest(() -> CONTENTS.listPersistentServerSummaries(PersistentServerQuery.create().filterByServerhostId("h1")));
    }

    @Test
    void idWithANonAsciiCharacterWhereADashGoesIsRefused() {
        String gameId = IDS_BY_KEY.get("game");
        // 36 characters, but 37 bytes, as the controller counts.
        String gameIdWithAnAccent = gameId.substring(0, 8) + "\u00E9" + gameId.substring(9);

        assertInvalidRequest(() -> CONTENTS.listServerSummaries(ServerQuery.create().filterByServerGroupId(gameIdWithAnAccent)));
    }

    @Test
    void unknownStatesAndTypesMatchNothing() {
        List<String> availableIds = listServerIds(ServerQuery.create().filterByState(ServerState.AVAILABLE));

        assertEquals(availableIds, listServerIds(ServerQuery.create().filterByState(ServerState.AVAILABLE, ServerState.UNKNOWN_STATE)));
        assertEquals(List.of(), listServerIds(ServerQuery.create().filterByState(ServerState.UNKNOWN_STATE)));
        assertEquals(List.of(), listServerIds(ServerQuery.create().filterByServerGroupType(GroupServerType.UNKNOWN_SERVER)));
        assertEquals(List.of(), listGroupIds(GroupQuery.create().filterByType(GroupServerType.UNKNOWN_SERVER)));
    }

    @Test
    void listsCannotBeChangedWithOrWithoutAQuery() {
        List<ModelsServerSummary> allServerSummaries = CONTENTS.listServerSummaries(null);
        List<ModelsServerSummary> queriedServerSummaries = CONTENTS.listServerSummaries(ServerQuery.create());
        List<ModelsServerGroupSummary> allGroupSummaries = CONTENTS.listGroupSummaries(null);
        List<ModelsServerGroupSummary> queriedGroupSummaries = CONTENTS.listGroupSummaries(GroupQuery.create());
        List<ModelsPersistentServerSummary> allPersistentServerSummaries = CONTENTS.listPersistentServerSummaries(null);
        List<ModelsPersistentServerSummary> queriedPersistentServerSummaries = CONTENTS.listPersistentServerSummaries(PersistentServerQuery.create());

        assertThrows(UnsupportedOperationException.class, allServerSummaries::clear);
        assertThrows(UnsupportedOperationException.class, queriedServerSummaries::clear);
        assertThrows(UnsupportedOperationException.class, allGroupSummaries::clear);
        assertThrows(UnsupportedOperationException.class, queriedGroupSummaries::clear);
        assertThrows(UnsupportedOperationException.class, allPersistentServerSummaries::clear);
        assertThrows(UnsupportedOperationException.class, queriedPersistentServerSummaries::clear);
    }

    @Test
    void serverByIdMatchesOnlyTheExactIdText() {
        String id = IDS_BY_KEY.get("s1");
        String upperCaseId = id.toUpperCase();

        assertEquals(id, CONTENTS.findServerSummaryById(id).getServerId());
        assertNull(CONTENTS.findServerSummaryById(upperCaseId));
    }

    @Test
    void groupIsFoundByIdAndOnlyByTheExactName() {
        String id = IDS_BY_KEY.get("game");

        assertEquals(id, CONTENTS.findGroupSummaryById(id).getServerGroupId());
        assertEquals(id, CONTENTS.findGroupSummaryByName("game").getServerGroupId());
        assertNull(CONTENTS.findGroupSummaryByName("Game"));
    }

    @Test
    void persistentServerIsFoundByIdAndOnlyByTheExactName() {
        String id = IDS_BY_KEY.get("survival");

        assertEquals(id, CONTENTS.findPersistentServerSummaryById(id).getPersistentServerId());
        assertEquals(id, CONTENTS.findPersistentServerSummaryByName("survival").getPersistentServerId());
        assertNull(CONTENTS.findPersistentServerSummaryByName("Survival"));
    }

    static List<Arguments> listServerCases() {
        return listCasesOfRoute("servers");
    }

    static List<Arguments> listGroupCases() {
        return listCasesOfRoute("server-groups");
    }

    static List<Arguments> listPersistentServerCases() {
        return listCasesOfRoute("persistent-servers");
    }

    private static List<Arguments> listCasesOfRoute(String route) {
        List<Arguments> cases = new ArrayList<>();
        for (JsonElement element : CASE_FILE.getAsJsonArray("cases")) {
            JsonObject listCase = element.getAsJsonObject();
            String caseRoute = listCase.get("route").getAsString();
            String name = listCase.get("name").getAsString();
            String fullName = caseRoute + ": " + name;
            boolean isLeftOut = REASONS_BY_LEFT_OUT_CASE.containsKey(fullName);
            boolean isOfRoute = caseRoute.equals(route);
            if (isOfRoute && !isLeftOut) {
                cases.add(Arguments.of(fullName, listCase.getAsJsonObject("parameters"), listCase.get("expected")));
            }
        }
        return cases;
    }

    private static ServerQuery buildServerQuery(JsonObject parameters) {
        ServerQuery query = ServerQuery.create();
        for (String parameter : parameters.keySet()) {
            String value = parameters.get(parameter).getAsString();
            String[] values = value.split(",");
            switch (parameter) {
                case "server_group_id" -> query.filterByServerGroupId(values);
                case "state" -> query.filterByState(parseStates(values));
                case "serverhost_id" -> query.filterByServerhostId(value);
                case "persistent_server_id" -> query.filterByPersistentServerId(value);
                case "type" -> query.filterByServerGroupType(parseTypes(values));
                case "name" -> query.filterByServerGroupName(values);
                case "tags" -> query.filterByServerGroupTags(values);
                case "numerical_id" -> query.filterByNumericalId(parseNumbers(values));
                case "sort_by" -> query.sortBy(value);
                case "sort_order" -> query.sortOrder(value);
                default -> throw new IllegalArgumentException("ServerQuery has no " + parameter);
            }
        }
        return query;
    }

    private static GroupQuery buildGroupQuery(JsonObject parameters) {
        GroupQuery query = GroupQuery.create();
        for (String parameter : parameters.keySet()) {
            String value = parameters.get(parameter).getAsString();
            switch (parameter) {
                case "type" -> query.filterByType(GroupServerType.valueOf(value));
                case "tags" -> query.filterByTag(value);
                case "limit" -> query.limit(Integer.valueOf(value));
                default -> throw new IllegalArgumentException("GroupQuery has no " + parameter);
            }
        }
        return query;
    }

    private static PersistentServerQuery buildPersistentServerQuery(JsonObject parameters) {
        PersistentServerQuery query = PersistentServerQuery.create();
        for (String parameter : parameters.keySet()) {
            String value = parameters.get(parameter).getAsString();
            switch (parameter) {
                case "active" -> query.filterByActive(Boolean.parseBoolean(value));
                case "serverhost_id" -> query.filterByServerhostId(value);
                case "tags" -> query.filterByTags(value.split(","));
                case "limit" -> query.limit(Integer.parseInt(value));
                default -> throw new IllegalArgumentException("PersistentServerQuery has no " + parameter);
            }
        }
        return query;
    }

    private static ServerState[] parseStates(String[] names) {
        ServerState[] states = new ServerState[names.length];
        for (int i = 0; i < names.length; i++) {
            states[i] = ServerState.valueOf(names[i]);
        }
        return states;
    }

    private static GroupServerType[] parseTypes(String[] names) {
        GroupServerType[] types = new GroupServerType[names.length];
        for (int i = 0; i < names.length; i++) {
            types[i] = GroupServerType.valueOf(names[i]);
        }
        return types;
    }

    private static Integer[] parseNumbers(String[] texts) {
        Integer[] numbers = new Integer[texts.length];
        for (int i = 0; i < texts.length; i++) {
            numbers[i] = Integer.valueOf(texts[i]);
        }
        return numbers;
    }

    private static List<String> listServerIds(ServerQuery query) {
        List<String> ids = new ArrayList<>();
        for (ModelsServerSummary serverSummary : CONTENTS.listServerSummaries(query)) {
            ids.add(serverSummary.getServerId());
        }
        return ids;
    }

    private static List<String> listGroupIds(GroupQuery query) {
        List<String> ids = new ArrayList<>();
        for (ModelsServerGroupSummary groupSummary : CONTENTS.listGroupSummaries(query)) {
            ids.add(groupSummary.getServerGroupId());
        }
        return ids;
    }

    private static List<String> listPersistentServerIds(PersistentServerQuery query) {
        List<String> ids = new ArrayList<>();
        for (ModelsPersistentServerSummary persistentServerSummary : CONTENTS.listPersistentServerSummaries(query)) {
            ids.add(persistentServerSummary.getPersistentServerId());
        }
        return ids;
    }

    // No keys means all of the route.
    private static List<String> listIdsInDefaultOrder(String route, String... keys) {
        Set<String> askedKeys = Set.of(keys);
        List<String> ids = new ArrayList<>();
        for (String key : listDefaultOrderKeys(route)) {
            if (askedKeys.isEmpty() || askedKeys.contains(key)) {
                ids.add(IDS_BY_KEY.get(key));
            }
        }
        return ids;
    }

    private static boolean isRejected(JsonElement expected) {
        return expected.isJsonPrimitive() && expected.getAsString().equals("rejected");
    }

    // A missed lookup is an empty list here; the controller only counts it differently.
    private static List<String> listExpectedIds(JsonElement expected) {
        List<String> ids = new ArrayList<>();
        if (!expected.isJsonArray()) {
            return ids;
        }
        for (JsonElement key : expected.getAsJsonArray()) {
            ids.add(IDS_BY_KEY.get(key.getAsString()));
        }
        return ids;
    }

    private static void assertInvalidRequest(Runnable read) {
        CloudApiException refusal = assertThrows(CloudApiException.class, read::run);
        assertEquals(CloudApiException.Reason.INVALID_REQUEST, refusal.getReason());
    }

    private static NetworkContents buildContentsFromCaseFile() {
        Map<String, JsonObject> groupJsonByKey = mapByKey(CASE_FILE.getAsJsonArray("server_groups"));
        Map<String, JsonObject> persistentServerJsonByKey = mapByKey(CASE_FILE.getAsJsonArray("persistent_servers"));
        Map<String, JsonObject> serverJsonByKey = mapByKey(CASE_FILE.getAsJsonArray("servers"));

        List<ModelsServerSummary> serverSummaries = new ArrayList<>();
        for (String key : listDefaultOrderKeys("servers")) {
            serverSummaries.add(buildServerSummary(serverJsonByKey.get(key), groupJsonByKey, persistentServerJsonByKey));
        }
        List<ModelsServerGroupSummary> groupSummaries = new ArrayList<>();
        for (String key : listDefaultOrderKeys("server-groups")) {
            groupSummaries.add(buildGroupSummary(groupJsonByKey.get(key)));
        }
        List<ModelsPersistentServerSummary> persistentServerSummaries = new ArrayList<>();
        for (String key : listDefaultOrderKeys("persistent-servers")) {
            persistentServerSummaries.add(buildPersistentServerSummary(persistentServerJsonByKey.get(key)));
        }
        return new NetworkContents(1, 1, 1, serverSummaries, groupSummaries, persistentServerSummaries);
    }

    private static ModelsServerSummary buildServerSummary(JsonObject serverJson,
                                                          Map<String, JsonObject> groupJsonByKey,
                                                          Map<String, JsonObject> persistentServerJsonByKey) {
        ModelsServerSummary summary = new ModelsServerSummary()
                .serverId(serverJson.get("id").getAsString())
                .numericalId(serverJson.get("numerical_id").getAsInt())
                .state(ModelsServerSummary.StateEnum.fromValue(serverJson.get("state").getAsString()))
                .serverhostId(IDS_BY_KEY.get(getTextOrNull(serverJson, "serverhost")))
                .createdAt(serverJson.get("created_at").getAsString())
                .updatedAt(serverJson.get("updated_at").getAsString());
        if (serverJson.has("group")) {
            JsonObject groupJson = groupJsonByKey.get(serverJson.get("group").getAsString());
            ModelsServerGroupInfo groupInfo = new ModelsServerGroupInfo()
                    .name(groupJson.get("name").getAsString())
                    .type(groupJson.get("type").getAsString())
                    .tags(listTexts(groupJson.getAsJsonArray("tags")));
            summary.setServerGroupId(groupJson.get("id").getAsString());
            summary.setServerGroup(groupInfo);
        }
        if (serverJson.has("persistent_server")) {
            JsonObject persistentServerJson = persistentServerJsonByKey.get(serverJson.get("persistent_server").getAsString());
            ModelsPersistentServerInfo persistentServerInfo = new ModelsPersistentServerInfo()
                    .name(persistentServerJson.get("name").getAsString())
                    .type(persistentServerJson.get("type").getAsString())
                    .tags(listTexts(persistentServerJson.getAsJsonArray("tags")));
            summary.setPersistentServerId(persistentServerJson.get("id").getAsString());
            summary.setPersistentServer(persistentServerInfo);
        }
        return summary;
    }

    private static ModelsServerGroupSummary buildGroupSummary(JsonObject groupJson) {
        return new ModelsServerGroupSummary()
                .serverGroupId(groupJson.get("id").getAsString())
                .name(groupJson.get("name").getAsString())
                .type(groupJson.get("type").getAsString())
                .tags(listTexts(groupJson.getAsJsonArray("tags")))
                .createdAt(groupJson.get("created_at").getAsString());
    }

    private static ModelsPersistentServerSummary buildPersistentServerSummary(JsonObject persistentServerJson) {
        return new ModelsPersistentServerSummary()
                .persistentServerId(persistentServerJson.get("id").getAsString())
                .name(persistentServerJson.get("name").getAsString())
                .type(persistentServerJson.get("type").getAsString())
                .tags(listTexts(persistentServerJson.getAsJsonArray("tags")))
                .active(persistentServerJson.get("active").getAsBoolean())
                .serverhostId(IDS_BY_KEY.get(getTextOrNull(persistentServerJson, "serverhost")))
                .createdAt(persistentServerJson.get("created_at").getAsString());
    }

    private static List<String> listDefaultOrderKeys(String route) {
        for (JsonElement element : CASE_FILE.getAsJsonArray("cases")) {
            JsonObject listCase = element.getAsJsonObject();
            String caseRoute = listCase.get("route").getAsString();
            String name = listCase.get("name").getAsString();
            boolean isOfRoute = caseRoute.equals(route);
            boolean isDefaultOrderCase = name.startsWith("default order");
            if (isOfRoute && isDefaultOrderCase) {
                return listTexts(listCase.getAsJsonArray("expected"));
            }
        }
        throw new IllegalStateException("the case file has no default order for " + route);
    }

    private static Map<String, String> readIdsByKey() {
        Map<String, String> idsByKey = new HashMap<>();
        for (String kind : List.of("serverhosts", "server_groups", "persistent_servers", "servers")) {
            for (JsonElement element : CASE_FILE.getAsJsonArray(kind)) {
                JsonObject jsonObject = element.getAsJsonObject();
                idsByKey.put(jsonObject.get("key").getAsString(), jsonObject.get("id").getAsString());
            }
        }
        return idsByKey;
    }

    private static Map<String, JsonObject> mapByKey(JsonArray jsonObjects) {
        Map<String, JsonObject> jsonObjectsByKey = new HashMap<>();
        for (JsonElement element : jsonObjects) {
            JsonObject jsonObject = element.getAsJsonObject();
            jsonObjectsByKey.put(jsonObject.get("key").getAsString(), jsonObject);
        }
        return jsonObjectsByKey;
    }

    private static String getTextOrNull(JsonObject jsonObject, String field) {
        JsonElement value = jsonObject.get(field);
        if (value == null || value.isJsonNull()) {
            return null;
        }
        return value.getAsString();
    }

    private static List<String> listTexts(JsonArray array) {
        List<String> texts = new ArrayList<>();
        for (JsonElement element : array) {
            texts.add(element.getAsString());
        }
        return texts;
    }

    private static JsonObject readCaseFile() {
        try (InputStream stream = NetworkContentsTest.class.getResourceAsStream("/network-state/list-cases.json")) {
            String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return JsonParser.parseString(text).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
