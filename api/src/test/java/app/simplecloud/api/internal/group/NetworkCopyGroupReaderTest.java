package app.simplecloud.api.internal.group;

import app.simplecloud.api.CloudApiException;
import app.simplecloud.api.group.Group;
import app.simplecloud.api.group.GroupQuery;
import app.simplecloud.api.group.GroupServerType;
import app.simplecloud.api.internal.networkcopy.NetworkCopies;
import build.buf.gen.simplecloud.controller.v2.NetworkState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static app.simplecloud.api.internal.networkcopy.StateRows.createId;
import static app.simplecloud.api.internal.networkcopy.StateRows.createGroup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkCopyGroupReaderTest {

    private static final NetworkState NETWORK = NetworkState.newBuilder()
            .addServerGroups(createGroup(2, "old").setCreatedAtMicros(1).addTags("eu"))
            .addServerGroups(createGroup(3, "new").setCreatedAtMicros(2).addTags("eu"))
            .addServerGroups(createGroup(1, "also new").setCreatedAtMicros(2).setType("PROXY"))
            .build();

    private final NetworkCopyGroupReader reader =
            new NetworkCopyGroupReader(NetworkCopies.createContents(NETWORK));

    @Test
    void listsGroupsLikeTheController() {
        assertEquals(List.of("also new", "new", "old"), listNames(null));
        assertEquals(List.of("also new"), listNames(GroupQuery.create().filterByType(GroupServerType.PROXY)));
        assertEquals(List.of("new"), listNames(GroupQuery.create().filterByTag("eu").limit(1)));
    }

    @Test
    void givesEachCallerItsOwnList() {
        reader.listGroups(GroupListRequest.capture(null)).join().clear();

        assertFalse(reader.listGroups(GroupListRequest.capture(null)).join().isEmpty());
    }

    @Test
    void findsGroups() {
        assertEquals("old", reader.findGroupById(createId(2)).join().orElseThrow().getName());
        assertEquals(createId(3), reader.findGroupByName("new").join().orElseThrow().getServerGroupId());
        assertTrue(reader.findGroupById(createId(9)).join().isEmpty());
        assertTrue(reader.findGroupByName("New").join().isEmpty());
    }

    @Test
    void rejectsInvalidFilters() {
        assertRejected(GroupQuery.create().filterByType(GroupServerType.UNKNOWN_SERVER));
        assertRejected(GroupQuery.create().filterByTag("eu,us"));
        assertRejected(GroupQuery.create().limit(501));
    }

    private List<String> listNames(GroupQuery query) {
        List<Group> groups = reader.listGroups(GroupListRequest.capture(query)).join();
        return groups.stream().map(Group::getName).toList();
    }

    private static void assertRejected(GroupQuery query) {
        CloudApiException rejection = assertThrows(CloudApiException.class, () -> GroupListRequest.capture(query));
        assertEquals(CloudApiException.Reason.INVALID_REQUEST, rejection.getReason());
    }
}
