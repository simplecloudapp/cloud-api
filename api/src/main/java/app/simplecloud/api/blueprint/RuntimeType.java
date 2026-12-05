package app.simplecloud.api.blueprint;

/**
 * How the serverhost runs the server process.
 */
public enum RuntimeType {
    /**
     * Runs a jar with Java.
     */
    JAVA,

    /**
     * Runs an executable directly.
     */
    BINARY
}
