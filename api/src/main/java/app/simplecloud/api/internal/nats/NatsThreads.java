package app.simplecloud.api.internal.nats;

import io.nats.client.Options;

interface NatsThreads {

    NatsThreads JNATS_DEFAULT = new NatsThreads() {
        @Override
        public void applyTo(Options.Builder optionsBuilder) {}

        @Override
        public void shutdown() {}
    };

    void applyTo(Options.Builder optionsBuilder);

    void shutdown();
}
