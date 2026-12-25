package app.simplecloud.api.internal.networkcopy;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.Test;

import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createResponse;
import static app.simplecloud.api.internal.networkcopy.SynchronizedNetwork.createSnapshot;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SnapshotLoaderTest {

    @Test
    void anInterruptDuringALoadIsNotReportedAsAFailedLoad() throws Exception {
        Thread loadingThread = Thread.currentThread();
        try (MockWebServer controller = new MockWebServer()) {
            controller.setDispatcher(new Dispatcher() {
                @Override
                public MockResponse dispatch(RecordedRequest request) {
                    loadingThread.interrupt();
                    return createResponse(createSnapshot(5));
                }
            });
            String controllerUrl = "http://" + controller.getHostName() + ":" + controller.getPort();
            SnapshotLoader loader = new SnapshotLoader(new OkHttpClient(), controllerUrl, "network", "secret");

            assertThrows(InterruptedException.class, () -> loader.load(LoadReason.START));
        }
    }
}
