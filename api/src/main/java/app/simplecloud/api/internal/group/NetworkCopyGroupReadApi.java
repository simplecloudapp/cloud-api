package app.simplecloud.api.internal.group;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.internal.networkcopy.ModelCopies;
import app.simplecloud.api.internal.networkcopy.NetworkContents;
import app.simplecloud.api.web.models.ModelsServerGroupSummary;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Answers from the network copy. What the copy lacks does not exist for this client, so no lookup goes to the
 * controller. The copy holds every change this client wrote or got an event of; an id learned elsewhere, such as from
 * another server, can be newer than the copy.
 */
final class NetworkCopyGroupReadApi implements InternalGroupReadApi {
    private final NetworkContents contents;

    NetworkCopyGroupReadApi(NetworkContents contents) {
        this.contents = contents;
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupByName(String name) {
        ModelsServerGroupSummary summary = contents.findGroupSummaryByName(name);
        if (summary == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return CompletableFuture.completedFuture(Optional.of(toGroup(summary)));
    }

    @Override
    public CompletableFuture<Optional<Group>> findGroupById(String id) {
        ModelsServerGroupSummary summary = contents.findGroupSummaryById(id);
        if (summary == null) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return CompletableFuture.completedFuture(Optional.of(toGroup(summary)));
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
            groups.add(toGroup(summary));
        }
        return Collections.unmodifiableList(groups);
    }

    // The copy's summaries are shared with every read, so each caller gets its own, which it may change.
    private static Group toGroup(ModelsServerGroupSummary summary) {
        return new GroupImpl(ModelCopies.copyDeeply(summary));
    }
}
