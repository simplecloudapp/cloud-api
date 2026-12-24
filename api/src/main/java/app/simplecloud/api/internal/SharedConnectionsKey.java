package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;

import java.time.Duration;

record SharedConnectionsKey(
        String controllerUrl,
        String natsUrl,
        String networkId,
        String networkSecret,
        Duration replaceNatsConnectionAfter
) {

    static SharedConnectionsKey of(CloudApiOptions options) {
        return new SharedConnectionsKey(
                options.getControllerUrl(),
                options.getNatsUrl(),
                options.getNetworkId(),
                options.getNetworkSecret(),
                options.getNatsFailoverReconnectAfter()
        );
    }
}
