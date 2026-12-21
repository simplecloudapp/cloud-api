package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;

import java.time.Duration;

record SharedResourcesKey(
        String natsUrl,
        String networkId,
        String networkSecret,
        Duration natsFailoverReconnectAfter
) {

    static SharedResourcesKey of(CloudApiOptions options) {
        return new SharedResourcesKey(
                options.getNatsUrl(),
                options.getNetworkId(),
                options.getNetworkSecret(),
                options.getNatsFailoverReconnectAfter()
        );
    }
}
