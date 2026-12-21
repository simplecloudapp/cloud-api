package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;

import java.time.Duration;

record SharingKey(
        String natsUrl,
        String networkId,
        String networkSecret,
        Duration natsFailoverReconnectAfter
) {

    static SharingKey of(CloudApiOptions options) {
        return new SharingKey(
                options.getNatsUrl(),
                options.getNetworkId(),
                options.getNetworkSecret(),
                options.getNatsFailoverReconnectAfter()
        );
    }
}
