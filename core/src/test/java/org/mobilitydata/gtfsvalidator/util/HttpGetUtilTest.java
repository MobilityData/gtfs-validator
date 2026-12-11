/*
 * Copyright 2024 MobilityData
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.mobilitydata.gtfsvalidator.util;

import static com.google.common.truth.Truth.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class HttpGetUtilTest {

  private HttpServer server;
  private final List<String> seenUserAgents = new ArrayList<>();

  /** Starts a server that only answers browser User-Agents, like some feed hosts do. */
  @Before
  public void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext(
        "/feed.zip",
        exchange -> {
          String agent = exchange.getRequestHeaders().getFirst("User-Agent");
          seenUserAgents.add(agent);
          boolean browser = agent != null && agent.startsWith("Mozilla/");
          byte[] body = (browser ? "feed" : "forbidden").getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(browser ? 200 : 403, body.length);
          try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
          }
        });
    server.start();
  }

  @After
  public void stopServer() {
    server.stop(0);
  }

  private URL feedUrl() throws IOException {
    return new URL("http://127.0.0.1:" + server.getAddress().getPort() + "/feed.zip");
  }

  @Test
  public void loadFromUrl_retriesWithBrowserHeadersOn403() throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    HttpGetUtil.loadFromUrl(feedUrl(), out, "1.2.3", Map.of());

    assertThat(out.toString(StandardCharsets.UTF_8)).isEqualTo("feed");
    assertThat(seenUserAgents).hasSize(2);
    assertThat(seenUserAgents.get(0)).startsWith(HttpGetUtil.USER_AGENT_PREFIX);
    assertThat(seenUserAgents.get(1))
        .isEqualTo(HttpGetUtil.FALLBACK_BROWSER_HEADERS.get("User-Agent"));
  }

  @Test
  public void loadFromUrl_customUserAgentIsNotReplaced() throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    HttpGetUtil.loadFromUrl(feedUrl(), out, "1.2.3", Map.of("user-agent", "my-agent/1.0"));

    assertThat(out.toString(StandardCharsets.UTF_8)).isEqualTo("forbidden");
    assertThat(seenUserAgents).containsExactly("my-agent/1.0");
  }

  @Test
  public void getUserAgent_withVersion() {
    String agent = HttpGetUtil.getUserAgent("1.2.3");
    assertThat(agent).startsWith(HttpGetUtil.USER_AGENT_PREFIX + "/1.2.3");
    assertThat(agent).contains("Java");
  }

  @Test
  public void getUserAgent_withNullVersion() {
    String agent = HttpGetUtil.getUserAgent(null);
    assertThat(agent).startsWith(HttpGetUtil.USER_AGENT_PREFIX + "/");
    assertThat(agent).contains("Java");
  }

  @Test
  public void getUserAgent_prefixIsConstant() {
    assertThat(HttpGetUtil.USER_AGENT_PREFIX).isEqualTo("MobilityData GTFS-Validator");
  }
}
