package app.simplecloud.api.internal.group;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Answers from the network copy. A lookup of a single group that the copy lacks goes to the controller, because an id
 * or a name learned outside this client, such as from another server, can be ahead of the copy.
 */
final class NetworkCopyGroupReadApi implements InternalGroupReadApi {
    private final NetworkContents contents;
    private final HttpGroupReadApi httpReadApi;

    NetworkCopyGroupReadApi(NetworkContents contents, HttpGroupReadApi httpReadApi) {
        this.contents = contents;
        this.httpReadApi = httpReadApi;
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        ModelsServerGroupSummary summary = contents.findGroupSummaryByName(name);
        if (summary == null) {
            return httpReadApi.findGroupByName(name);
        }
        return CompletableFuture.completedFuture(Optional.of(new GroupImpl(summary)));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        ModelsServerGroupSummary summary = contents.findGroupSummaryById(id);
        if (summary == null) {
            return httpReadApi.findGroupById(id);
        }
        return CompletableFuture.completedFuture(Optional.of(new GroupImpl(summary)));
    }

    @Override
    public CompletableFuture<List<Group>> getAllGroups(@Nullable GroupQuery query) {
        try {
            List<ModelsServerGroupSummary> matching = contents.listGroupSummaries(query);
            return CompletableFuture.completedFuture(toGroups(matching));
        } catch (CloudApiException invalidQuery) {
            return CompletableFuture.failedFuture(invalidQuery);
        }
    }

    private static List<Group> toGroups(List<ModelsServerGroupSummary> summaries) {
        List<Group> groups = new ArrayList<>(summaries.size());
        for (ModelsServerGroupSummary summary : summaries) {
            groups.add(new GroupImpl(summary));
        }
        return Collections.unmodifiableList(groups);
    }
}
