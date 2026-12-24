package app.simplecloud.api.internal.networkcopy;

/** Why a client loads the network. The controller logs it, so its operators see how often copies go wrong. */
enum LoadReason {
    START("start"),
    // The controller has no name of its own for this.
    COPIES_WERE_OFF("start"),
    GAP("gap"),
    HISTORY("history"),
    CHECKSUM("checksum"),
    UNREADABLE("unreadable"),
    WRITE_WITHOUT_REVISION("no-revision");

    private final String headerValue;

    LoadReason(String headerValue) {
        this.headerValue = headerValue;
    }

    String getHeaderValue() {
        return headerValue;
    }
}
