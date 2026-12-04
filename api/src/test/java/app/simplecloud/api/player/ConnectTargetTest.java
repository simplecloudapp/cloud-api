package app.simplecloud.api.player;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import app.simplecloud.api.group.Group;
import org.junit.jupiter.api.Test;

class ConnectTargetTest {

    @Test
    void factoriesRejectNull() {
        assertThrows(NullPointerException.class, () -> ConnectTarget.serverName(null));
        assertThrows(NullPointerException.class, () -> ConnectTarget.groupId(null, ServerSelectionMode.FIRST));
        assertThrows(NullPointerException.class, () -> ConnectTarget.group((Group) null));
        assertThrows(NullPointerException.class, () -> ConnectTarget.registeredServerName(null));
    }

    @Test
    void equalsComparesKindValueAndSelectionMode() {
        assertEquals(ConnectTarget.groupName("lobby"), ConnectTarget.groupName("lobby", null));
        assertNotEquals(ConnectTarget.groupName("lobby"), ConnectTarget.groupName("lobby", ServerSelectionMode.RANDOM));
        assertNotEquals(ConnectTarget.serverName("lobby"), ConnectTarget.registeredServerName("lobby"));
    }
}
