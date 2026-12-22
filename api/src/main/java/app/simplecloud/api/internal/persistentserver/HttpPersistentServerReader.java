package app.simplecloud.api.internal.persistentserver;

import app.simplecloud.api.persistentserver.PersistentServer;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.PersistentServersApi;
import app.simplecloud.api.web.models.ModelsListPersistentServersResponse;
import app.simplecloud.api.web.models.ModelsPersistentServerSummary;
import app.simplecloud.api.web.models.ModelsSourceConfig;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Reads persistent servers from the controller, without the cache. Every method blocks until it
 * answers.
 */
final class HttpPersistentServerReader {

    private final PersistentServersApi persistentServersApi;
    private final String networkId;

    HttpPersistentServerReader(PersistentServersApi persistentServersApi, String networkId) {
        this.persistentServersApi = persistentServersApi;
        this.networkId = networkId;
    }

    List<PersistentServer> listPersistentServers(PersistentServerListRequest request) throws ApiException {
        // An empty tag list leaves the filter out, like a missing one.
        List<String> tags = request.tags();
        String joinedTags = tags == null || tags.isEmpty() ? null : String.join(",", tags);

        ModelsListPersistentServersResponse response = persistentServersApi.listPersistentServers(
                networkId,
                null,
                null,
                null,
                joinedTags,
                request.active(),
                null,
                null,
                request.serverhostId(),
                request.limit(),
                null
        );
        return extractSummaries(response).stream()
                .<PersistentServer>map(PersistentServerImpl::new)
                .toList();
    }

    @Nullable PersistentServer findPersistentServerById(String id) throws ApiException {
        ModelsPersistentServerSummary summary = findSummaryById(id);
        return summary != null ? new PersistentServerImpl(summary) : null;
    }

    @Nullable PersistentServer findPersistentServerByName(String name) throws ApiException {
        for (ModelsPersistentServerSummary summary : listSummaries(null, name)) {
            if (name.equals(summary.getName())) {
                return new PersistentServerImpl(summary);
            }
        }
        return null;
    }

    /** Returns null when the persistent server does not exist or its source names no blueprint. */
    @Nullable String findPersistentServerBlueprintId(String id) throws ApiException {
        ModelsPersistentServerSummary summary = findSummaryById(id);
        if (summary == null || summary.getSource() == null) {
            return null;
        }
        String blueprintId = summary.getSource().getBlueprint();
        if (blueprintId == null || blueprintId.isBlank()) {
            return null;
        }
        return blueprintId.trim();
    }

    boolean persistentServerExistsWithBlueprint(String name, String blueprintId) throws ApiException {
        for (ModelsPersistentServerSummary summary : listSummaries(null, name)) {
            ModelsSourceConfig source = summary.getSource();
            boolean usesBlueprint = source != null && blueprintId.equals(source.getBlueprint());
            if (usesBlueprint && name.equals(summary.getName())) {
                return true;
            }
        }
        return false;
    }

    private @Nullable ModelsPersistentServerSummary findSummaryById(String id) throws ApiException {
        for (ModelsPersistentServerSummary summary : listSummaries(id, null)) {
            if (id.equals(summary.getPersistentServerId())) {
                return summary;
            }
        }
        return null;
    }

    private List<ModelsPersistentServerSummary> listSummaries(
            @Nullable String id,
            @Nullable String name
    ) throws ApiException {
        ModelsListPersistentServersResponse response = persistentServersApi.listPersistentServers(
                networkId, id, name, null, null, null, null, null, null, null, null
        );
        return extractSummaries(response);
    }

    private static List<ModelsPersistentServerSummary> extractSummaries(ModelsListPersistentServersResponse response) {
        List<ModelsPersistentServerSummary> persistentServers = response.getPersistentServers();
        return persistentServers != null ? persistentServers : List.of();
    }
}
