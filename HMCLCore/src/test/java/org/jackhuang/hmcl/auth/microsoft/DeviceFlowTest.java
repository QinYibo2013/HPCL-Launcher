package org.jackhuang.hmcl.auth.microsoft;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.jackhuang.hmcl.auth.OAuth;
import org.jackhuang.hmcl.auth.yggdrasil.RemoteAuthenticationException;
import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/// Exercise the real HTTP form encoder against a local OAuth fixture.
@NotNullByDefault
class DeviceFlowTest {
    /// A denial without error_description must never announce a successful login.
    @Test
    void checksDeviceGrantAndDenial() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var form = new AtomicReference<>("");
        server.createContext("/device", exchange -> reply(exchange, 200, """
                {"device_code":"sample","user_code":"TEST","interval":1,"expires_in":30,
                 "verification_uri":"https://example.invalid/manual"}
                """));
        server.createContext("/token", exchange -> {
            form.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            reply(exchange, 400, """
                    {"error":"authorization_declined"}
                    """);
        });
        server.start();
        try {
            var base = "http://127.0.0.1:" + server.getAddress().getPort();
            var oauth = new OAuth("", "", base + "/device", base + "/token");
            var callback = new DeviceCallback();
            var error = assertThrows(RemoteAuthenticationException.class,
                    () -> oauth.authenticate(OAuth.GrantFlow.DEVICE, new OAuth.Options("test", callback)));
            assertEquals("authorization_declined", error.getRemoteName());
            assertEquals("https://example.invalid/manual", callback.verification);
            assertEquals(callback.verification, callback.browser);
            assertTrue(form.get().contains("device_code=sample"));
            assertFalse(callback.completed);
        } finally {
            server.stop(0);
        }
    }

    /// Provider descriptions can contain identifiers. Only a known error code may escape.
    @Test
    void sanitizesRegistrationErrors() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/device", exchange -> reply(exchange, 400, """
                {"error":"invalid_request","error_description":"private diagnostic"}
                """));
        server.start();
        try {
            var endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/device";
            var oauth = new OAuth("", "", endpoint, "");
            var callback = new DeviceCallback();
            var error = assertThrows(OAuth.AuthorizationException.class,
                    () -> oauth.authenticate(OAuth.GrantFlow.DEVICE, new OAuth.Options("test", callback)));
            assertEquals("invalid_request", error.getRemoteName());
            assertFalse(error.toString().contains("private diagnostic"));
            assertTrue(callback.browser.isEmpty());
        } finally {
            server.stop(0);
        }
    }

    /// An unsuccessful refresh must never produce a session from missing token fields.
    @Test
    void rejectsIncompleteRefresh() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/token", exchange -> reply(exchange, 200, "{}"));
        server.start();
        try {
            var endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/token";
            var oauth = new OAuth("", "", "", endpoint);
            assertThrows(org.jackhuang.hmcl.auth.ServerResponseMalformedException.class,
                    () -> oauth.refresh("fixture", new OAuth.Options("test", new DeviceCallback())));
        } finally {
            server.stop(0);
        }
    }

    /// Return a JSON fixture using the same status codes as the device flow.
    private static void reply(HttpExchange exchange, int status, String json) throws IOException {
        try (exchange) {
            byte[] data = json.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, data.length);
            exchange.getResponseBody().write(data);
        }
    }
}
