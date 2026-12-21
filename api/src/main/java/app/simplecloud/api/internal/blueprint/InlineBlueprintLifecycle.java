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
import app.simplecloud.api.web.models.ModelsSourceConfig;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;

/**
 * Creates and deletes the blueprint that belongs to a group or persistent server, together with that resource.
 */
public final class InlineBlueprintLifecycle {
    private static final Duration DELETE_RETRY_DELAY = Duration.ofMillis(200);
    private static final int DELETE_MAX_ATTEMPTS = 3;
    private static final Duration RECONCILE_RETRY_DELAY = Duration.ofMillis(200);
    private static final int RECONCILE_MAX_ATTEMPTS = 3;

    private final CloudApiOptions options;
    private final BlueprintsApi blueprintsApi;
    private final ServerUrlResolver serverUrlResolver;

    public InlineBlueprintLifecycle(CloudApiOptions options, BlueprintsApi blueprintsApi) {
        this(options, blueprintsApi, new ManifestServerUrlResolver(options));
    }

    public InlineBlueprintLifecycle(CloudApiOptions options,
                                  BlueprintsApi blueprintsApi,
                                  ServerUrlResolver serverUrlResolver) {
        this.options = options;
        this.blueprintsApi = blueprintsApi;
        this.serverUrlResolver = serverUrlResolver;
    }

    public void validateInlineBlueprintSource(@Nullable CreateBlueprintRequest createBlueprint,
                                              @Nullable SourceConfig requestedSource) {
        if (createBlueprint == null || requestedSource == null) {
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
     * if the request names a software and version but no server URL.
     */
    public String createBlueprint(String blueprintName, CreateBlueprintRequest request) throws ApiException {
        String serverUrl = resolveServerUrl(request);
        ModelsCreateBlueprintRequest apiRequest = mapCreateRequest(blueprintName, request, serverUrl);
        ModelsCreateBlueprintResponse response = blueprintsApi.createBlueprint(options.getNetworkId(), apiRequest);

        String blueprintId = response.getBlueprintId();
        if (blueprintId == null || blueprintId.isBlank()) {
            throw new CloudApiException(CloudApiException.Reason.UNKNOWN, "Controller returned blueprint without a blueprint ID");
        }
        return blueprintId;
    }

    @Nullable
    public String getReferencedBlueprintId(@Nullable ModelsSourceConfig source) {
        return source == null ? null : normalize(source.getBlueprint());
    }

    /**
     * Deletes the blueprint, retrying when the controller is unavailable. Keeps it without an error if another
     * group or persistent server still uses it.
     */
    public void deleteBlueprintIfUnused(String blueprintId) throws ApiException {
        for (int attempt = 1; attempt < DELETE_MAX_ATTEMPTS; attempt++) {
            try {
                deleteBlueprintUnlessInUse(blueprintId);
                return;
            } catch (ApiException deleteFailure) {
                if (!isRetryable(deleteFailure.getCode())) {
                    throw deleteFailure;
                }
            }
            sleepQuietly(DELETE_RETRY_DELAY);
        }
        deleteBlueprintUnlessInUse(blueprintId);
    }

    private void deleteBlueprintUnlessInUse(String blueprintId) throws ApiException {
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
     * Finds out whether a failed create request left no resource behind. If the failure alone doesn't tell, looks
     * for the resource several times, with a wait in between.
     *
     * @return false if the resource exists, or if the lookup failed. A lookup failure is added to
     * {@code createFailure} as suppressed.
     */
    public boolean confirmNotCreated(ApiException createFailure, CreatedResourceCheck createdResourceCheck) {
        if (!mayHaveCreatedResource(createFailure)) {
            return true;
        }

        try {
            boolean resourceExists = waitForResource(createdResourceCheck);
            return !resourceExists;
        } catch (ApiException lookupFailure) {
            createFailure.addSuppressed(ApiErrors.from(lookupFailure));
            return false;
        } catch (RuntimeException lookupFailure) {
            createFailure.addSuppressed(lookupFailure);
            return false;
        }
    }

    /**
     * Deletes the inline blueprint of a resource that was not created.
     *
     * @param resourceKind names the resource in the failure message, for example {@code "group"}
     * @throws CloudApiException if the blueprint could not be deleted, with {@code createFailure} as the cause
     */
    public void rollBackBlueprint(String resourceKind, String blueprintId, ApiException createFailure) {
        try {
            deleteBlueprintIfUnused(blueprintId);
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

    private boolean mayHaveCreatedResource(ApiException createFailure) {
        int statusCode = createFailure.getCode();
        return statusCode <= 0 || statusCode == 408 || statusCode >= 500;
    }

    private boolean isRetryable(int statusCode) {
        return statusCode <= 0 || statusCode == 408 || statusCode == 429 || statusCode >= 500;
    }

    private boolean waitForResource(CreatedResourceCheck createdResourceCheck) throws ApiException {
        for (int attempt = 1; attempt <= RECONCILE_MAX_ATTEMPTS; attempt++) {
            boolean resourceExists = createdResourceCheck.resourceExists();
            if (resourceExists) {
                return true;
            }
            if (attempt < RECONCILE_MAX_ATTEMPTS) {
                sleepQuietly(RECONCILE_RETRY_DELAY);
            }
        }
        return false;
    }

    private ModelsCreateBlueprintRequest mapCreateRequest(
            String blueprintName,
            CreateBlueprintRequest request,
            @Nullable String serverUrl
    ) {
        ModelsCreateBlueprintRequest apiRequest = new ModelsCreateBlueprintRequest();
        apiRequest.setName(blueprintName);
        apiRequest.setConfigurator(request.getConfigurator());
        apiRequest.setMinecraftVersion(request.getMinecraftVersion());
        apiRequest.setServerSoftware(request.getServerSoftware());
        apiRequest.setServerUrl(serverUrl);
        apiRequest.setSoftwareVersion(request.getSoftwareVersion());
        apiRequest.setWorkflowSteps(request.getWorkflowSteps());

        RuntimeConfig runtimeConfig = request.getRuntimeConfig();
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

    private @Nullable String resolveServerUrl(CreateBlueprintRequest request) {
        String explicitServerUrl = normalize(request.getServerUrl());
        if (explicitServerUrl != null) {
            return explicitServerUrl;
        }

        String software = normalize(request.getServerSoftware());
        String version = resolveRequestedVersion(request);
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

    private boolean hasText(@Nullable String value) {
        return value != null && !value.isBlank();
    }

    private @Nullable String resolveRequestedVersion(CreateBlueprintRequest request) {
        String minecraftVersion = normalize(request.getMinecraftVersion());
        if (minecraftVersion != null) {
            return minecraftVersion;
        }
        return normalize(request.getSoftwareVersion());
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

    @FunctionalInterface
    public interface ServerUrlResolver {
        @Nullable String resolve(String software, String version);
    }

    /**
     * Checks whether the resource that references the inline blueprint exists.
     */
    @FunctionalInterface
    public interface CreatedResourceCheck {
        boolean resourceExists() throws ApiException;
    }
}
