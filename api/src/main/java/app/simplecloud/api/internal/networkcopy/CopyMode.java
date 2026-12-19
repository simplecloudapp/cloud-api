package app.simplecloud.api.internal.networkcopy;

/**
 * What the Controller lets the clients of a network do with their copy. The Controller sets it per network.
 */
enum CopyMode {
    /** Clients keep no copy. Every read uses HTTP. */
    OFF,
    /** Clients keep the copy in step and check it, but read over HTTP. */
    SYNC,
    /** Clients keep the copy in step and answer reads from it while it is confirmed. */
    ANSWER
}
