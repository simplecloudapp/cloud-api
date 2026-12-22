package app.simplecloud.api.internal.nats;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** A nats-server process that the test can kill and start again on the same port. */
public final class NatsServerProcess implements AutoCloseable {

    private static final String EXECUTABLE = "nats-server";
    private static final String HOST = "127.0.0.1";
    private static final Duration START_TIMEOUT = Duration.ofSeconds(10);

    private final int port;
    private Process process;

    private NatsServerProcess(int port) {
        this.port = port;
    }

    public static boolean isInstalled() {
        for (String directory : System.getenv("PATH").split(File.pathSeparator)) {
            if (Files.isExecutable(Path.of(directory, EXECUTABLE))) {
                return true;
            }
        }
        return false;
    }

    public static NatsServerProcess startOnFreePort() throws Exception {
        NatsServerProcess natsServer = new NatsServerProcess(findFreePort());
        natsServer.start();
        return natsServer;
    }

    public String getUrl() {
        return "nats://" + HOST + ":" + port;
    }

    public void start(String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of(EXECUTABLE, "-a", HOST, "-p", String.valueOf(port)));
        command.addAll(List.of(arguments));
        process = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();
        long deadline = System.nanoTime() + START_TIMEOUT.toNanos();
        while (!acceptsConnections()) {
            assertTrue(process.isAlive(), "nats-server exited");
            assertTrue(System.nanoTime() < deadline, "nats-server accepts no connections");
            Thread.sleep(10);
        }
    }

    public void kill() throws InterruptedException {
        process.destroyForcibly();
        process.waitFor();
    }

    @Override
    public void close() throws InterruptedException {
        kill();
    }

    private boolean acceptsConnections() {
        try (Socket ignored = new Socket(HOST, port)) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static int findFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 0, InetAddress.getByName(HOST))) {
            return socket.getLocalPort();
        }
    }
}
