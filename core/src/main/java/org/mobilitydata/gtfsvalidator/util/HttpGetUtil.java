/*
 * Copyright 2023 MobilityData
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

import com.google.common.collect.ImmutableMap;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.core5.http.HttpStatus;
import org.apache.hc.core5.http.io.entity.EntityUtils;

public class HttpGetUtil {

  public static final String USER_AGENT_PREFIX = "MobilityData GTFS-Validator";

  /**
   * Browser-like headers sent on a second attempt when a server answers 403 Forbidden to the
   * default validator User-Agent. Some feed hosts block non-browser clients.
   */
  public static final Map<String, String> FALLBACK_BROWSER_HEADERS = createFallbackHeaders();

  private static Map<String, String> createFallbackHeaders() {
    Map<String, String> headers = new LinkedHashMap<>();
    headers.put(
        "User-Agent",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko)"
            + " Chrome/132.0.0.0 Safari/537.36");
    headers.put("Accept", "application/zip,application/octet-stream;q=0.9,*/*;q=0.8");
    headers.put("Accept-Language", "en-US,en;q=0.9");
    headers.put("Connection", "keep-alive");
    headers.put("Sec-Fetch-Dest", "document");
    headers.put("Sec-Fetch-Mode", "navigate");
    headers.put("Sec-Fetch-Site", "none");
    return ImmutableMap.copyOf(headers);
  }

  /**
   * @param validatorVersion version of the validator
   * @return the user agent string in the format: "MobilityData GTFS-Validator/{validatorVersion}
   *     (Java {java version})"
   */
  public static String getUserAgent(String validatorVersion) {
    return USER_AGENT_PREFIX
        + "/"
        + (validatorVersion != null ? validatorVersion : "")
        + " (Java "
        + System.getProperty("java.version")
        + ")";
  }

  /**
   * Downloads data from network.
   *
   * <p>If the server answers 403 Forbidden and no custom {@code "User-Agent"} was given, the
   * request is retried once with {@link #FALLBACK_BROWSER_HEADERS}.
   *
   * @param sourceUrl the fully qualified URL
   * @param outputStream the output stream
   * @param validatorVersion the version of the validator
   * @param extraHeaders additional HTTP headers to send; a {@code "User-Agent"} entry overrides the
   *     default validator User-Agent
   */
  public static void loadFromUrl(
      URL sourceUrl,
      OutputStream outputStream,
      String validatorVersion,
      Map<String, String> extraHeaders)
      throws IOException, URISyntaxException {
    try (CloseableHttpClient httpClient = HttpClients.createDefault()) {
      // Apply default User-Agent first, then let extraHeaders override any header including it.
      HttpGet request = buildRequest(sourceUrl, getUserAgent(validatorVersion), Map.of());
      applyHeaders(request, extraHeaders);
      try (CloseableHttpResponse response = httpClient.execute(request)) {
        if (response.getCode() != HttpStatus.SC_FORBIDDEN || hasUserAgent(extraHeaders)) {
          response.getEntity().writeTo(outputStream);
          return;
        }
        // Some servers reject non-browser clients. Drop this body and retry once below.
        EntityUtils.consume(response.getEntity());
      }
      HttpGet fallback = buildRequest(sourceUrl, null, FALLBACK_BROWSER_HEADERS);
      applyHeaders(fallback, extraHeaders);
      try (CloseableHttpResponse response = httpClient.execute(fallback)) {
        response.getEntity().writeTo(outputStream);
      }
    }
  }

  private static HttpGet buildRequest(
      URL sourceUrl, String userAgent, Map<String, String> headers) {
    HttpGet request = new HttpGet(sourceUrl.toString());
    if (userAgent != null) {
      request.addHeader("User-Agent", userAgent);
    }
    applyHeaders(request, headers);
    return request;
  }

  private static void applyHeaders(HttpGet request, Map<String, String> headers) {
    for (Map.Entry<String, String> entry : headers.entrySet()) {
      request.setHeader(entry.getKey(), entry.getValue());
    }
  }

  private static boolean hasUserAgent(Map<String, String> headers) {
    return headers.keySet().stream().anyMatch("User-Agent"::equalsIgnoreCase);
  }

  /**
   * Downloads data from network using the default validator User-Agent.
   *
   * @param sourceUrl the fully qualified URL
   * @param outputStream the output stream
   * @param validatorVersion the version of the validator
   * @deprecated Use {@link #loadFromUrl(URL, OutputStream, String, Map)} to support custom HTTP
   *     headers.
   */
  @Deprecated
  public static void loadFromUrl(URL sourceUrl, OutputStream outputStream, String validatorVersion)
      throws IOException, URISyntaxException {
    loadFromUrl(sourceUrl, outputStream, validatorVersion, Map.of());
  }
}
