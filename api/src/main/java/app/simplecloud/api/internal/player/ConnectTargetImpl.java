package app.simplecloud.api.internal.player;

import app.simplecloud.api.player.ConnectTarget;
import app.simplecloud.api.player.ServerSelectionMode;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

public record ConnectTargetImpl(
        Kind kind, String nameOrId, @Nullable ServerSelectionMode selectionMode) implements ConnectTarget {

    public ConnectTargetImpl {
        Objects.requireNonNull(nameOrId, kind.parameterName());
    }

    @Override
    public String toString() {
        String mode = selectionMode != null ? ", selectionMode=" + selectionMode : "";
        return "ConnectTarget[" + kind.parameterName() + "=" + nameOrId + mode + "]";
    }

    public enum Kind {
        SERVER_ID("serverId"),
        SERVER_NAME("serverName"),
        GROUP_ID("groupId"),
        GROUP_NAME("groupName"),
        PERSISTENT_SERVER_ID("persistentServerId"),
        REGISTERED_SERVER_NAME("registeredServerName");

        private final String parameterName;

        Kind(String parameterName) {
            this.parameterName = parameterName;
        }

        public String parameterName() {
            return parameterName;
        }
    }
}
