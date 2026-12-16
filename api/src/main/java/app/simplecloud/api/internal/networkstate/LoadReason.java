package app.simplecloud.api.internal.networkstate;

/**
 * Why a client loads the network state; the controller counts loads by these values.
 */
public enum LoadReason {
    START("start"),
    GAP("gap"),
    HISTORY("history"),
    CHECKSUM("checksum"),
    REFRESH("refresh"),
    UNREADABLE("unreadable"),
    NO_REVISION("no-revision");

    private final String headerValue;

    LoadReason(String headerValue) {
        this.headerValue = headerValue;
    }

    String headerValue() {
        return headerValue;
    }
}
