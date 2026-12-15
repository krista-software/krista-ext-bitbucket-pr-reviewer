package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Thin wrapper over the JDK 21 {@link HttpClient}.
 *
 * Deliberately has no idea what Bitbucket or Anthropic are: it executes a request, classifies the
 * status, and never logs a header. Authorization, {@code x-api-key} and the webhook secret are
 * supplied per call by the caller and are not retained, echoed, or written to a log line here or
 * anywhere downstream.
 */
public final class HttpTransport {

    private static final Logger LOG = LoggerFactory.getLogger(HttpTransport.class);

    private final HttpClient httpClient;
    private final Duration requestTimeout;

    public HttpTransport() {

        this(Duration.ofSeconds(60));
    }

    public HttpTransport(Duration requestTimeout) {

        this.requestTimeout = requestTimeout;
        this.httpClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(20))
                .build();
    }

    public HttpResult send(String method, URI uri, Map<String, String> headers, String body)
            throws HttpCallException {

        HttpRequest.Builder builder = HttpRequest.newBuilder(uri).timeout(requestTimeout);
        headers.forEach(builder::header);
        builder.method(method, body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body));

        try {

            HttpResponse<String> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            return classify(method, uri, response);
        }
        catch (IOException transportFailure) {

            throw new HttpCallException(0, method + " " + safeUri(uri) + " failed: "
                    + transportFailure.getMessage(), false, transportFailure);
        }
        catch (InterruptedException interrupted) {

            Thread.currentThread().interrupt();
            throw new HttpCallException(0, method + " " + safeUri(uri) + " was interrupted", false, interrupted);
        }
    }

    private HttpResult classify(String method, URI uri, HttpResponse<String> response) throws HttpCallException {

        int status = response.statusCode();
        if (status >= 200 && status < 300) {

            return new HttpResult(status, response.body(), headerMap(response));
        }
        if (status == 404) {

            return new HttpResult(status, response.body(), headerMap(response));
        }
        if (status == 401 || status == 403) {

            throw new HttpCallException(status, actionableAuthMessage(status, method, uri), true);
        }
        if (status == 429 || status == 529) {

            long retryAfter = retryAfterMillis(response);
            throw new RateLimitedException(status, method + " " + safeUri(uri) + " was rate limited (HTTP "
                    + status + ")", retryAfter);
        }
        LOG.debug("{} {} returned HTTP {}", method, safeUri(uri), status);
        throw new HttpCallException(status, method + " " + safeUri(uri) + " returned HTTP " + status
                + ": " + truncate(response.body()), false);
    }

    private String actionableAuthMessage(int status, String method, URI uri) {

        String host = uri.getHost();
        if (host != null && host.contains("anthropic")) {

            return "Anthropic rejected the request with HTTP " + status
                    + ". Check the Anthropic API Key on the Setup tab. (" + method + " " + safeUri(uri) + ")";
        }
        return "Bitbucket rejected the request with HTTP " + status
                + ". Check the account email and API token on the Authentication tab, and that the token "
                + "carries the pullrequest:write, repository:read and webhook scopes. ("
                + method + " " + safeUri(uri) + ")";
    }

    private long retryAfterMillis(HttpResponse<String> response) {

        Optional<String> header = response.headers().firstValue("Retry-After");
        if (header.isEmpty()) {

            return -1L;
        }
        try {

            return Math.max(0L, Long.parseLong(header.get().trim()) * 1000L);
        }
        catch (NumberFormatException notASecondsValue) {

            return -1L;
        }
    }

    private Map<String, String> headerMap(HttpResponse<String> response) {

        Map<String, String> headers = new LinkedHashMap<>();
        response.headers().map().forEach((name, values) -> {

            if (!values.isEmpty()) {

                headers.put(name.toLowerCase(java.util.Locale.ROOT), values.get(0));
            }
        });
        return headers;
    }

    /** URIs are logged without their query string — signed diff URLs carry a token there. */
    private String safeUri(URI uri) {

        return uri.getScheme() + "://" + uri.getHost() + uri.getPath();
    }

    private String truncate(String body) {

        if (body == null) {

            return "";
        }
        return body.length() <= 500 ? body : body.substring(0, 500) + "...";
    }

    /** A successful (or 404) response. */
    public record HttpResult(int statusCode, String body, Map<String, String> headers) {

        public boolean notFound() {

            return statusCode == 404;
        }
    }
}
