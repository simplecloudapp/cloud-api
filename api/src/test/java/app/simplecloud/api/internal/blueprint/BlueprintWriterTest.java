package app.simplecloud.api.internal.blueprint;

import app.simplecloud.api.CloudApiOptions;
import app.simplecloud.api.blueprint.CreateBlueprintRequest;
import app.simplecloud.api.web.ApiException;
import app.simplecloud.api.web.apis.BlueprintsApi;
import app.simplecloud.api.web.models.ModelsCreateBlueprintRequest;
import app.simplecloud.api.web.models.ModelsCreateBlueprintResponse;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BlueprintWriterTest {

    private final RecordingBlueprintsApi blueprintsApi = new RecordingBlueprintsApi();
    private final List<String> manifestLookups = new ArrayList<>();

    @Test
    void createBlueprint_explicitServerUrlSkipsTheManifest() throws ApiException {
        CreateBlueprintRequest inlineBlueprint = CreateBlueprintRequest.builder()
                .serverSoftware("paper")
                .minecraftVersion("1.21.11")
                .serverUrl(" https://example.com/own.jar ")
                .build();

        blueprintWriterWithLink("https://example.com/manifest.jar").createBlueprint("Lobby", inlineBlueprint);

        assertEquals(List.of(), manifestLookups);
        assertEquals("https://example.com/own.jar", blueprintsApi.createRequests.getFirst().getServerUrl());
    }

    @Test
    void createBlueprint_withoutSoftwareOrVersionSkipsTheManifest() throws ApiException {
        BlueprintWriter blueprintWriter = blueprintWriterWithLink("https://example.com/manifest.jar");

        blueprintWriter.createBlueprint("Lobby", CreateBlueprintRequest.builder().serverSoftware("paper").build());
        blueprintWriter.createBlueprint("Lobby", CreateBlueprintRequest.builder().minecraftVersion("1.21.11").build());

        assertEquals(List.of(), manifestLookups);
        assertNull(blueprintsApi.createRequests.get(0).getServerUrl());
        assertNull(blueprintsApi.createRequests.get(1).getServerUrl());
    }

    @Test
    void createBlueprint_missingDownloadLinkFailsBeforeTheBlueprintIsCreated() {
        CreateBlueprintRequest inlineBlueprint = CreateBlueprintRequest.builder()
                .serverSoftware("paper")
                .minecraftVersion("1.21.11")
                .softwareVersion("build-7")
                .build();

        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> blueprintWriterWithLink(null).createBlueprint("Lobby", inlineBlueprint)
        );

        assertEquals("No manifest download link found for software 'paper' and version '1.21.11'", failure.getMessage());
        assertEquals(List.of("paper 1.21.11"), manifestLookups);
        assertEquals(List.of(), blueprintsApi.createRequests);
    }

    private BlueprintWriter blueprintWriterWithLink(String manifestLink) {
        CloudApiOptions options = CloudApiOptions.builder().networkId("test-network").networkSecret("test-secret").build();
        return new BlueprintWriter(options, blueprintsApi, (software, version) -> {
            manifestLookups.add(software + " " + version);
            return manifestLink;
        });
    }

    private static final class RecordingBlueprintsApi extends BlueprintsApi {
        private final List<ModelsCreateBlueprintRequest> createRequests = new ArrayList<>();

        @Override
        public ModelsCreateBlueprintResponse createBlueprint(String networkId, ModelsCreateBlueprintRequest request) {
            createRequests.add(request);
            return new ModelsCreateBlueprintResponse().blueprintId("bp-1");
        }
    }
}
