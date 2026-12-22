package app.simplecloud.api.internal.blueprint;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.blueprint.RuntimeConfig;
import app.simplecloud.api.group.SourceConfig;
import app.simplecloud.api.group.SourceType;
import app.simplecloud.api.internal.web.ApiErrors;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.BlueprintsApi;
import app.simplecloud.api.web.models.ModelsCreateBlueprintRequest;
import app.simplecloud.api.web.models.ModelsCreateBlueprintResponse;
import app.simplecloud.api.web.models.ModelsRuntimeConfig;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;

/** Creates and deletes blueprints at the controller for groups and persistent servers. */
public final class BlueprintWriter {
    private static final Duration DELETE_RETRY_DELAY = Duration.ofMillis(200);
    private static final int DELETE_MAX_ATTEMPTS = 3;

    private final CloudApiOptions options;
    private final BlueprintsApi blueprintsApi;
    private final ServerUrlResolver serverUrlResolver;

    public BlueprintWriter(CloudApiOptions options, BlueprintsApi blueprintsApi) {
        this(options, blueprintsApi, new ManifestServerUrlResolver(options));
    }

    public BlueprintWriter(CloudApiOptions options,
                           BlueprintsApi blueprintsApi,
                           ServerUrlResolver serverUrlResolver) {
        this.options = options;
        this.blueprintsApi = blueprintsApi;
        this.serverUrlResolver = serverUrlResolver;
    }

    public static void validateInlineBlueprintSource(@Nullable CreateBlueprintRequest inlineBlueprint,
                                                     @Nullable SourceConfig requestedSource) {
        if (inlineBlueprint == null || requestedSource == null) {
            return;
        }

        if (requestedSource.getType() != null && requestedSource.getType() != SourceType.BLUEPRINT) {
            throw new IllegalArgumentException("createBlueprint requires source.type to be BLUEPRINT when source is provided");
        }
        if (hasText(requestedSource.getBlueprint())) {
            throw new IllegalArgumentException("createBlueprint cannot be combined with source.blueprint");
        }
        if (hasText(requestedSource.getImage())) {
            throw new IllegalArgumentException("createBlueprint cannot be combined with source.image");
        }
    }

    /**
     * Creates the blueprint and returns its ID. Looks up the download link in the server version manifest first
     * if the inline blueprint names a software and version but no server URL.
     */
    public String createBlueprint(String blueprintName, CreateBlueprintRequest inlineBlueprint) throws ApiException {
        String serverUrl = resolveServerUrl(inlineBlueprint);
        ModelsCreateBlueprintRequest apiRequest = mapCreateRequest(blueprintName, inlineBlueprint, serverUrl);
        ModelsCreateBlueprintResponse response = blueprintsApi.createBlueprint(options.getNetworkId(), apiRequest);

        String blueprintId = response.getBlueprintId();
        if (blueprintId == null || blueprintId.isBlank()) {
            throw new CloudApiException(CloudApiException.Reason.UNKNOWN, "Controller returned blueprint without a blueprint ID");
        }
        return blueprintId;
    }

    /**
     * Deletes the blueprint, retrying when the controller is unavailable. Keeps it without an error if a
     * group or persistent server still uses it.
     */
    public void deleteIfUnused(String blueprintId) throws ApiException {
        for (int attempt = 1; attempt < DELETE_MAX_ATTEMPTS; attempt++) {
            try {
                tryDeleteBlueprint(blueprintId);
                return;
            } catch (ApiException deleteFailure) {
                if (!isRetryable(deleteFailure.getCode())) {
                    throw deleteFailure;
                }
            }
            sleepQuietly(DELETE_RETRY_DELAY);
        }
        tryDeleteBlueprint(blueprintId);
    }

    private void tryDeleteBlueprint(String blueprintId) throws ApiException {
        try {
            blueprintsApi.deleteBlueprint(options.getNetworkId(), blueprintId.trim());
        } catch (ApiException deleteFailure) {
            boolean alreadyDeleted = deleteFailure.getCode() == 404;
            boolean stillInUse = deleteFailure.getCode() == 409;
            if (alreadyDeleted || stillInUse) {
                return;
            }
            throw deleteFailure;
        }
    }

    /**
     * Deletes the blueprint after creating its group or persistent server failed. If it was created despite the
     * failure, for example because only the answer got lost, the controller keeps the blueprint.
     *
     * @param resourceKind such as "group", for the error message
     * @throws CloudApiException if the blueprint could not be deleted, with {@code createFailure} as the cause
     */
    public void deleteAfterFailedCreation(String blueprintId, String resourceKind, ApiException createFailure) {
        try {
            deleteIfUnused(blueprintId);
        } catch (ApiException deleteFailure) {
            createFailure.addSuppressed(deleteFailure);
            CloudApiException rollbackFailure = ApiErrors.from(
                    "Failed to create " + resourceKind + " and rollback inline blueprint " + blueprintId,
                    createFailure
            );
            rollbackFailure.addSuppressed(deleteFailure);
            throw rollbackFailure;
        }
    }

    private boolean isRetryable(int statusCode) {
        return statusCode <= 0 || statusCode == 408 || statusCode == 429 || statusCode >= 500;
    }

    private ModelsCreateBlueprintRequest mapCreateRequest(
            String blueprintName,
            CreateBlueprintRequest inlineBlueprint,
            @Nullable String serverUrl
    ) {
        ModelsCreateBlueprintRequest apiRequest = new ModelsCreateBlueprintRequest();
        apiRequest.setName(blueprintName);
        apiRequest.setConfigurator(inlineBlueprint.getConfigurator());
        apiRequest.setMinecraftVersion(inlineBlueprint.getMinecraftVersion());
        apiRequest.setServerSoftware(inlineBlueprint.getServerSoftware());
        apiRequest.setServerUrl(serverUrl);
        apiRequest.setSoftwareVersion(inlineBlueprint.getSoftwareVersion());
        apiRequest.setWorkflowSteps(inlineBlueprint.getWorkflowSteps());

        RuntimeConfig runtimeConfig = inlineBlueprint.getRuntimeConfig();
        if (runtimeConfig != null) {
            ModelsRuntimeConfig apiRuntimeConfig = new ModelsRuntimeConfig();
            if (runtimeConfig.getType() != null) {
                apiRuntimeConfig.setType(runtimeConfig.getType().name().toLowerCase());
            }
            apiRuntimeConfig.setWith(runtimeConfig.getWith());
            apiRequest.setRuntimeConfig(apiRuntimeConfig);
        }

        return apiRequest;
    }

    private @Nullable String resolveServerUrl(CreateBlueprintRequest inlineBlueprint) {
        String explicitServerUrl = normalize(inlineBlueprint.getServerUrl());
        if (explicitServerUrl != null) {
            return explicitServerUrl;
        }

        String software = normalize(inlineBlueprint.getServerSoftware());
        String version = resolveRequestedVersion(inlineBlueprint);
        if (software == null || version == null) {
            return null;
        }

        String resolvedServerUrl = normalize(serverUrlResolver.resolve(software, version));
        if (resolvedServerUrl == null) {
            throw new IllegalArgumentException(
                    "No manifest download link found for software '" + software + "' and version '" + version + "'"
            );
        }
        return resolvedServerUrl;
    }

    private static boolean hasText(@Nullable String value) {
        return value != null && !value.isBlank();
    }

    private @Nullable String resolveRequestedVersion(CreateBlueprintRequest inlineBlueprint) {
        String minecraftVersion = normalize(inlineBlueprint.getMinecraftVersion());
        if (minecraftVersion != null) {
            return minecraftVersion;
        }
        return normalize(inlineBlueprint.getSoftwareVersion());
    }

    private @Nullable String normalize(@Nullable String value) {
        if (!hasText(value)) {
            return null;
        }
        return value.trim();
    }

    private void sleepQuietly(Duration delay) {
        try {
            Thread.sleep(delay.toMillis());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
