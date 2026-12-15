package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.testsupport;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * A real HTTP server on a loopback port, shared by the Bitbucket and Anthropic fakes.
 *
 * The tests speak actual HTTP to this rather than stubbing a client, so the JDK HttpClient, the
 * status classification, the retry logic and the JSON parsing are all genuinely exercised.
 */
public class FakeHttpServer implements AutoCloseable {

    private final HttpServer server;
    private final List<RecordedRequest> received = new CopyOnWriteArrayList<>();
    private final List<Route> routes = new CopyOnWriteArrayList<>();

    public FakeHttpServer() throws IOException {

        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.createContext("/", this::dispatch);
        this.server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        this.server.start();
    }

    public String baseUrl() {

        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /** Registers a handler. Later registrations win, so a test can override a default. */
    public void on(String method, String pathPredicateSubstring, Responder responder) {

        routes.add(0, new Route(method, pathPredicateSubstring, responder));
    }

    public List<RecordedRequest> received() {

        return List.copyOf(received);
    }

    public List<RecordedRequest> receivedMatching(String method, String pathFragment) {

        List<RecordedRequest> matches = new ArrayList<>();
        for (RecordedRequest request : received) {

            if (request.method().equals(method) && request.path().contains(pathFragment)) {

                matches.add(request);
            }
        }
        return matches;
    }

    public void clearReceived() {

        received.clear();
    }

    private void dispatch(HttpExchange exchange) throws IOException {

        String body = readBody(exchange);
        RecordedRequest request = new RecordedRequest(
                exchange.getRequestMethod(),
                exchange.getRequestURI().getPath(),
                exchange.getRequestURI().getQuery(),
                body,
                headersOf(exchange));
        received.add(request);

        for (Route route : routes) {

            if (route.matches(request)) {

                Reply reply = route.responder().respond(request);
                send(exchange, reply);
                return;
            }
        }
        send(exchange, Reply.json(404, "{\"type\":\"error\",\"error\":{\"message\":\"no fake route for "
                + request.method() + " " + request.path() + "\"}}"));
    }

    private Map<String, String> headersOf(HttpExchange exchange) {

        Map<String, String> headers = new LinkedHashMap<>();
        Headers raw = exchange.getRequestHeaders();
        for (String name : raw.keySet()) {

            List<String> values = raw.get(name);
            if (values != null && !values.isEmpty()) {

                headers.put(name.toLowerCase(java.util.Locale.ROOT), values.get(0));
            }
        }
        return headers;
    }

    private String readBody(HttpExchange exchange) throws IOException {

        try (InputStream in = exchange.getRequestBody()) {

            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void send(HttpExchange exchange, Reply reply) throws IOException {

        byte[] payload = reply.body().getBytes(StandardCharsets.UTF_8);
        reply.headers().forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
        exchange.getResponseHeaders().add("Content-Type", reply.contentType());
        exchange.sendResponseHeaders(reply.status(), payload.length);
        try (OutputStream out = exchange.getResponseBody()) {

            out.write(payload);
        }
    }

    @Override
    public void close() {

        server.stop(0);
    }

    @FunctionalInterface
    public interface Responder {

        Reply respond(RecordedRequest request);
    }

    /** A canned response. */
    public record Reply(int status, String body, String contentType, Map<String, String> headers) {

        public static Reply json(int status, String body) {

            return new Reply(status, body, "application/json", Map.of());
        }

        public static Reply text(int status, String body) {

            return new Reply(status, body, "text/plain", Map.of());
        }

        public static Reply rateLimited(int retryAfterSeconds) {

            return new Reply(429, "{\"type\":\"error\",\"error\":{\"message\":\"rate limited\"}}",
                    "application/json", Map.of("Retry-After", String.valueOf(retryAfterSeconds)));
        }

        public static Reply unauthorized() {

            return new Reply(401, "{\"type\":\"error\",\"error\":{\"message\":\"unauthorized\"}}",
                    "application/json", Map.of());
        }
    }

    private record Route(String method, String pathFragment, Responder responder) {

        boolean matches(RecordedRequest request) {

            return request.method().equals(method) && request.path().contains(pathFragment);
        }
    }
}
