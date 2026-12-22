package app.simplecloud.api.internal.group;

import app.simplecloud.api.group.Group;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.ServerGroupsApi;
import app.simplecloud.api.web.models.ModelsListServerGroupsResponse;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Reads groups from the controller, without the cache. Every method blocks until it answers. */
final class HttpGroupReader {

    private final ServerGroupsApi serverGroupsApi;
    private final String networkId;

    HttpGroupReader(ServerGroupsApi serverGroupsApi, String networkId) {
        this.serverGroupsApi = serverGroupsApi;
        this.networkId = networkId;
    }

    List<Group> listGroups(GroupListRequest request) throws ApiException {
        String type = request.type() != null ? request.type().name() : null;
        ModelsListServerGroupsResponse response = serverGroupsApi.listServerGroups(
                networkId, null, null, type, request.tag(), null, null, null, request.limit(), null
        );
        return extractSummaries(response).stream()
                .<Group>map(GroupImpl::new)
                .toList();
    }

    @Nullable Group findGroupById(String id) throws ApiException {
        ModelsServerGroupSummary summary = findSummaryById(id);
        return summary != null ? new GroupImpl(summary) : null;
    }

    @Nullable Group findGroupByName(String name) throws ApiException {
        for (ModelsServerGroupSummary summary : listSummaries(null, name)) {
            if (name.equals(summary.getName())) {
                return new GroupImpl(summary);
            }
        }
        return null;
    }

    /** Returns null when the group does not exist or its source names no blueprint. */
    @Nullable String findGroupBlueprintId(String id) throws ApiException {
        ModelsServerGroupSummary summary = findSummaryById(id);
        if (summary == null || summary.getSource() == null) {
            return null;
        }
        String blueprintId = summary.getSource().getBlueprint();
        if (blueprintId == null || blueprintId.isBlank()) {
            return null;
        }
        return blueprintId.trim();
    }

    boolean groupExistsWithBlueprint(String name, String blueprintId) throws ApiException {
        for (ModelsServerGroupSummary summary : listSummaries(null, name)) {
            ModelsSourceConfig source = summary.getSource();
            boolean usesBlueprint = source != null && blueprintId.equals(source.getBlueprint());
            if (usesBlueprint && name.equals(summary.getName())) {
                return true;
            }
        }
        return false;
    }

    private @Nullable ModelsServerGroupSummary findSummaryById(String id) throws ApiException {
        for (ModelsServerGroupSummary summary : listSummaries(id, null)) {
            if (id.equals(summary.getServerGroupId())) {
                return summary;
            }
        }
        return null;
    }

    private List<ModelsServerGroupSummary> listSummaries(@Nullable String id, @Nullable String name) throws ApiException {
        ModelsListServerGroupsResponse response = serverGroupsApi.listServerGroups(
                networkId, id, name, null, null, null, null, null, null, null
        );
        return extractSummaries(response);
    }

    private static List<ModelsServerGroupSummary> extractSummaries(ModelsListServerGroupsResponse response) {
        List<ModelsServerGroupSummary> groups = response.getServerGroups();
        return groups != null ? groups : List.of();
    }
}
