package app.simplecloud.api.internal.event.persistentserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.simplecloud.api.persistentserver.PersistentServer;
import build.buf.gen.simplecloud.controller.v2.BaseServerConfig;
import build.buf.gen.simplecloud.controller.v2.PersistentServerConfig;
import build.buf.gen.simplecloud.controller.v2.PersistentServerStoppedEvent;
import build.buf.gen.simplecloud.controller.v2.ServerType;
import org.junit.jupiter.api.Test;

class PersistentServerEventImplTest {

    @Test
    void stoppedEventCarriesThePersistentServerAndTheCrash() {
        PersistentServerStoppedEventImpl event =
                new PersistentServerStoppedEventImpl(PersistentServerStoppedEvent.newBuilder()
                        .setPersistentServerId("persistent-1")
                        .setServerId("server-1")
                        .setCrashed(true)
                        .setExitCode(137)
                        .setReason("out of memory")
                        .setConfig(PersistentServerConfig.newBuilder()
                                .setBaseConfig(BaseServerConfig.newBuilder()
                                        .setName("survival")
                                        .setType(ServerType.SERVER_TYPE_SERVER)
                                        .setMaxMemory(4096)))
                        .build());

        PersistentServer server = event.getPersistentServer();
        assertEquals("survival", server.getName());
        assertEquals(4096, server.getMaxMemory());
        assertTrue(event.isCrashed());
        assertEquals(137, event.getExitCode());
        assertEquals("out of memory", event.getReason());
    }

    @Test
    void stoppedEventWithoutConfigHasNoPersistentServer() {
        PersistentServerStoppedEventImpl event =
                new PersistentServerStoppedEventImpl(PersistentServerStoppedEvent.newBuilder()
                        .setPersistentServerId("persistent-1")
                        .build());

        assertNull(event.getPersistentServer());
        assertNull(event.getExitCode());
        assertNull(event.getReason());
    }
}
