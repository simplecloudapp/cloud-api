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
 * Creates and deletes the blueprint that belongs to a group or persistent server, together with its owner.
 */
public final class InlineBlueprintLifecycle {
    private static final Duration DELETE_RETRY_DELAY = Duration.ofMillis(200);
    private static final int DELETE_MAX_ATTEMPTS = 3;
    private static final Duration OWNER_LOOKUP_RETRY_DELAY = Duration.ofMillis(200);
    private static final int OWNER_LOOKUP_MAX_ATTEMPTS = 3;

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
     * Creates the blueprint, then its owner. If the owner was not created, deletes the blueprint again.
     *
     * @throws ApiException if the owner could not be created. If looking for the owner failed too, the blueprint is
     * kept and that failure is added as suppressed.
     * @throws CloudApiException if the owner was not created and its blueprint could not be deleted either
     */
    public <T> T createWithBlueprint(BlueprintOwner<T> owner, CreateBlueprintRequest blueprint) throws ApiException {
        String blueprintId = createBlueprint(owner.getName(), blueprint);
        try {
            return owner.createWithBlueprint(blueprintId);
        } catch (ApiException createFailure) {
            cleanUpFailedCreation(owner, blueprintId, createFailure);
            throw createFailure;
        }
    }

    /**
     * Creates the blueprint and returns its ID. Looks up the download link in the server version manifest first
     * if the request names a software and version but no server URL.
     */
    private String createBlueprint(String blueprintName, CreateBlueprintRequest request) throws ApiException {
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

    private void cleanUpFailedCreation(BlueprintOwner<?> owner, String blueprintId, ApiException createFailure) {
        boolean ownerExists;
        try {
            ownerExists = checkOwnerExists(owner, blueprintId, createFailure);
        } catch (ApiException lookupFailure) {
            createFailure.addSuppressed(ApiErrors.from(lookupFailure));
            return;
        } catch (RuntimeException lookupFailure) {
            createFailure.addSuppressed(lookupFailure);
            return;
        }

        if (!ownerExists) {
            rollBackBlueprint(owner.getKind(), blueprintId, createFailure);
        }
    }

    /** Looks several times, because the controller can briefly miss an owner that was just created. */
    private boolean checkOwnerExists(
            BlueprintOwner<?> owner,
            String blueprintId,
            ApiException createFailure
    ) throws ApiException {
        if (!mayHaveCreatedOwner(createFailure)) {
            return false;
        }
        for (int attempt = 1; attempt < OWNER_LOOKUP_MAX_ATTEMPTS; attempt++) {
            boolean ownerExists = owner.existsWithBlueprint(blueprintId);
            if (ownerExists) {
                return true;
            }
            sleepQuietly(OWNER_LOOKUP_RETRY_DELAY);
        }
        return owner.existsWithBlueprint(blueprintId);
    }

    /**
     * Deletes the blueprint of an owner that was not created.
     *
     * @throws CloudApiException if the blueprint could not be deleted, with {@code createFailure} as the cause
     */
    private void rollBackBlueprint(String ownerKind, String blueprintId, ApiException createFailure) {
        try {
            deleteBlueprintIfUnused(blueprintId);
        } catch (ApiException deleteFailure) {
            createFailure.addSuppressed(deleteFailure);
            CloudApiException rollbackFailure = ApiErrors.from(
                    "Failed to create " + ownerKind + " and rollback inline blueprint " + blueprintId,
                    createFailure
            );
            rollbackFailure.addSuppressed(deleteFailure);
            throw rollbackFailure;
        }
    }

    private boolean mayHaveCreatedOwner(ApiException createFailure) {
        int statusCode = createFailure.getCode();
        return statusCode <= 0 || statusCode == 408 || statusCode >= 500;
    }

    private boolean isRetryable(int statusCode) {
        return statusCode <= 0 || statusCode == 408 || statusCode == 429 || statusCode >= 500;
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
}
