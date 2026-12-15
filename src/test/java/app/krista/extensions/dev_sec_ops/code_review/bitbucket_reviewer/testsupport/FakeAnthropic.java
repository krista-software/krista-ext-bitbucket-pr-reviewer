package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.testsupport;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.gson.JsonObject;

/**
 * A fake Anthropic Messages API over real HTTP.
 *
 * Replies are scripted as a queue, which is how a two-pass pipeline is tested honestly: the first
 * reply is the find pass, the next ones are the per-finding verify passes, in order.
 */
public final class FakeAnthropic implements AutoCloseable {

    private final FakeHttpServer server;
    private final Deque<FakeHttpServer.Reply> scripted = new ArrayDeque<>();
    private final AtomicInteger callCount = new AtomicInteger();
    private FakeHttpServer.Reply fallback;

    public FakeAnthropic() throws IOException {

        this.server = new FakeHttpServer();
        this.fallback = textReply("{\"findings\": []}");
        server.on("POST", "/v1/messages", request -> {

            callCount.incrementAndGet();
            FakeHttpServer.Reply next = scripted.poll();
            return next == null ? fallback : next;
        });
    }

    public String baseUrl() {

        return server.baseUrl();
    }

    public FakeAnthropic enqueueText(String modelText) {

        scripted.add(textReply(modelText));
        return this;
    }

    public FakeAnthropic enqueueReply(FakeHttpServer.Reply reply) {

        scripted.add(reply);
        return this;
    }

    public FakeAnthropic withFallbackText(String modelText) {

        this.fallback = textReply(modelText);
        return this;
    }

    /** Queues a CONFIRMED verdict for each of {@code count} findings. */
    public FakeAnthropic enqueueConfirmations(int count, double confidence) {

        for (int i = 0; i < count; i++) {

            enqueueText("{\"verdict\":\"CONFIRMED\",\"reason\":\"Reproduced from the shown code.\","
                    + "\"revised_confidence\":" + confidence + "}");
        }
        return this;
    }

    public FakeAnthropic enqueueRejections(int count) {

        for (int i = 0; i < count; i++) {

            enqueueText("{\"verdict\":\"REJECTED\",\"reason\":\"Already handled two lines above.\","
                    + "\"revised_confidence\":0.1}");
        }
        return this;
    }

    public int callCount() {

        return callCount.get();
    }

    public List<RecordedRequest> received() {

        return server.received();
    }

    /** Every prompt body sent to the model — used to assert the untrusted-data framing. */
    public String allPromptText() {

        StringBuilder all = new StringBuilder();
        for (RecordedRequest request : server.received()) {

            all.append(request.body()).append('\n');
        }
        return all.toString();
    }

    public static FakeHttpServer.Reply textReply(String modelText) {

        JsonObject block = new JsonObject();
        block.addProperty("type", "text");
        block.addProperty("text", modelText);

        com.google.gson.JsonArray content = new com.google.gson.JsonArray();
        content.add(block);

        JsonObject usage = new JsonObject();
        usage.addProperty("input_tokens", 1200);
        usage.addProperty("output_tokens", 300);
        usage.addProperty("cache_creation_input_tokens", 800);
        usage.addProperty("cache_read_input_tokens", 400);

        JsonObject root = new JsonObject();
        root.addProperty("id", "msg_test");
        root.addProperty("type", "message");
        root.addProperty("role", "assistant");
        root.addProperty("model", "claude-opus-5-5");
        root.add("content", content);
        root.addProperty("stop_reason", "end_turn");
        root.add("usage", usage);
        return FakeHttpServer.Reply.json(200, root.toString());
    }

    @Override
    public void close() {

        server.close();
    }
}
