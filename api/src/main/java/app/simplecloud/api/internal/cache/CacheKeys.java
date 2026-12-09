package app.simplecloud.api.internal.cache;

import app.simplecloud.api.cache.QueryKey;

import java.util.List;
import java.util.Locale;

public final class CacheKeys {

    private static final String SERVER = "server";
    private static final String SERVERS = "servers";
    private static final String GROUP = "group";
    private static final String GROUPS = "groups";
    private static final String PERSISTENT_SERVER = "persistentServer";
    private static final String PERSISTENT_SERVERS = "persistentServers";
    private static final String BLUEPRINT = "blueprint";
    private static final String BLUEPRINTS = "blueprints";
    private static final String NAME = "name";
    private static final String NUMERICAL = "numerical";
    private static final String QUERY = "query";

    private CacheKeys() {}

    public static QueryKey server(String id) {
        return QueryKey.of(SERVER, normalizeId(id));
    }

    public static QueryKey serverByNumericalId(String groupName, int numericalId) {
        return QueryKey.of(SERVER, NUMERICAL, groupName, numericalId);
    }

    public static QueryKey serversByNumericalId() {
        return QueryKey.of(SERVER, NUMERICAL);
    }

    public static QueryKey serverByName(String name) {
        return QueryKey.of(SERVER, NAME, name);
    }

    public static QueryKey serversByName() {
        return QueryKey.of(SERVER, NAME);
    }

    public static QueryKey allServers() {
        return QueryKey.of(SERVER);
    }

    public static QueryKey serverLists() {
        return QueryKey.of(SERVERS);
    }

    public static QueryKey serversOfGroup(String groupName) {
        return QueryKey.of(SERVERS, GROUP, groupName);
    }

    public static QueryKey serverQuery(List<?> filters) {
        return query(SERVERS, filters);
    }

    public static QueryKey group(String id) {
        return QueryKey.of(GROUP, normalizeId(id));
    }

    public static QueryKey groupByName(String name) {
        return QueryKey.of(GROUP, NAME, name);
    }

    public static QueryKey groupsByName() {
        return QueryKey.of(GROUP, NAME);
    }

    public static QueryKey allGroups() {
        return QueryKey.of(GROUP);
    }

    public static QueryKey groupLists() {
        return QueryKey.of(GROUPS);
    }

    public static QueryKey groupQuery(List<?> filters) {
        return query(GROUPS, filters);
    }

    public static QueryKey persistentServer(String id) {
        return QueryKey.of(PERSISTENT_SERVER, normalizeId(id));
    }

    public static QueryKey persistentServerByName(String name) {
        return QueryKey.of(PERSISTENT_SERVER, NAME, name);
    }

    public static QueryKey persistentServersByName() {
        return QueryKey.of(PERSISTENT_SERVER, NAME);
    }

    public static QueryKey allPersistentServers() {
        return QueryKey.of(PERSISTENT_SERVER);
    }

    public static QueryKey persistentServerLists() {
        return QueryKey.of(PERSISTENT_SERVERS);
    }

    public static QueryKey persistentServerQuery(List<?> filters) {
        return query(PERSISTENT_SERVERS, filters);
    }

    public static QueryKey blueprint(String id) {
        return QueryKey.of(BLUEPRINT, normalizeId(id));
    }

    public static QueryKey blueprintByName(String name) {
        return QueryKey.of(BLUEPRINT, NAME, name);
    }

    public static QueryKey blueprintsByName() {
        return QueryKey.of(BLUEPRINT, NAME);
    }

    public static QueryKey blueprintLists() {
        return QueryKey.of(BLUEPRINTS);
    }

    private static QueryKey query(String list, List<?> filters) {
        Object[] parts = new Object[filters.size() + 2];
        parts[0] = list;
        parts[1] = QUERY;
        System.arraycopy(filters.toArray(), 0, parts, 2, filters.size());
        return QueryKey.of(parts);
    }

    private static String normalizeId(String id) {
        return id.toLowerCase(Locale.ROOT);
    }
}
