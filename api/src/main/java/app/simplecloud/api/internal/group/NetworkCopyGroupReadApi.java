package app.simplecloud.api.internal.group;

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
 * A lookup that finds nothing in the copy ends there, even if the caller learned the ID from another server.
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
        List<ModelsServerGroupSummary> matching = contents.listGroupSummaries(query);
        return CompletableFuture.completedFuture(toGroups(matching));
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
