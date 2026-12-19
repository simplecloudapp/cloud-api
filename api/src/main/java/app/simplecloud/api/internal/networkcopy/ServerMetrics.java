package app.simplecloud.api.internal.networkcopy;

/**
 * The fresh metrics of one server, as a pulse or snapshot carries them.
 *
 * @param lastActivity the last activity as the HTTP API formats it, or an empty string if the server reported none
 */
record ServerMetrics(String serverId, int playerCount, double cpuUsage, double memoryUsage, String lastActivity) {
}
