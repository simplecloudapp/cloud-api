package app.simplecloud.api.internal.networkcopy;

/**
 * Why the synchronizer loads a snapshot. The controller logs it from the request header {@code X-SC-State-Load-Reason}.
 */
enum LoadReason {
    START("start"),
    GAP("gap"),
    HISTORY("history"),
    INTERRUPTION("interruption"),
    CHECKSUM("checksum"),
    REFRESH("refresh"),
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
