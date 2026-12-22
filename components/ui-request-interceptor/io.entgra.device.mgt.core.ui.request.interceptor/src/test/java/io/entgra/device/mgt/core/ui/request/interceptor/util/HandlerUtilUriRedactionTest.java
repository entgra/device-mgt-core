/*
 * Copyright (c) 2018 - 2026, Entgra (Pvt) Ltd. (http://www.entgra.io) All Rights Reserved.
 *
 * Entgra (Pvt) Ltd. licenses this file to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package io.entgra.device.mgt.core.ui.request.interceptor.util;

import com.sun.net.httpserver.HttpServer;
import io.entgra.device.mgt.core.ui.request.interceptor.beans.ProxyResponse;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.testng.Assert;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 21636-T05 BDE-AC-019 UT-25: a failed console invoker search does not log the
 * search term, including when the downstream error body repeats it.
 */
public class HandlerUtilUriRedactionTest {

    private static final String TERM = "SN-LOGCHECK-SEARCH";

    private LogCapture logs;

    @BeforeMethod
    public void installLogs() throws Exception {
        logs = new LogCapture().install(HandlerUtil.class);
    }

    @AfterMethod
    public void restoreLogs() throws Exception {
        if (logs != null) {
            logs.restore();
        }
    }

    @Test
    public void testSerialSearchQueryValueIsRedacted() {
        String logged = HandlerUtil.uriForLog(
                "https://localhost:9443/api/device-mgt/v1.0/admin/devices/billing/serials?prefix=SN-LOGCHECK-SEARCH");
        Assert.assertFalse(logged.contains(TERM));
        Assert.assertTrue(logged.contains("prefix=<redacted>"));
        Assert.assertTrue(logged.contains("/billing/serials?"));
    }

    @Test
    public void testEveryQueryValueIsRedacted() {
        String logged = HandlerUtil.uriForLog("/path?prefix=SECRET&limit=20&flag");
        Assert.assertEquals(logged, "/path?prefix=<redacted>&limit=<redacted>&flag");
        Assert.assertEquals(HandlerUtil.uriForLog("/path"), "/path");
        Assert.assertEquals(HandlerUtil.uriForLog(null), "");
        Assert.assertEquals(HandlerUtil.textForLog("limit 20 exceeded", "/path?limit=20"), "limit 20 exceeded");
        Assert.assertFalse(HandlerUtil.textForLog("Error searching " + TERM, "/path?prefix=" + TERM).contains(TERM));
    }

    @Test
    public void testFailedSerialSearchThroughExecuteDoesNotLogTheTerm() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/device-mgt/v1.0/admin/devices/billing/serials", exchange -> {
            byte[] body = ("Error searching " + TERM).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(500, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort()
                    + "/api/device-mgt/v1.0/admin/devices/billing/serials?prefix=" + TERM;
            ProxyResponse response = HandlerUtil.execute(new HttpGet(url));
            List<String> captured = logs.lines();
            Assert.assertFalse(captured.isEmpty(), "the failed search must write an invoker error line");
            for (String line : captured) {
                Assert.assertFalse(line.contains(TERM), "captured invoker log still holds the search term: " + line);
            }
            boolean redactedUri = false;
            for (String line : captured) {
                if (line.contains("prefix=<redacted>")) {
                    redactedUri = true;
                    break;
                }
            }
            Assert.assertTrue(redactedUri, "the invoker error line must name the path with the query value redacted");
            Assert.assertEquals(response.getCode(), 500);
            Assert.assertNotNull(response.getData());
            Assert.assertTrue(response.getData().asText().contains(TERM),
                    "the body returned to the console caller stays unchanged");
        } finally {
            server.stop(0);
        }
    }

    @Test
    public void testFailedSerialSearchDoesNotLogLowercasePrefixOrUppercaseEcho() throws Exception {
        final String prefix = "abc123-logcheck";
        final String echo = "ABC123-LOGCHECK";
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/device-mgt/v1.0/admin/devices/billing/serials", exchange -> {
            byte[] body = ("Failed to search for " + echo).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(500, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort()
                    + "/api/device-mgt/v1.0/admin/devices/billing/serials?prefix=" + prefix;
            ProxyResponse response = HandlerUtil.execute(new HttpGet(url));
            List<String> captured = logs.lines();
            Assert.assertFalse(captured.isEmpty(), "the failed search must write an invoker error line");
            boolean diagnostic = false;
            for (String line : captured) {
                Assert.assertFalse(line.contains(prefix),
                        "captured invoker log still holds the lowercase prefix: " + line);
                Assert.assertFalse(line.contains(echo),
                        "captured invoker log still holds the upper-cased echo: " + line);
                if (line.contains("serial search failed") && line.contains("prefix=<redacted>")) {
                    diagnostic = true;
                }
            }
            Assert.assertTrue(diagnostic,
                    "the invoker error line must name the sanitized path and the fixed diagnostic");
            Assert.assertEquals(response.getCode(), 500);
            Assert.assertNotNull(response.getData());
            Assert.assertTrue(response.getData().asText().contains(echo),
                    "the body returned to the console caller stays unchanged");
        } finally {
            server.stop(0);
        }
    }

    @Test
    public void testExpiredTokenStillDetectedAfterErrorTextRedaction() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/token-check", exchange -> {
            byte[] body = "Access token expired".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(401, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/token-check?prefix=" + TERM;
            ProxyResponse response = HandlerUtil.execute(new HttpGet(url));
            Assert.assertEquals(response.getExecutorResponse(), HandlerConstants.TOKEN_IS_EXPIRED);
            for (String line : logs.lines()) {
                Assert.assertFalse(line.contains(TERM), "token-expired path logged the search term: " + line);
            }
        } finally {
            server.stop(0);
        }
    }
}
