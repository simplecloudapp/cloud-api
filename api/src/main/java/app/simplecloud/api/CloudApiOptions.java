package app.simplecloud.api;

import app.simplecloud.api.cache.CacheConfig;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Connection Options for Cloud Api.
 */
public final class CloudApiOptions {

    private static final Logger LOGGER = Logger.getLogger(CloudApiOptions.class.getName());
    private static final Pattern DURATION_PATTERN = Pattern.compile("^(\\d+)(ms|s|m|h)$");
    /**
     * The options read from the environment variables, see {@link Builder#Builder()}.
     */
    public static final CloudApiOptions DEFAULT = new Builder().build();

    private final String natsUrl;
    private final Duration natsFailoverReconnectAfter;
    private final String controllerUrl;
    private final @Nullable String component;
    private final String networkId;
    private final String networkSecret;
    private final String serverVersionManifestUrl;
    private final CacheConfig cacheConfig;
    private final Duration httpConnectTimeout;
    private final Duration httpReadTimeout;
    private final Duration httpWriteTimeout;

    private CloudApiOptions(Builder builder) {
        this.natsUrl = builder.natsUrl;
        this.natsFailoverReconnectAfter = builder.natsFailoverReconnectAfter;
        this.controllerUrl = builder.controllerUrl;
        this.component = builder.component;
        this.networkId = builder.networkId;
        this.networkSecret = builder.networkSecret;
        this.serverVersionManifestUrl = builder.serverVersionManifestUrl;
        this.cacheConfig = builder.cacheConfig;
        this.httpConnectTimeout = builder.httpConnectTimeout;
        this.httpReadTimeout = builder.httpReadTimeout;
        this.httpWriteTimeout = builder.httpWriteTimeout;
    }

    /**
     * Returns the URL of the NATS server.
     *
     * @return the NATS URL
     */
    public String getNatsUrl() {
        return natsUrl;
    }

    /**
     * Returns how long the NATS connection may stay disconnected before it is built again.
     *
     * @return the duration, zero if turned off
     */
    public Duration getNatsFailoverReconnectAfter() {
        return natsFailoverReconnectAfter;
    }

    /**
     * Returns the URL of the controller's REST API.
     *
     * @return the controller URL
     */
    public String getControllerUrl() {
        return controllerUrl;
    }

    /**
     * Returns the name of the component that uses the API, mainly for debugging.
     *
     * @return the component, or null if not set
     */
    public @Nullable String getComponent() {
        return component;
    }

    /**
     * Returns the ID of the network.
     *
     * @return the network ID
     */
    public String getNetworkId() {
        return networkId;
    }

    /**
     * Returns the secret of the network, used for the REST API and NATS.
     *
     * @return the network secret
     */
    public String getNetworkSecret() {
        return networkSecret;
    }

    /**
     * Returns the URL of the manifest that is used to find the download URL of the server software when a created blueprint has none.
     *
     * @return the manifest URL
     */
    public String getServerVersionManifestUrl() {
        return serverVersionManifestUrl;
    }

    /**
     * Returns the cache config.
     *
     * @return the cache config
     */
    public CacheConfig getCacheConfig() {
        return cacheConfig;
    }

    /**
     * Returns how long to wait for a connection to the controller.
     *
     * @return the connect timeout
     */
    public Duration getHttpConnectTimeout() {
        return httpConnectTimeout;
    }

    /**
     * Returns how long to wait for an answer from the controller.
     *
     * @return the read timeout
     */
    public Duration getHttpReadTimeout() {
        return httpReadTimeout;
    }

    /**
     * Returns how long sending a request to the controller may take.
     *
     * @return the write timeout
     */
    public Duration getHttpWriteTimeout() {
        return httpWriteTimeout;
    }

    /**
     * Creates a builder with the defaults from the environment variables.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Builds {@link CloudApiOptions}.
     */
    public static class Builder {
        private String natsUrl;
        private Duration natsFailoverReconnectAfter;
        private String controllerUrl;
        private @Nullable String component;
        private String networkId;
        private String networkSecret;
        private String serverVersionManifestUrl;
        private CacheConfig cacheConfig = CacheConfig.DEFAULT;
        private Duration httpConnectTimeout = Duration.ofSeconds(5);
        private Duration httpReadTimeout = Duration.ofSeconds(15);
        private Duration httpWriteTimeout = Duration.ofSeconds(10);

        /**
         * Creates a builder with these defaults:
         *
         * <ul>
         *   <li>{@code SIMPLECLOUD_NATS_URL}, else {@code wss://nats.simplecloud.app:443}</li>
         *   <li>{@code SIMPLECLOUD_NATS_FAILOVER_RECONNECT_AFTER}, such as {@code 30s} or {@code PT30S}, else 30 seconds</li>
         *   <li>{@code SIMPLECLOUD_CONTROLLER_URL}, else {@code https://controller.simplecloud.app}</li>
         *   <li>{@code SIMPLECLOUD_NETWORK_ID}, else {@code default}</li>
         *   <li>{@code SIMPLECLOUD_NETWORK_SECRET}, else empty</li>
         *   <li>{@code SIMPLECLOUD_SERVER_VERSION_MANIFEST_URL}, else the manifest of the simplecloud-manifest repository</li>
         * </ul>
         */
        public Builder() {
            this.natsUrl = System.getenv().getOrDefault("SIMPLECLOUD_NATS_URL", "wss://nats.simplecloud.app:443");
            this.natsFailoverReconnectAfter =
                    parseDuration(System.getenv("SIMPLECLOUD_NATS_FAILOVER_RECONNECT_AFTER"), Duration.ofSeconds(30));
            this.controllerUrl =
                    System.getenv().getOrDefault("SIMPLECLOUD_CONTROLLER_URL", "https://controller.simplecloud.app");
            this.networkId = System.getenv().getOrDefault("SIMPLECLOUD_NETWORK_ID", "default");
            this.networkSecret = System.getenv().getOrDefault("SIMPLECLOUD_NETWORK_SECRET", "");
            this.serverVersionManifestUrl = System.getenv()
                    .getOrDefault(
                            "SIMPLECLOUD_SERVER_VERSION_MANIFEST_URL",
                            "https://raw.githubusercontent.com/simplecloudapp/simplecloud-manifest/refs/heads/main/server_versions.json");
        }

        /**
         * Sets the URL of the NATS server.
         *
         * @param natsUrl the NATS URL
         * @return this builder
         */
        public Builder natsUrl(String natsUrl) {
            this.natsUrl = natsUrl;
            return this;
        }

        /**
         * Sets how long the NATS connection may stay disconnected before it is built again.
         *
         * @param natsFailoverReconnectAfter the duration, zero to turn it off
         * @return this builder
         * @throws IllegalArgumentException if it is null or negative
         */
        public Builder natsFailoverReconnectAfter(Duration natsFailoverReconnectAfter) {
            if (natsFailoverReconnectAfter == null) {
                throw new IllegalArgumentException("natsFailoverReconnectAfter must not be null");
            }
            if (natsFailoverReconnectAfter.isNegative()) {
                throw new IllegalArgumentException("natsFailoverReconnectAfter must be >= 0");
            }
            this.natsFailoverReconnectAfter = natsFailoverReconnectAfter;
            return this;
        }

        /**
         * Sets the URL of the controller's REST API.
         *
         * @param controllerUrl the controller URL
         * @return this builder
         */
        public Builder controllerUrl(String controllerUrl) {
            this.controllerUrl = controllerUrl;
            return this;
        }

        /**
         * Sets the name of the component that uses the API. It is sent to the controller with every request.
         *
         * @param component the component, such as {@code velocity}
         * @return this builder
         */
        public Builder component(@Nullable String component) {
            this.component = component;
            return this;
        }

        /**
         * Sets the ID of the network.
         *
         * @param networkId the network ID
         * @return this builder
         */
        public Builder networkId(String networkId) {
            this.networkId = networkId;
            return this;
        }

        /**
         * Sets the secret of the network.
         *
         * @param networkSecret the network secret
         * @return this builder
         */
        public Builder networkSecret(String networkSecret) {
            this.networkSecret = networkSecret;
            return this;
        }

        /**
         * Sets the URL of the server version manifest.
         *
         * @param serverVersionManifestUrl the manifest URL
         * @return this builder
         */
        public Builder serverVersionManifestUrl(String serverVersionManifestUrl) {
            this.serverVersionManifestUrl = serverVersionManifestUrl;
            return this;
        }

        /**
         * Sets the cache config.
         *
         * @param cacheConfig the cache config
         * @return this builder
         */
        public Builder cache(CacheConfig cacheConfig) {
            this.cacheConfig = cacheConfig;
            return this;
        }

        /**
         * Turns the cache off, so every read goes to the controller.
         *
         * @return this builder
         */
        public Builder disableCache() {
            this.cacheConfig = CacheConfig.DISABLED;
            return this;
        }

        /**
         * Sets how long to wait for a connection to the controller. Defaults to 5 seconds.
         *
         * @param httpConnectTimeout the timeout
         * @return this builder
         * @throws IllegalArgumentException if it is null or negative
         */
        public Builder httpConnectTimeout(Duration httpConnectTimeout) {
            if (httpConnectTimeout == null || httpConnectTimeout.isNegative()) {
                throw new IllegalArgumentException("httpConnectTimeout must be >= 0");
            }
            this.httpConnectTimeout = httpConnectTimeout;
            return this;
        }

        /**
         * Sets how long to wait for an answer from the controller. Defaults to 15 seconds.
         *
         * @param httpReadTimeout the timeout
         * @return this builder
         * @throws IllegalArgumentException if it is null or negative
         */
        public Builder httpReadTimeout(Duration httpReadTimeout) {
            if (httpReadTimeout == null || httpReadTimeout.isNegative()) {
                throw new IllegalArgumentException("httpReadTimeout must be >= 0");
            }
            this.httpReadTimeout = httpReadTimeout;
            return this;
        }

        /**
         * Sets how long sending a request to the controller may take. Defaults to 10 seconds.
         *
         * @param httpWriteTimeout the timeout
         * @return this builder
         * @throws IllegalArgumentException if it is null or negative
         */
        public Builder httpWriteTimeout(Duration httpWriteTimeout) {
            if (httpWriteTimeout == null || httpWriteTimeout.isNegative()) {
                throw new IllegalArgumentException("httpWriteTimeout must be >= 0");
            }
            this.httpWriteTimeout = httpWriteTimeout;
            return this;
        }

        /**
         * Builds the options.
         *
         * @return the options
         */
        public CloudApiOptions build() {
            return new CloudApiOptions(this);
        }
    }

    static Duration parseDuration(@Nullable String raw, Duration defaultValue) {
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        String value = raw.trim();
        try {
            Matcher matcher = DURATION_PATTERN.matcher(value.toLowerCase(Locale.ROOT));
            Duration duration = matcher.matches()
                    ? Duration.of(Long.parseLong(matcher.group(1)), unitOf(matcher.group(2)))
                    : Duration.parse(value);
            if (!duration.isNegative()) {
                return duration;
            }
        } catch (DateTimeParseException | ArithmeticException | NumberFormatException ignored) {
        }
        LOGGER.warning("Invalid SIMPLECLOUD_NATS_FAILOVER_RECONNECT_AFTER value '" + raw + "', using " + defaultValue
                + ". Use values like 30s, 2m, 1h, 500ms, or ISO-8601 (e.g. PT30S).");
        return defaultValue;
    }

    private static ChronoUnit unitOf(String suffix) {
        return switch (suffix) {
            case "ms" -> ChronoUnit.MILLIS;
            case "s" -> ChronoUnit.SECONDS;
            case "m" -> ChronoUnit.MINUTES;
            default -> ChronoUnit.HOURS;
        };
    }
}
