package app.simplecloud.api.internal;

import app.simplecloud.api.CloudApiOptions;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Answers controller requests over real HTTP and records them as {@code "GET /v0/servers?name=Lobby"},
 * with the query decoded. Requests without a prepared answer get an empty JSON object.
 */
public final class FakeController implements AutoCloseable {

    private record Answer(int status, String body) {
    }

    private final HttpServer server;
    private final Map<String, Answer> answers = new ConcurrentHashMap<>();
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private volatile Runnable beforeAnswer = () -> {
    };

    public FakeController() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    /** @param endpoint method and path, for example {@code "GET /v0/servers"} */
    public void answer(String endpoint, int status, String body) {
        answers.put(endpoint, new Answer(status, body));
    }

    public void beforeAnswer(Runnable action) {
        beforeAnswer = action;
    }

    public List<String> requests() {
        return List.copyOf(requests);
    }

    public CloudApiOptions options() {
        return CloudApiOptions.builder()
                .controllerUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .networkId("test-network")
                .networkSecret("test-secret")
                .build();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String endpoint = exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
        String query = exchange.getRequestURI().getQuery();
        requests.add(query == null ? endpoint : endpoint + "?" + query);
        beforeAnswer.run();

        Answer answer = answers.getOrDefault(endpoint, new Answer(200, "{}"));
        byte[] body = answer.body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(answer.status(), body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
