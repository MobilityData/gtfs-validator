package org.mobilitydata.gtfsvalidator.outputcomparator.io;

import static com.google.common.truth.Truth.assertThat;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mobilitydata.gtfsvalidator.notice.InvalidFloatNotice;
import org.mobilitydata.gtfsvalidator.notice.MissingRequiredFileNotice;
import org.mobilitydata.gtfsvalidator.notice.NoticeContainer;
import org.mobilitydata.gtfsvalidator.outputcomparator.model.report.UnparsableFileFeed;
import org.mobilitydata.gtfsvalidator.outputcomparator.model.report.UnparsableRowsSummary;

public class UnparsableRowsCollectorTest {

  @Rule public final TemporaryFolder folder = new TemporaryFolder();

  @Test
  public void summaryUnparsableFiles_areGroupedByFeed() throws IOException {
    Path report = folder.newFile("latest.json").toPath();
    JsonObject root = new JsonObject();
    JsonObject summary = new JsonObject();
    JsonArray files = new JsonArray();
    files.add("stop_times.txt");
    files.add("shapes.txt");
    summary.add("unparsableFiles", files);
    root.add("summary", summary);
    root.add("notices", new JsonArray());
    writeJson(root, report);

    UnparsableRowsCollector collector = new UnparsableRowsCollector();
    collector.addLatestReport("mdb-1", "https://example.test/1.zip", report);

    UnparsableRowsSummary result = collector.toReport();
    assertThat(result.feedCount()).isEqualTo(1);
    assertThat(result.unavailableFeedCount()).isEqualTo(0);
    assertThat(result.feeds())
        .containsExactly(
            UnparsableFileFeed.create(
                "mdb-1", "https://example.test/1.zip", List.of("shapes.txt", "stop_times.txt")));
    assertThat(collector.generateLogString()).contains("mdb-1");
    assertThat(collector.generateLogString()).contains("shapes.txt, stop_times.txt");
  }

  @Test
  public void missingSummaryField_isUnavailableAndDoesNotInferFilesFromNotices()
      throws IOException {
    Path report = folder.newFile("latest.json").toPath();
    NoticeContainer notices = new NoticeContainer();
    notices.addValidationNotice(
        new InvalidFloatNotice("stop_times.txt", 4, "shape_dist_traveled", "x"));
    notices.addValidationNotice(new MissingRequiredFileNotice("feed_info.txt"));
    writeJson(notices.exportValidationNotices(), report);

    UnparsableRowsCollector collector = new UnparsableRowsCollector();
    collector.addLatestReport("mdb-2", "https://example.test/2.zip", report);

    UnparsableRowsSummary result = collector.toReport();
    assertThat(result.feedCount()).isEqualTo(0);
    assertThat(result.feeds()).isEmpty();
    assertThat(result.unavailableFeedCount()).isEqualTo(1);
    assertThat(result.unavailableFeeds())
        .containsExactly(
            UnparsableFileFeed.create("mdb-2", "https://example.test/2.zip", List.of()));
    assertThat(collector.generateLogString()).doesNotContain("No feeds had unparsable rows.");
    assertThat(collector.generateLogString())
        .contains("Unparsable-row metadata was unavailable for 1 feed(s).");
  }

  @Test
  public void malformedMetadata_isUnavailable() throws IOException {
    Path report = folder.newFile("latest.json").toPath();
    Files.writeString(report, "{not-json", StandardCharsets.UTF_8);

    Path nonArray = folder.newFile("non-array.json").toPath();
    JsonObject root = new JsonObject();
    JsonObject summary = new JsonObject();
    summary.addProperty("unparsableFiles", "stop_times.txt");
    root.add("summary", summary);
    writeJson(root, nonArray);

    UnparsableRowsCollector collector = new UnparsableRowsCollector();
    collector.addLatestReport("mdb-bad", "https://example.test/bad.zip", report);
    collector.addLatestReport("mdb-shape", "https://example.test/shape.zip", nonArray);

    UnparsableRowsSummary result = collector.toReport();
    assertThat(result.feedCount()).isEqualTo(0);
    assertThat(result.unavailableFeedCount()).isEqualTo(2);
    assertThat(collector.generateLogString()).doesNotContain("No feeds had unparsable rows.");
  }

  @Test
  public void duplicateFilesAndRepeatedFeed_areDeduplicated() throws IOException {
    Path first = folder.newFile("first.json").toPath();
    Path second = folder.newFile("second.json").toPath();
    writeUnparsableReport(first, "stop_times.txt", "stop_times.txt", "shapes.txt");
    writeUnparsableReport(second, "agency.txt");

    UnparsableRowsCollector collector = new UnparsableRowsCollector();
    collector.addLatestReport("mdb-4", "https://example.test/4.zip", first);
    collector.addLatestReport("mdb-4", "https://example.test/4.zip", second);
    collector.addLatestReport("mdb-5", "https://example.test/5.zip", first);

    UnparsableRowsSummary result = collector.toReport();
    assertThat(result.feedCount()).isEqualTo(2);
    assertThat(result.unavailableFeedCount()).isEqualTo(0);
    assertThat(result.feeds())
        .containsExactly(
            UnparsableFileFeed.create("mdb-4", "https://example.test/4.zip", List.of("agency.txt")),
            UnparsableFileFeed.create(
                "mdb-5", "https://example.test/5.zip", List.of("shapes.txt", "stop_times.txt")))
        .inOrder();
  }

  @Test
  public void missingReport_isUnavailable() {
    UnparsableRowsCollector collector = new UnparsableRowsCollector();
    collector.addLatestReport(
        "mdb-6", "https://example.test/6.zip", folder.getRoot().toPath().resolve("missing.json"));

    UnparsableRowsSummary result = collector.toReport();
    assertThat(result.feedCount()).isEqualTo(0);
    assertThat(result.feeds()).isEmpty();
    assertThat(result.unavailableFeedCount()).isEqualTo(1);
    assertThat(collector.generateLogString()).doesNotContain("No feeds had unparsable rows.");
  }

  @Test
  public void feedWithoutUnparsableRows_isOmitted() throws IOException {
    Path report = folder.newFile("latest.json").toPath();
    JsonObject root = new JsonObject();
    JsonObject summary = new JsonObject();
    summary.add("unparsableFiles", new JsonArray());
    root.add("summary", summary);
    root.add("notices", new JsonArray());
    writeJson(root, report);

    UnparsableRowsCollector collector = new UnparsableRowsCollector();
    collector.addLatestReport("mdb-3", "https://example.test/3.zip", report);

    assertThat(collector.toReport().feedCount()).isEqualTo(0);
    assertThat(collector.toReport().unavailableFeedCount()).isEqualTo(0);
    assertThat(collector.generateLogString()).contains("No feeds had unparsable rows.");
  }

  @Test
  public void generatedComment_staysWithinGitHubCommentLimit() throws IOException {
    UnparsableRowsCollector collector = new UnparsableRowsCollector();
    for (int i = 0; i < 400; i++) {
      Path report = folder.newFile("feed-" + i + ".json").toPath();
      writeUnparsableReport(report, "stop_times.txt", "shapes.txt", "agency.txt");
      collector.addLatestReport("mdb-" + i, "https://example.test/" + i + ".zip", report);
    }
    for (int i = 0; i < 400; i++) {
      collector.addLatestReport(
          "missing-" + i,
          "https://example.test/missing-" + i + ".zip",
          folder.getRoot().toPath().resolve("absent-" + i + ".json"));
    }

    String comment = collector.generateLogString();
    assertThat(comment.length()).isLessThan(65536);
    assertThat(comment).contains("400 feed(s) had unparsable rows.");
    assertThat(comment).contains("Unparsable-row metadata was unavailable for 400 feed(s).");
  }

  private static void writeUnparsableReport(Path path, String... files) throws IOException {
    JsonObject root = new JsonObject();
    JsonObject summary = new JsonObject();
    JsonArray fileArray = new JsonArray();
    for (String file : files) {
      fileArray.add(file);
    }
    summary.add("unparsableFiles", fileArray);
    root.add("summary", summary);
    root.add("notices", new JsonArray());
    writeJson(root, path);
  }

  private static void writeJson(JsonObject json, Path path) throws IOException {
    Files.writeString(path, new Gson().toJson(json), StandardCharsets.UTF_8);
  }
}
