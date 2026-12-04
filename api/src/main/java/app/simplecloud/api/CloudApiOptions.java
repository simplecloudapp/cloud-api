package app.simplecloud.api;

import app.simplecloud.api.cache.CacheConfig;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

public final class CloudApiOptions {

    private static final Logger LOGGER = Logger.getLogger(CloudApiOptions.class.getName());
    private static final Pattern DURATION_PATTERN = Pattern.compile("^(\\d+)(ms|s|m|h)$");
    public static final CloudApiOptions DEFAULT = new Builder().build();

    private final String natsUrl;
    private final Duration natsFailoverReconnectAfter;
    private final String controllerUrl;
    private final String component;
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

    public String getNatsUrl() {
        return natsUrl;
    }

    public Duration getNatsFailoverReconnectAfter() {
        return natsFailoverReconnectAfter;
    }

    public String getControllerUrl() {
        return controllerUrl;
    }

    public String getComponent() {
        return component;
    }

    public String getNetworkId() {
        return networkId;
    }

    public String getNetworkSecret() {
        return networkSecret;
    }

    public String getServerVersionManifestUrl() {
        return serverVersionManifestUrl;
    }

    public CacheConfig getCacheConfig() {
        return cacheConfig;
    }

    public Duration getHttpConnectTimeout() {
        return httpConnectTimeout;
    }

    public Duration getHttpReadTimeout() {
        return httpReadTimeout;
    }

    public Duration getHttpWriteTimeout() {
        return httpWriteTimeout;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String natsUrl;
        private Duration natsFailoverReconnectAfter;
        private String controllerUrl;
        private String component;
        private String networkId;
        private String networkSecret;
        private String serverVersionManifestUrl;
        private CacheConfig cacheConfig = CacheConfig.DEFAULT;
        private Duration httpConnectTimeout = Duration.ofSeconds(5);
        private Duration httpReadTimeout = Duration.ofSeconds(15);
        private Duration httpWriteTimeout = Duration.ofSeconds(10);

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
                            "https://raw.githubusercontent.com/theSimpleCloud/simplecloud-manifest/refs/heads/main/server_versions.json");
        }

        public Builder natsUrl(String natsUrl) {
            this.natsUrl = natsUrl;
            return this;
        }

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

        public Builder controllerUrl(String controllerUrl) {
            this.controllerUrl = controllerUrl;
            return this;
        }

        public Builder component(String component) {
            this.component = component;
            return this;
        }

        public Builder networkId(String networkId) {
            this.networkId = networkId;
            return this;
        }

        public Builder networkSecret(String networkSecret) {
            this.networkSecret = networkSecret;
            return this;
        }

        public Builder serverVersionManifestUrl(String serverVersionManifestUrl) {
            this.serverVersionManifestUrl = serverVersionManifestUrl;
            return this;
        }

        public Builder cache(CacheConfig cacheConfig) {
            this.cacheConfig = cacheConfig;
            return this;
        }

        public Builder disableCache() {
            this.cacheConfig = CacheConfig.DISABLED;
            return this;
        }

        public Builder httpConnectTimeout(Duration httpConnectTimeout) {
            if (httpConnectTimeout == null || httpConnectTimeout.isNegative()) {
                throw new IllegalArgumentException("httpConnectTimeout must be >= 0");
            }
            this.httpConnectTimeout = httpConnectTimeout;
            return this;
        }

        public Builder httpReadTimeout(Duration httpReadTimeout) {
            if (httpReadTimeout == null || httpReadTimeout.isNegative()) {
                throw new IllegalArgumentException("httpReadTimeout must be >= 0");
            }
            this.httpReadTimeout = httpReadTimeout;
            return this;
        }

        public Builder httpWriteTimeout(Duration httpWriteTimeout) {
            if (httpWriteTimeout == null || httpWriteTimeout.isNegative()) {
                throw new IllegalArgumentException("httpWriteTimeout must be >= 0");
            }
            this.httpWriteTimeout = httpWriteTimeout;
            return this;
        }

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
