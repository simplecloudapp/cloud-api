package app.simplecloud.api.group;

/**
 * Where the files of a new server come from.
 */
public enum SourceType {
    /**
     * The server is set up from a {@link app.simplecloud.api.blueprint.Blueprint}.
     */
    BLUEPRINT,

    /**
     * The server runs a container image, such as {@code ghcr.io/user/custom-image:latest}.
     */
    IMAGE
}
