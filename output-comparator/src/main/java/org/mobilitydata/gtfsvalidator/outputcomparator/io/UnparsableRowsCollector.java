package org.mobilitydata.gtfsvalidator.outputcomparator.io;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.mobilitydata.gtfsvalidator.outputcomparator.model.report.UnparsableFileFeed;
import org.mobilitydata.gtfsvalidator.outputcomparator.model.report.UnparsableRowsSummary;

/**
 * Collects feeds whose latest validation report lists files with {@code UNPARSABLE_ROWS}.
 *
 * <p>The source of truth is {@code summary.unparsableFiles} in the validation report. Notice
 * samples are truncated, so they cannot be used to recover the full set of files. A missing,
 * unreadable, or malformed field is recorded as unavailable metadata. It is not treated as an empty
 * file list.
 *
 * <p>{@code ValidationReport.fromPath} is not reused here. {@code ValidationReportDeserializer}
 * reads notices and a few summary timing fields, and it ignores {@code summary.unparsableFiles}.
 */
public class UnparsableRowsCollector {

  private final TreeMap<String, UnparsableFileFeed> feeds = new TreeMap<>();
  private final TreeMap<String, UnparsableFileFeed> unavailableFeeds = new TreeMap<>();

  public void addLatestReport(String sourceId, String sourceUrl, Path latestReportPath) {
    Optional<List<String>> files = readUnparsableFiles(latestReportPath);
    if (files.isEmpty()) {
      feeds.remove(sourceId);
      unavailableFeeds.put(sourceId, UnparsableFileFeed.create(sourceId, sourceUrl, List.of()));
      return;
    }
    unavailableFeeds.remove(sourceId);
    if (files.get().isEmpty()) {
      feeds.remove(sourceId);
    } else {
      feeds.put(sourceId, UnparsableFileFeed.create(sourceId, sourceUrl, files.get()));
    }
  }

  public UnparsableRowsSummary toReport() {
    return UnparsableRowsSummary.create(
        feeds.size(),
        new ArrayList<>(feeds.values()),
        unavailableFeeds.size(),
        new ArrayList<>(unavailableFeeds.values()));
  }

  public String generateLogString() {
    StringBuilder b = new StringBuilder();
    b.append("### Unparsable rows\n");
    if (feeds.isEmpty() && unavailableFeeds.isEmpty()) {
      b.append("No feeds had unparsable rows.\n");
      return b.toString();
    }
    if (feeds.isEmpty()) {
      b.append("No feeds with available unparsable-row metadata had unparsable rows.\n");
    } else {
      b.append(
          String.format(
              "<details>\n<summary><strong>%d feed(s) had unparsable rows.</strong></summary>\n\n",
              feeds.size()));
      b.append("| Dataset | Files |\n");
      b.append("|---------|-------|\n");
      for (UnparsableFileFeed feed : feeds.values()) {
        b.append("| ")
            .append(feed.sourceId())
            .append(" | ")
            .append(String.join(", ", feed.files()))
            .append(" |\n");
      }
      b.append("\n</details>\n");
    }
    if (!unavailableFeeds.isEmpty()) {
      b.append(
          String.format(
              "Unparsable-row metadata was unavailable for %d feed(s).\n",
              unavailableFeeds.size()));
      b.append("<details>\n<summary>Feeds with unavailable unparsable-row metadata</summary>\n\n");
      for (UnparsableFileFeed feed : unavailableFeeds.values()) {
        b.append("- ").append(feed.sourceId()).append("\n");
      }
      b.append("\n</details>");
    }
    return b.toString();
  }

  /**
   * Returns the sorted unique file list when {@code summary.unparsableFiles} is a JSON array of
   * strings. Returns empty when the report is missing, unreadable, or does not contain that array.
   */
  static Optional<List<String>> readUnparsableFiles(Path reportPath) {
    if (!Files.exists(reportPath)) {
      return Optional.empty();
    }
    try {
      JsonObject root = JsonParser.parseString(Files.readString(reportPath)).getAsJsonObject();
      if (!root.has("summary") || !root.get("summary").isJsonObject()) {
        return Optional.empty();
      }
      JsonObject summary = root.getAsJsonObject("summary");
      if (!summary.has("unparsableFiles") || !summary.get("unparsableFiles").isJsonArray()) {
        return Optional.empty();
      }
      Optional<List<String>> values = jsonStringArray(summary.getAsJsonArray("unparsableFiles"));
      if (values.isEmpty()) {
        return Optional.empty();
      }
      return Optional.of(sortedUnique(values.get()));
    } catch (IOException | RuntimeException e) {
      return Optional.empty();
    }
  }

  private static Optional<List<String>> jsonStringArray(JsonArray array) {
    List<String> values = new ArrayList<>();
    for (JsonElement element : array) {
      if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
        return Optional.empty();
      }
      values.add(element.getAsString());
    }
    return Optional.of(values);
  }

  private static List<String> sortedUnique(Iterable<String> values) {
    Set<String> unique = new LinkedHashSet<>();
    for (String value : values) {
      unique.add(value);
    }
    List<String> sorted = new ArrayList<>(unique);
    Collections.sort(sorted);
    return sorted;
  }
}
