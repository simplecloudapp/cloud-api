package app.simplecloud.api.internal.nats;

import static org.junit.jupiter.api.Assertions.assertEquals;

import app.simplecloud.api.support.Await;
import app.simplecloud.api.support.NatsTest;
import app.simplecloud.api.support.TestNats;
import io.nats.client.Connection;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

@NatsTest
class DaemonNatsThreadsIntegrationTest {

    @Test
    void openConnectionCannotKeepTheJvmAlive() throws Exception {
        String networkId = TestNats.randomNetworkId();
        String natsUrl = TestNats.url();
        Set<Thread> threadsBeforeConnecting = Thread.getAllStackTraces().keySet();

        NatsFailoverConnectionManager manager = NatsFailoverConnectionManager.createOnDaemonThreads(
                natsUrl, networkId, "secret", Duration.ofSeconds(30));
        try {
            Connection connection = manager.getConnection();
            Await.until(() -> connection.getStatus() == Connection.Status.CONNECTED, "the connection is up");
            connection.publish(networkId + ".test", new byte[0]);
            connection.flush(TestNats.TIMEOUT);

            assertEquals(List.of(), findNewNonDaemonThreadNames(threadsBeforeConnecting));
        } finally {
            manager.shutdown();
        }
    }

    private static List<String> findNewNonDaemonThreadNames(Set<Thread> threadsBeforeConnecting) {
        List<String> nonDaemonThreadNames = new ArrayList<>();
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (!thread.isDaemon() && !threadsBeforeConnecting.contains(thread)) {
                nonDaemonThreadNames.add(thread.getName());
            }
        }
        return nonDaemonThreadNames;
    }
}
