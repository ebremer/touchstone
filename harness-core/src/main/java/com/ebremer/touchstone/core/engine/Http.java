package com.ebremer.touchstone.core.engine;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.ebremer.touchstone.core.Touchstone;
import com.ebremer.touchstone.core.results.HttpExchangeTrace;

/**
 * The engine's HTTP: exactly the headers a definition asks for plus the few EXECUTION.md
 * section 6.2 names, HTTP/1.1 (so no upgrade header is added behind a definition's back), a
 * timeout on every exchange, to the last byte of the answer, and a limit on its size, redirects never
 * followed, nothing retried here (section 4.2): only {@link RateLimits}, above it, sends a request
 * again, when a 429 or 503 asks for that.
 */
final class Http {

    /**
     * Who a request is made as (EXECUTION.md section 5.2): the identity, the scope that holds its tokens, and the
     * realm the token it carries is for, null for the storage's.
     */
    record Actor(String identity, Scope scope, Credentials.Realm realm) {
    }

    /**
     * A request as sent. {@code bodyText} is what the trace shows (redacted on the way in); {@code actor} is null for
     * a request made as nobody, or with an Authorization that is not an identity's.
     */
    record Req(String method, URI uri, List<Map.Entry<String, String>> headers, byte[] body, String bodyText, Actor actor) {

        Req(String method, URI uri, List<Map.Entry<String, String>> headers, byte[] body, String bodyText) {
            this(method, uri, headers, body, bodyText, null);
        }

        /** This request made as {@code identity}, with the token it has for the realm the URL is in, if it has any. */
        Req as(String identity, Scope scope) {
            Credentials.Realm realm = scope.run().credentials().realmOf(uri);
            List<Map.Entry<String, String>> h = new ArrayList<>();
            for (Map.Entry<String, String> e : headers) {
                if (!e.getKey().equalsIgnoreCase("Authorization")) {
                    h.add(e);
                }
            }
            scope.authorization(identity, uri, realm).forEach((k, v) -> h.add(Http.header(k, v)));
            return new Req(method, uri, List.copyOf(h), body, bodyText, new Actor(identity, scope, realm));
        }

        Req withHeader(String name, String value) {
            List<Map.Entry<String, String>> h = new ArrayList<>();
            for (Map.Entry<String, String> e : headers) {
                if (!e.getKey().equalsIgnoreCase(name)) {
                    h.add(e);
                }
            }
            h.add(new AbstractMap.SimpleImmutableEntry<>(name, value));
            return new Req(method, uri, List.copyOf(h), body, bodyText, actor);
        }

        String header(String name) {
            for (Map.Entry<String, String> e : headers) {
                if (e.getKey().equalsIgnoreCase(name)) {
                    return e.getValue();
                }
            }
            return null;
        }
    }

    /** A response as received. */
    record Resp(int status, HttpHeaders headers, byte[] body) {

        List<String> header(String name) {
            return headers.allValues(name);
        }

        String first(String name) {
            return headers.firstValue(name).orElse(null);
        }

        String text() {
            return new String(body, StandardCharsets.UTF_8);
        }
    }

    static final String USER_AGENT = "touchstone/" + Touchstone.version();

    /** The largest response body read, in MiB, unless the target's {@code maxBody} property names another. */
    static final int DEFAULT_MAX_BODY_MIB = 16;

    /** How long a request under way may still take once its thread is interrupted. */
    private static final Duration GRACE = Duration.ofSeconds(5);

    private final HttpClient client;
    private final Duration timeout;
    private final long maxBody;
    private final RunTracing tracing;

    /** @param maxBody the most bytes of a response body that are read */
    Http(Duration timeout, long maxBody, RunTracing tracing) {
        this.timeout = timeout;
        this.maxBody = maxBody;
        this.tracing = tracing;
        this.client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(timeout)
                .build();
    }

    /**
     * Sends a request. On an interrupted thread none is sent; one that is under way when the thread is
     * interrupted gets {@link #GRACE} to end, since a create that is cut off can leave a resource nobody knows of.
     */
    Resp send(Req req) throws IOException, InterruptedException {
        if (Thread.interrupted()) {
            throw new InterruptedException();
        }
        try (RunTracing.Traced span = tracing.request(req)) {
            try {
                Resp resp = exchange(req);
                span.result(resp);
                return resp;
            } catch (IOException | InterruptedException | RuntimeException e) {
                span.failed(e);
                throw e;
            }
        }
    }

    private Resp exchange(Req req) throws IOException, InterruptedException {
        HttpRequest.Builder b = HttpRequest.newBuilder(req.uri());
        b.method(req.method(), req.body() == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(req.body()));
        boolean agent = false;
        for (Map.Entry<String, String> h : req.headers()) {
            b.header(h.getKey(), h.getValue());
            agent |= h.getKey().equalsIgnoreCase("User-Agent");
        }
        if (!agent) {
            b.header("User-Agent", USER_AGENT);
        }
        tracing.propagation().forEach(b::header);
        // The client's own timeout ends when the headers are in, and a server that then stalls would
        // hold the run for good. This one covers the exchange; cancelling closes the connection.
        CompletableFuture<HttpResponse<byte[]>> exchange = client.sendAsync(b.build(), head -> new Limited(maxBody));
        long deadline = System.nanoTime() + timeout.toNanos();
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    HttpResponse<byte[]> r = exchange.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
                    return new Resp(r.statusCode(), r.headers(), r.body() == null ? new byte[0] : r.body());
                } catch (InterruptedException e) {
                    interrupted = true;
                    deadline = Math.min(deadline, System.nanoTime() + GRACE.toNanos());
                }
            }
        } catch (TimeoutException e) {
            exchange.cancel(true);
            if (interrupted) {
                interrupted = false;
                throw new InterruptedException();
            }
            throw new HttpTimeoutException("no complete response within " + timeout.toSeconds() + " s");
        } catch (ExecutionException e) {
            switch (e.getCause()) {
                case IOException io -> throw io;
                case RuntimeException unchecked -> throw unchecked;
                case Error error -> throw error;
                default -> throw new IOException(e.getCause());
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Collects a body as {@code BodySubscribers.ofByteArray} does, and gives the exchange up once it is over {@code max}. */
    private static final class Limited implements HttpResponse.BodySubscriber<byte[]> {

        private final HttpResponse.BodySubscriber<byte[]> bytes = HttpResponse.BodySubscribers.ofByteArray();
        private final long max;
        private Flow.Subscription subscription;
        private long received;
        private boolean over;

        Limited(long max) {
            this.max = max;
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return bytes.getBody();
        }

        @Override
        public void onSubscribe(Flow.Subscription s) {
            subscription = s;
            bytes.onSubscribe(s);
        }

        @Override
        public void onNext(List<ByteBuffer> buffers) {
            if (over) {
                return;
            }
            for (ByteBuffer b : buffers) {
                received += b.remaining();
            }
            if (received > max) {
                over = true;
                subscription.cancel();
                bytes.onError(new IOException("the response body is larger than the " + (max >> 20)
                        + " MiB the engine reads (target property maxBody)"));
                return;
            }
            bytes.onNext(buffers);
        }

        @Override
        public void onError(Throwable t) {
            if (!over) {
                bytes.onError(t);
            }
        }

        @Override
        public void onComplete() {
            if (!over) {
                bytes.onComplete();
            }
        }
    }

    /** The redacted record of an exchange; {@code resp} is null when nothing came back. */
    static HttpExchangeTrace trace(Req req, Resp resp) {
        Map<String, List<String>> requestHeaders = new LinkedHashMap<>();
        for (Map.Entry<String, String> h : req.headers()) {
            requestHeaders.computeIfAbsent(h.getKey(), k -> new ArrayList<>()).add(h.getValue());
        }
        return HttpExchangeTrace.of(req.method(), req.uri(), requestHeaders, req.bodyText(),
                resp == null ? null : resp.status(),
                resp == null ? null : resp.headers().map(),
                resp == null ? null : resp.text());
    }

    static Map.Entry<String, String> header(String name, String value) {
        return new AbstractMap.SimpleImmutableEntry<>(name, value);
    }
}
