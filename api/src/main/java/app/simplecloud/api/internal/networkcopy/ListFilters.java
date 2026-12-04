package app.simplecloud.api.internal.networkcopy;

import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.persistentserver.PersistentServerQuery;
import app.simplecloud.api.server.ServerQuery;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsServerSummary;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The list filters of the Java queries, read as the controller's list routes read the parameters the HTTP path sends:
 * a list is joined with commas, split again on commas, each part trimmed and empty parts dropped. A filter with no
 * part left filters nothing.
 */
final class ListFilters {
    private static final int LARGEST_LIMIT = 500;
    private static final Set<String> SERVER_STATE_NAMES =
            Set.of("QUEUED", "PREPARING", "STARTING", "AVAILABLE", "INGAME", "STOPPING", "CLEANUP", "STOPPED");
    private static final Set<String> SERVER_TYPE_NAMES = Set.of("SERVER", "PROXY");
    private static final Set<String> SERVER_SORT_FIELDS = Set.of("created_at", "updated_at", "numerical_id", "state");

    private ListFilters() {
    }

    /**
     * @param sortField empty for the default order
     * @param sortOrder empty, asc or desc
     */
    record ServerFilter(List<String> groupIdHexDigits,
                        List<String> persistentServerIdHexDigits,
                        List<String> serverhostIdHexDigits,
                        List<String> stateNames,
                        List<String> typeNames,
                        List<Integer> numericalIds,
                        List<String> names,
                        List<String> tags,
                        String sortField,
                        String sortOrder) {

        /**
         * @throws app.simplecloud.api.CloudApiException with reason {@code INVALID_REQUEST} for an id that is no UUID,
         *                                               an unknown state or type, an unknown sort field or a sort order
         *                                               other than asc or desc, as the controller refuses them
         */
        static ServerFilter read(ServerQuery query) {
            List<String> groupIdHexDigits = readUuids("server_group_id", joinWithCommas(query.getServerGroupIds()));
            List<String> persistentServerIdHexDigits = readUuids("persistent_server_id", query.getPersistentServerId());
            List<String> serverhostIdHexDigits = readUuids("serverhost_id", query.getServerhostId());
            List<String> stateNames = readKnownValues("state", joinEnumNames(query.getStates()), SERVER_STATE_NAMES);
            List<String> typeNames = readKnownValues("type", joinEnumNames(query.getServerGroupTypes()), SERVER_TYPE_NAMES);
            List<Integer> numericalIds = query.getNumericalIds() == null ? List.of() : List.copyOf(query.getNumericalIds());
            List<String> names = splitCsvValues(joinWithCommas(query.getServerGroupNames()));
            List<String> tags = splitCsvValues(joinWithCommas(query.getServerGroupTags()));
            String sortField = trimOrEmpty(query.getSortBy());
            String sortOrder = trimOrEmpty(query.getSortOrder());
            refuseUnknownSort(sortField, sortOrder);
            return new ServerFilter(groupIdHexDigits, persistentServerIdHexDigits, serverhostIdHexDigits, stateNames, typeNames,
                    numericalIds, names, tags, sortField, sortOrder);
        }

        // A name, type or tag filter matches the group or the persistent server the server was started from.
        boolean matches(ModelsServerSummary serverSummary) {
            return passesIdFilter(serverSummary.getServerGroupId(), groupIdHexDigits)
                    && passesIdFilter(serverSummary.getPersistentServerId(), persistentServerIdHexDigits)
                    && passesIdFilter(serverSummary.getServerhostId(), serverhostIdHexDigits)
                    && passesValueFilter(serverSummary.getState().getValue(), stateNames)
                    && passesValueFilter(findGroupOrPersistentServerType(serverSummary), typeNames)
                    && passesValueFilter(serverSummary.getNumericalId(), numericalIds)
                    && passesValueFilter(findGroupOrPersistentServerName(serverSummary), names)
                    && passesTagFilter(findGroupOrPersistentServerTags(serverSummary), tags);
        }
    }

    record GroupFilter(List<String> typeNames, List<String> tags, @Nullable Integer limit) {

        /**
         * @throws app.simplecloud.api.CloudApiException with reason {@code INVALID_REQUEST} for an unknown type or a
         *                                               limit outside 1 to 500
         */
        static GroupFilter read(GroupQuery query) {
            String typeName = query.getType() == null ? null : query.getType().name();
            List<String> typeNames = readKnownValues("type", typeName, SERVER_TYPE_NAMES);
            List<String> tags = splitCsvValues(query.getTag());
            Integer limit = readLimit(query.getLimit());
            return new GroupFilter(typeNames, tags, limit);
        }

        boolean matches(ModelsServerGroupSummary groupSummary) {
            return passesValueFilter(groupSummary.getType(), typeNames) && passesTagFilter(groupSummary.getTags(), tags);
        }
    }

    record PersistentServerFilter(List<String> tags,
                                  @Nullable Boolean active,
                                  List<String> serverhostIdHexDigits,
                                  @Nullable Integer limit) {

        /**
         * @throws app.simplecloud.api.CloudApiException with reason {@code INVALID_REQUEST} for a serverhost id that is
         *                                               no UUID or a limit outside 1 to 500
         */
        static PersistentServerFilter read(PersistentServerQuery query) {
            List<String> serverhostIdHexDigits = readUuids("serverhost_id", query.getServerhostId());
            Integer limit = readLimit(query.getLimit());
            List<String> tags = splitCsvValues(joinWithCommas(query.getTags()));
            return new PersistentServerFilter(tags, query.getActive(), serverhostIdHexDigits, limit);
        }

        boolean matches(ModelsPersistentServerSummary persistentServerSummary) {
            boolean activeMatches = active == null || active.equals(persistentServerSummary.getActive());
            return activeMatches
                    && passesTagFilter(persistentServerSummary.getTags(), tags)
                    && passesIdFilter(persistentServerSummary.getServerhostId(), serverhostIdHexDigits);
        }
    }

    // The controller's splitCSVValues.
    static List<String> splitCsvValues(@Nullable String joinedValues) {
        if (joinedValues == null) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (String part : joinedValues.split(",", -1)) {
            String trimmed = trimSpaceAsGo(part);
            if (!trimmed.isEmpty()) {
                values.add(trimmed);
            }
        }
        return List.copyOf(values);
    }

    // Go's strings.TrimSpace, which trims what unicode.IsSpace calls space. Java's strip() differs: it keeps the
    // no-break spaces and trims the information separators U+001C to U+001F.
    static String trimSpaceAsGo(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isGoSpace(text.codePointAt(start))) {
            start += Character.charCount(text.codePointAt(start));
        }
        while (end > start && isGoSpace(text.codePointBefore(end))) {
            end -= Character.charCount(text.codePointBefore(end));
        }
        return text.substring(start, end);
    }

    private static boolean isGoSpace(int codePoint) {
        return switch (codePoint) {
            case '\t', '\n', 0x0B, '\f', '\r', ' ', 0x85, 0xA0, 0x1680, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000 -> true;
            default -> codePoint >= 0x2000 && codePoint <= 0x200A;
        };
    }

    private static @Nullable String joinWithCommas(@Nullable List<String> values) {
        return values == null ? null : String.join(",", values);
    }

    private static @Nullable String joinEnumNames(@Nullable List<? extends Enum<?>> values) {
        if (values == null) {
            return null;
        }
        List<String> names = new ArrayList<>(values.size());
        for (Enum<?> value : values) {
            names.add(value.name());
        }
        return String.join(",", names);
    }

    private static List<String> readKnownValues(String parameter, @Nullable String joinedValues, Set<String> knownValues) {
        List<String> values = splitCsvValues(joinedValues);
        for (String value : values) {
            if (!knownValues.contains(value)) {
                throw ApiErrors.invalidRequest("invalid " + parameter + " value \"" + value + "\"");
            }
        }
        return values;
    }

    private static List<String> readUuids(String parameter, @Nullable String joinedIds) {
        List<String> uuids = new ArrayList<>();
        for (String id : splitCsvValues(joinedIds)) {
            String hexDigits = readUuidHexDigits(id);
            if (hexDigits == null) {
                throw ApiErrors.invalidRequest(parameter + " must contain valid UUIDs");
            }
            uuids.add(hexDigits);
        }
        return List.copyOf(uuids);
    }

    // As pgtype.UUID reads text, byte by byte: 36 bytes with any byte where the dashes go, or 32 hex digits.
    private static @Nullable String readUuidHexDigits(String id) {
        byte[] idBytes = id.getBytes(StandardCharsets.UTF_8);
        StringBuilder hexDigits = new StringBuilder(32);
        for (int i = 0; i < idBytes.length; i++) {
            boolean dashPosition = idBytes.length == 36 && (i == 8 || i == 13 || i == 18 || i == 23);
            if (!dashPosition) {
                hexDigits.append((char) (idBytes[i] & 0xFF));
            }
        }
        boolean knownLength = idBytes.length == 36 || idBytes.length == 32;
        if (!knownLength || !isHex(hexDigits)) {
            return null;
        }
        return hexDigits.toString().toLowerCase(Locale.ROOT);
    }

    private static boolean isHex(CharSequence text) {
        for (int i = 0; i < text.length(); i++) {
            if (!HexFormat.isHexDigit(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static String trimOrEmpty(@Nullable String value) {
        if (value == null) {
            return "";
        }
        return trimSpaceAsGo(value);
    }

    private static void refuseUnknownSort(String sortField, String sortOrder) {
        boolean knownField = sortField.isEmpty() || SERVER_SORT_FIELDS.contains(sortField);
        if (!knownField) {
            throw ApiErrors.invalidRequest("invalid sort_by field; valid options: created_at, updated_at, numerical_id, state");
        }
        boolean knownOrder = sortOrder.isEmpty() || sortOrder.equals("asc") || sortOrder.equals("desc");
        if (!knownOrder) {
            throw ApiErrors.invalidRequest("sort_order must be asc or desc");
        }
    }

    private static @Nullable Integer readLimit(@Nullable Integer limit) {
        if (limit != null && (limit < 1 || limit > LARGEST_LIMIT)) {
            throw ApiErrors.invalidRequest("limit must be an integer between 1 and " + LARGEST_LIMIT);
        }
        return limit;
    }

    private static boolean passesValueFilter(@Nullable Object value, List<?> askedValues) {
        return askedValues.isEmpty() || askedValues.contains(value);
    }

    private static boolean passesIdFilter(@Nullable String id, List<String> askedHexDigits) {
        if (askedHexDigits.isEmpty()) {
            return true;
        }
        if (id == null) {
            return false;
        }
        String idHexDigits = id.replace("-", "").toLowerCase(Locale.ROOT);
        return askedHexDigits.contains(idHexDigits);
    }

    private static boolean passesTagFilter(@Nullable List<String> tags, List<String> askedTags) {
        if (askedTags.isEmpty()) {
            return true;
        }
        for (String askedTag : askedTags) {
            if (tags != null && tags.contains(askedTag)) {
                return true;
            }
        }
        return false;
    }

    private static @Nullable String findGroupOrPersistentServerName(ModelsServerSummary serverSummary) {
        if (serverSummary.getServerGroup() != null) {
            return serverSummary.getServerGroup().getName();
        }
        if (serverSummary.getPersistentServer() != null) {
            return serverSummary.getPersistentServer().getName();
        }
        return null;
    }

    private static @Nullable String findGroupOrPersistentServerType(ModelsServerSummary serverSummary) {
        if (serverSummary.getServerGroup() != null) {
            return serverSummary.getServerGroup().getType();
        }
        if (serverSummary.getPersistentServer() != null) {
            return serverSummary.getPersistentServer().getType();
        }
        return null;
    }

    private static @Nullable List<String> findGroupOrPersistentServerTags(ModelsServerSummary serverSummary) {
        if (serverSummary.getServerGroup() != null) {
            return serverSummary.getServerGroup().getTags();
        }
        if (serverSummary.getPersistentServer() != null) {
            return serverSummary.getPersistentServer().getTags();
        }
        return null;
    }
}
