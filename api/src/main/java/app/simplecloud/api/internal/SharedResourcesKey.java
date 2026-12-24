package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;

import java.time.Duration;

record SharedResourcesKey(
        String controllerUrl,
        String natsUrl,
        String networkId,
        String networkSecret,
        Duration replaceNatsConnectionAfter
) {

    static SharedResourcesKey of(CloudApiOptions options) {
        return new SharedResourcesKey(
                options.getControllerUrl(),
                options.getNatsUrl(),
                options.getNetworkId(),
                options.getNetworkSecret(),
                options.getNatsFailoverReconnectAfter()
        );
    }
}
