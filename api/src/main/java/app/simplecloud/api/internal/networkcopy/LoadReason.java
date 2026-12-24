package app.simplecloud.api.internal.networkcopy;

/** Why a client loads the network. The controller logs it, so its operators see how often copies go wrong. */
enum LoadReason {
    START("start"),
    MISSED_BATCH("gap"),
    OTHER_HISTORY("history"),
    WRONG_CHECKSUM("checksum"),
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
