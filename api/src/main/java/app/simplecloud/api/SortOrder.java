package app.simplecloud.api;

/**
 * The direction query results are sorted in.
 */
public enum SortOrder {
    /**
     * Smallest or oldest first.
     */
    ASC("asc"),
    /**
     * Largest or newest first.
     */
    DESC("desc");

    private final String value;

    SortOrder(String value) {
        this.value = value;
    }

    /**
     * Returns the value the controller expects for this order.
     *
     * @return {@code asc} or {@code desc}
     */
    public String getValue() {
        return value;
    }
}
