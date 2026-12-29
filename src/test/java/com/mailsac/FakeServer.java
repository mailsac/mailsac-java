package com.mailsac;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Queue;

/** Gives the answers it was told to, one after the other, and remembers what it was asked. */
final class FakeServer implements AutoCloseable {
    static final class Call {
        final String asked;
        final String query;
        final String body;
        final com.sun.net.httpserver.Headers headers;

        Call(HttpExchange exchange) throws IOException {
            asked = exchange.getRequestMethod() + " " + exchange.getRequestURI().getRawPath();
            String raw = exchange.getRequestURI().getRawQuery();
            query = raw == null ? null : URLDecoder.decode(raw, StandardCharsets.UTF_8);
            body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            headers = exchange.getRequestHeaders();
        }
    }

    final List<Call> calls = Collections.synchronizedList(new ArrayList<>());
    private final Queue<Object[]> answers = new ArrayDeque<>();
    private final HttpServer server;

    FakeServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.add(new Call(exchange));
            Object[] answer = answers.remove();
            byte[] body = (byte[]) answer[1];
            exchange.sendResponseHeaders((int) answer[0], body.length == 0 ? -1 : body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    FakeServer answer(int status, byte[] body) {
        answers.add(new Object[] {status, body});
        return this;
    }

    FakeServer answer(int status, String body) {
        return answer(status, body.getBytes(StandardCharsets.UTF_8));
    }

    Mailsac client() {
        return new Mailsac("secret-key", "http://127.0.0.1:" + server.getAddress().getPort() + "/api/");
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
