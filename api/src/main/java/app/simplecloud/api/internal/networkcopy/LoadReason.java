package app.simplecloud.api.internal.networkcopy;

/**
 * Why a client loads a snapshot of the network. The Controller logs the reason from the
 * {@code X-SC-State-Load-Reason} header.
 */
enum LoadReason {
    /** The client holds no copy yet: it just started, or copies were off. */
    START("start"),
    /** A batch the copy needed never arrived. */
    GAP("gap"),
    /** The Controller's database started another history. */
    HISTORY("history"),
    /** A batch is missing after the NATS connection was interrupted. */
    INTERRUPTION("interruption"),
    /** The copy's checksum differs from the Controller's. */
    CHECKSUM("checksum"),
    /** The periodic reload of a healthy copy. */
    REFRESH("refresh"),
    /** A state message or snapshot could not be read. */
    UNREADABLE("unreadable"),
    /** A successful write named no revision, so only a new snapshot shows it for sure. */
    NO_REVISION("no-revision");

    private final String headerValue;

    LoadReason(String headerValue) {
        this.headerValue = headerValue;
    }

    String headerValue() {
        return headerValue;
    }
}
