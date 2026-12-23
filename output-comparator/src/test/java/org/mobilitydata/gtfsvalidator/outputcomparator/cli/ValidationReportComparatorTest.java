package org.mobilitydata.gtfsvalidator.outputcomparator.cli;

import static com.google.common.truth.Truth.assertThat;
import static org.mobilitydata.gtfsvalidator.outputcomparator.cli.TestHelper.writeFile;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutionException;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mobilitydata.gtfsvalidator.notice.MissingRecommendedFieldNotice;
import org.mobilitydata.gtfsvalidator.notice.MissingRecommendedFileNotice;
import org.mobilitydata.gtfsvalidator.notice.MissingRequiredFileNotice;
import org.mobilitydata.gtfsvalidator.notice.NoticeContainer;
import org.mobilitydata.gtfsvalidator.notice.ThreadExecutionError;
import org.mobilitydata.gtfsvalidator.notice.UnknownColumnNotice;
import org.mobilitydata.gtfsvalidator.notice.UnknownFileNotice;
import org.mobilitydata.gtfsvalidator.notice.ValidationNotice;
import org.mobilitydata.gtfsvalidator.outputcomparator.cli.ValidationReportComparator.Result;
import org.mobilitydata.gtfsvalidator.outputcomparator.model.SourceUrlContainer;
import org.mobilitydata.gtfsvalidator.outputcomparator.model.report.AcceptanceReport;
import org.mobilitydata.gtfsvalidator.outputcomparator.model.report.AffectedSource;
import org.mobilitydata.gtfsvalidator.outputcomparator.model.report.ChangedNotice;
import org.mobilitydata.gtfsvalidator.outputcomparator.model.report.CorruptedSources;
import org.mobilitydata.gtfsvalidator.outputcomparator.model.report.UnparsableFileFeed;

public class ValidationReportComparatorTest {

  private static final String REFERENCE_REPORT_NAME = "reference.json";
  private static final String LATEST_REPORT_NAME = "latest.json";

  @Rule public final TemporaryFolder reportsDir = new TemporaryFolder();

  @Test
  public void acceptanceReport() throws IOException {
    Arguments args = defaultArgs();

    List<File> reportDirs =
        ImmutableList.of(
            // Drops a warning and adds an error.
            constructBeforeAndAfterReports(
                "feed-id-a",
                ImmutableList.of(new MissingRecommendedFileNotice("b.txt")),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))),
            // Drops two errors and adds a warning.
            constructBeforeAndAfterReports(
                "feed-id-b",
                ImmutableList.of(
                    new MissingRequiredFileNotice("a.txt"), new MissingRequiredFileNotice("c.txt")),
                ImmutableList.of(new MissingRecommendedFileNotice("b.txt"))),
            // Drops an info notice (unknown_file) and adds a different info notice
            // (unknown_column).
            constructBeforeAndAfterReports(
                "feed-id-d",
                ImmutableList.of(new UnknownFileNotice("old.txt")),
                ImmutableList.of(new UnknownColumnNotice("f.txt", "col", 1))),
            // A "corrupted" source directory with no feeds.
            new File(reportsDir.getRoot(), "feed-id-c"));

    // Note that we don't include feed-id-c here.
    SourceUrlContainer sourceUrlContainer =
        new SourceUrlContainer(
            ImmutableMap.of(
                "feed-id-a", "url-a",
                "feed-id-b", "url-b",
                "feed-id-c", "url-c",
                "feed-id-d", "url-d"));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, sourceUrlContainer);

    AcceptanceReport report = result.report();

    assertThat(report.newErrors())
        .containsExactly(
            new ChangedNotice("missing_required_file")
                .addAffectedSource(AffectedSource.create("feed-id-a", "url-a", 1)));
    assertThat(report.droppedErrors())
        .containsExactly(
            new ChangedNotice("missing_required_file")
                .addAffectedSource(AffectedSource.create("feed-id-b", "url-b", 2)));
    assertThat(report.newWarnings())
        .containsExactly(
            new ChangedNotice("missing_recommended_file")
                .addAffectedSource(AffectedSource.create("feed-id-b", "url-b", 1)));
    assertThat(report.droppedWarnings())
        .containsExactly(
            new ChangedNotice("missing_recommended_file")
                .addAffectedSource(AffectedSource.create("feed-id-a", "url-a", 1)));
    assertThat(report.newInfoNotices())
        .containsExactly(
            new ChangedNotice("unknown_column")
                .addAffectedSource(AffectedSource.create("feed-id-d", "url-d", 1)));
    assertThat(report.droppedInfoNotices())
        .containsExactly(
            new ChangedNotice("unknown_file")
                .addAffectedSource(AffectedSource.create("feed-id-d", "url-d", 1)));

    CorruptedSources corruptedSources = report.corruptedSources();
    assertThat(corruptedSources.sourceIdCount()).isEqualTo(4);
    assertThat(corruptedSources.corruptedSourcesCount()).isEqualTo(1);
    assertThat(corruptedSources.corruptedSources()).containsExactly("feed-id-c");
    assertThat(report.unparsableRows().feedCount()).isEqualTo(0);
    assertThat(report.unparsableRows().feeds()).isEmpty();
    // These fixture reports have no summary.unparsableFiles field.
    assertThat(report.unparsableRows().unavailableFeedCount()).isEqualTo(4);
  }

  @Test
  public void unparsableRows_areGroupedByFeedAndFile() throws IOException {
    Arguments args = defaultArgs();
    File clean =
        constructBeforeAndAfterReports(
            "feed-id-a",
            ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
            ImmutableList.of(new MissingRequiredFileNotice("a.txt")));
    File unparsable =
        constructBeforeAndAfterReports(
            "feed-id-b",
            ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
            ImmutableList.of(new MissingRequiredFileNotice("a.txt")));
    writeUnparsableLatestReport(
        unparsable.toPath().resolve(LATEST_REPORT_NAME), "stop_times.txt", "shapes.txt");
    File corruptedLatestOnly = new File(reportsDir.getRoot(), "feed-id-c");
    corruptedLatestOnly.mkdirs();
    writeUnparsableLatestReport(
        corruptedLatestOnly.toPath().resolve(LATEST_REPORT_NAME), "agency.txt");

    SourceUrlContainer sourceUrlContainer =
        new SourceUrlContainer(
            ImmutableMap.of(
                "feed-id-a", "url-a",
                "feed-id-b", "url-b",
                "feed-id-c", "url-c"));

    Result result =
        new ValidationReportComparator()
            .compareValidationRuns(
                args, ImmutableList.of(clean, unparsable, corruptedLatestOnly), sourceUrlContainer);

    assertThat(result.report().unparsableRows().feedCount()).isEqualTo(2);
    assertThat(result.report().unparsableRows().feeds())
        .containsExactly(
            UnparsableFileFeed.create(
                "feed-id-b", "url-b", ImmutableList.of("shapes.txt", "stop_times.txt")),
            UnparsableFileFeed.create("feed-id-c", "url-c", ImmutableList.of("agency.txt")))
        .inOrder();
    assertThat(result.reportSummary()).contains("2 feed(s) had unparsable rows.");
    assertThat(result.reportSummary()).contains("| feed-id-b | shapes.txt, stop_times.txt |");
    assertThat(result.reportSummary()).contains("| feed-id-c | agency.txt |");
    assertThat(result.reportSummary())
        .contains("Unparsable-row metadata was unavailable for 1 feed(s).");
    assertThat(result.report().unparsableRows().unavailableFeedCount()).isEqualTo(1);
    assertThat(result.report().corruptedSources().corruptedSources()).containsExactly("feed-id-c");
  }

  @Test
  public void addedErrorNotice_summaryString() throws Exception {
    Arguments args = defaultArgs();
    args.setNewErrorThreshold(1);
    args.setPercentInvalidDatasetsThreshold(25);

    List<File> reportDirs =
        ImmutableList.of(
            constructBeforeAndAfterReports(
                "feed-id-a",
                ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))),
            // We have a single additional error notice in feed b.
            constructBeforeAndAfterReports(
                "feed-id-b",
                ImmutableList.of(),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, constructSourceUrls());

    assertThat(result.reportSummary())
        .isEqualTo(
            "## \uD83D\uDCDD Acceptance Test Report\n"
                + "### \uD83D\uDCCB Summary\n"
                + "❌ The rule acceptance test has failed.\n"
                + "### \uD83D\uDCCA Notices Comparison\n"
                + "<details>\n"
                + "<summary><strong>New Errors</strong> (1 out of 2 datasets, ~50%) ❌</summary>\n"
                + "<p>Details of new errors due to code change, which is above the provided threshold of 25%.</p>\n"
                + "\n"
                + "| Dataset | Notice Code |\n"
                + "|---------|-------------|\n"
                + "| feed-id-b | missing_required_file |\n"
                + "</details>\n"
                + "<details>\n"
                + "<summary><strong>Dropped Errors</strong> (0 out of 2 datasets, ~0%) ✅</summary>\n"
                + "<p>No changes were detected due to the code change.</p>\n"
                + "</details>\n"
                + "<details>\n"
                + "<summary><strong>New Warnings</strong> (0 out of 2 datasets, ~0%) ✅</summary>\n"
                + "<p>No changes were detected due to the code change.</p>\n"
                + "</details>\n"
                + "<details>\n"
                + "<summary><strong>Dropped Warnings</strong> (0 out of 2 datasets, ~0%) ✅</summary>\n"
                + "<p>No changes were detected due to the code change.</p>\n"
                + "</details>\n"
                + "<details>\n"
                + "<summary><strong>New Info Notices</strong> (0 out of 2 datasets, ~0%) ✅</summary>\n"
                + "<p>No changes were detected due to the code change.</p>\n"
                + "</details>\n"
                + "<details>\n"
                + "<summary><strong>Dropped Info Notices</strong> (0 out of 2 datasets, ~0%) ✅</summary>\n"
                + "<p>No changes were detected due to the code change.</p>\n"
                + "</details>\n"
                + "\n"
                + "### \uD83D\uDEE1\uFE0F Corruption Check\n"
                + "0 out of 2 sources (~0 %) are corrupted.\n\n\n\n"
                + "### 💾 Out of Memory Check\n"
                + "No datasets experienced an OutOfMemoryError.\n\n\n"
                + "### Unparsable rows\n"
                + "No feeds with available unparsable-row metadata had unparsable rows.\n"
                + "Unparsable-row metadata was unavailable for 2 feed(s).\n"
                + "<details>\n"
                + "<summary>Feeds with unavailable unparsable-row metadata</summary>\n\n"
                + "- feed-id-a\n"
                + "- feed-id-b\n"
                + "\n"
                + "</details>\n\n"
                + "### ⏱️ Performance Assessment\n\n"
                + "No performance data to compare.\n\n");
  }

  @Test
  public void referenceCommit_isNamedInSummary() throws Exception {
    Arguments args = defaultArgs();
    args.setNewErrorThreshold(1);
    args.setPercentInvalidDatasetsThreshold(25);
    args.setCommitSha("abc123");
    args.setReferenceCommitSha("def456");

    List<File> reportDirs =
        ImmutableList.of(
            constructBeforeAndAfterReports("feed-id-a", ImmutableList.of(), ImmutableList.of()));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, constructSourceUrls());

    assertThat(result.reportSummary())
        .contains(
            "✅ The rule acceptance has passed for commit abc123\n"
                + "Compared with the reference validator built from commit def456.\n");
  }

  @Test
  public void noChangeInNotices_noFailure() throws Exception {
    Arguments args = defaultArgs();
    args.setNewErrorThreshold(1);
    args.setPercentInvalidDatasetsThreshold(25);

    List<File> reportDirs =
        ImmutableList.of(
            constructBeforeAndAfterReports(
                "feed-id-a",
                ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))),
            constructBeforeAndAfterReports("feed-id-b", ImmutableList.of(), ImmutableList.of()));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, constructSourceUrls());

    assertThat(result.failure()).isFalse();
  }

  @Test
  public void addedErrorNotice_aboveThresholds_failure() throws Exception {
    Arguments args = defaultArgs();
    args.setNewErrorThreshold(1);
    args.setPercentInvalidDatasetsThreshold(25);

    List<File> reportDirs =
        ImmutableList.of(
            constructBeforeAndAfterReports(
                "feed-id-a",
                ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))),
            // We have a single additional error notice in feed b.
            constructBeforeAndAfterReports(
                "feed-id-b",
                ImmutableList.of(),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, constructSourceUrls());

    // 1 additional error notice is enough to invalidate one dataset, for an invalid dataset
    // threshold of 50%.
    assertThat(result.failure()).isTrue();

    assertThat(result.report().newErrors())
        .containsExactly(
            new ChangedNotice("missing_required_file")
                .addAffectedSource(AffectedSource.create("feed-id-b", "url", 1)));
    assertThat(result.report().droppedErrors()).isEmpty();
    assertThat(result.report().newWarnings()).isEmpty();
    assertThat(result.report().droppedWarnings()).isEmpty();
  }

  @Test
  public void addedErrorNotice_belowNewNoticeThreshold_noFailure() throws Exception {
    Arguments args = defaultArgs();
    args.setNewErrorThreshold(2);
    args.setPercentInvalidDatasetsThreshold(25);

    List<File> reportDirs =
        ImmutableList.of(
            constructBeforeAndAfterReports(
                "feed-id-a",
                ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))),
            // We have a single additional error notice in feed b.
            constructBeforeAndAfterReports(
                "feed-id-b",
                ImmutableList.of(),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, constructSourceUrls());

    // 1 additional error notice is NOT enough to invalidate one dataset, for an invalid dataset
    // threshold of 0%.
    assertThat(result.failure()).isFalse();
  }

  @Test
  public void addedErrorNotice_belowInvalidDatasetThreshold_noFailure() throws Exception {
    Arguments args = defaultArgs();
    args.setNewErrorThreshold(1);
    args.setPercentInvalidDatasetsThreshold(75);

    List<File> reportDirs =
        ImmutableList.of(
            constructBeforeAndAfterReports(
                "feed-id-a",
                ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))),
            // We have a single additional error notice in feed b.
            constructBeforeAndAfterReports(
                "feed-id-b",
                ImmutableList.of(),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, constructSourceUrls());

    // 1 additional error notice is enough to invalidate one dataset, for an invalid dataset
    // threshold of 50%, which is NOT above the invalid dataset threshold.
    assertThat(result.failure()).isFalse();
  }

  @Test
  public void addedErrorNotice_aboveThresholds_reportOnly_noFailure() throws Exception {
    Arguments args = defaultArgs();
    args.setNewErrorThreshold(1);
    args.setPercentInvalidDatasetsThreshold(25);
    args.setReportOnly(true);

    List<File> reportDirs =
        ImmutableList.of(
            constructBeforeAndAfterReports(
                "feed-id-a",
                ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))),
            constructBeforeAndAfterReports(
                "feed-id-b",
                ImmutableList.of(),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, constructSourceUrls());

    // The new error is still reported, but does not fail the comparison.
    assertThat(result.failure()).isFalse();
    assertThat(result.report().newErrors()).hasSize(1);
    assertThat(result.reportSummary()).contains("without pass or fail");
    assertThat(result.reportSummary()).doesNotContain("has failed");
    assertThat(result.reportSummary()).doesNotContain("❌");
    assertThat(result.reportSummary()).doesNotContain("threshold");
  }

  @Test
  public void droppedErrorNotice_aboveThresholds_failure() throws Exception {
    Arguments args = defaultArgs();
    args.setNewErrorThreshold(1);
    args.setPercentInvalidDatasetsThreshold(25);

    List<File> reportDirs =
        ImmutableList.of(
            constructBeforeAndAfterReports(
                "feed-id-a",
                ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))),
            // We have a single dropped error notice in feed b.
            constructBeforeAndAfterReports(
                "feed-id-b",
                ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
                ImmutableList.of()));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, constructSourceUrls());

    // 1 dropped error notice is enough to invalidate one dataset, for an invalid dataset
    // threshold of 50%.
    assertThat(result.failure()).isTrue();
  }

  @Test
  public void addedWarningNotice_aboveThresholds_failure() throws Exception {
    Arguments args = defaultArgs();
    args.setNewErrorThreshold(1);
    args.setPercentInvalidDatasetsThreshold(25);

    List<File> reportDirs =
        ImmutableList.of(
            constructBeforeAndAfterReports(
                "feed-id-a",
                ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))),
            // We have a single dropped error notice in feed b.
            constructBeforeAndAfterReports(
                "feed-id-b",
                ImmutableList.of(),
                ImmutableList.of(new MissingRecommendedFieldNotice("a.txt", 1, "field"))));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, constructSourceUrls());

    // 1 added warning notice is enough to invalidate one dataset, for an invalid dataset
    // threshold of 50%.
    assertThat(result.failure()).isTrue();
  }

  @Test
  public void droppedWarningNotice_aboveThresholds_failure() throws Exception {
    Arguments args = defaultArgs();
    args.setNewErrorThreshold(1);
    args.setPercentInvalidDatasetsThreshold(25);

    List<File> reportDirs =
        ImmutableList.of(
            constructBeforeAndAfterReports(
                "feed-id-a",
                ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))),
            // We have a single dropped error notice in feed b.
            constructBeforeAndAfterReports(
                "feed-id-b",
                ImmutableList.of(new MissingRecommendedFieldNotice("a.txt", 1, "field")),
                ImmutableList.of()));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, constructSourceUrls());

    // 1 dropped warning notice is enough to invalidate one dataset, for an invalid dataset
    // threshold of 50%.
    assertThat(result.failure()).isTrue();
  }

  @Test
  public void addedInfoNotice_aboveThresholds_failure() throws Exception {
    Arguments args = defaultArgs();
    args.setNewErrorThreshold(1);
    args.setPercentInvalidDatasetsThreshold(25);

    List<File> reportDirs =
        ImmutableList.of(
            constructBeforeAndAfterReports(
                "feed-id-a",
                ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))),
            // We have a single additional info notice in feed b.
            constructBeforeAndAfterReports(
                "feed-id-b", ImmutableList.of(), ImmutableList.of(new UnknownFileNotice("x.txt"))));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, constructSourceUrls());

    // 1 additional info notice is enough to invalidate one dataset, for an invalid dataset
    // threshold of 50%.
    assertThat(result.failure()).isTrue();

    assertThat(result.report().newInfoNotices())
        .containsExactly(
            new ChangedNotice("unknown_file")
                .addAffectedSource(AffectedSource.create("feed-id-b", "url", 1)));
    assertThat(result.report().droppedInfoNotices()).isEmpty();
    assertThat(result.report().newErrors()).isEmpty();
    assertThat(result.report().newWarnings()).isEmpty();
  }

  @Test
  public void droppedInfoNotice_aboveThresholds_failure() throws Exception {
    Arguments args = defaultArgs();
    args.setNewErrorThreshold(1);
    args.setPercentInvalidDatasetsThreshold(25);

    List<File> reportDirs =
        ImmutableList.of(
            constructBeforeAndAfterReports(
                "feed-id-a",
                ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))),
            // We have a single dropped info notice in feed b.
            constructBeforeAndAfterReports(
                "feed-id-b", ImmutableList.of(new UnknownFileNotice("x.txt")), ImmutableList.of()));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, constructSourceUrls());

    // 1 dropped info notice is enough to invalidate one dataset, for an invalid dataset
    // threshold of 50%.
    assertThat(result.failure()).isTrue();
  }

  @Test
  public void corruptedSource_aboveThresholds_failure() throws Exception {
    Arguments args = defaultArgs();
    args.setPercentCorruptedSourcesThreshold(25);

    List<File> reportDirs =
        ImmutableList.of(
            constructBeforeAndAfterReports(
                "feed-id-a",
                ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
                ImmutableList.of(new MissingRequiredFileNotice("a.txt"))),
            // A "corrupted" source directory with no feeds.
            new File(reportsDir.getRoot(), "feed-id-b"));

    SourceUrlContainer sourceUrlContainer =
        new SourceUrlContainer(ImmutableMap.of("feed-id-a", "url-a", "feed-id-b", "url-b"));

    ValidationReportComparator comparator = new ValidationReportComparator();
    Result result = comparator.compareValidationRuns(args, reportDirs, sourceUrlContainer);

    // 1 corrupted source out of 2 = 50% corrupted = above threshold.
    assertThat(result.failure()).isTrue();
  }

  @Test
  public void truncatedReport_isCorruptedSource() throws Exception {
    Arguments args = defaultArgs();
    File truncatedDir =
        constructBeforeAndAfterReports(
            "feed-id-a",
            ImmutableList.of(new MissingRequiredFileNotice("a.txt")),
            ImmutableList.of(new MissingRequiredFileNotice("a.txt")));
    // The latest report was cut short, as in a run whose report was not fully written.
    Path latestReport = truncatedDir.toPath().resolve(LATEST_REPORT_NAME);
    String content = Files.readString(latestReport);
    Files.writeString(latestReport, content.substring(0, content.length() / 2));
    File validDir =
        constructBeforeAndAfterReports(
            "feed-id-b",
            ImmutableList.of(),
            ImmutableList.of(new MissingRequiredFileNotice("b.txt")));

    Result result =
        new ValidationReportComparator()
            .compareValidationRuns(
                args, ImmutableList.of(truncatedDir, validDir), constructSourceUrls());

    // The truncated report does not stop the comparison: it is reported as corrupted, and the
    // other dataset is still compared.
    assertThat(result.report().corruptedSources().corruptedSources()).containsExactly("feed-id-a");
    assertThat(result.report().newErrors()).hasSize(1);
    assertThat(result.report().newErrors().get(0).noticeCode()).isEqualTo("missing_required_file");
  }

  @Test
  public void outOfMemoryErrorInSystemErrors_isReportedAndNotCompared() throws Exception {
    Arguments args = defaultArgs();
    // The latest run lost a notice because a validation thread ran out of memory.
    File reportDir =
        constructBeforeAndAfterReports(
            "feed-id-a",
            ImmutableList.of(
                new MissingRequiredFileNotice("a.txt"), new MissingRequiredFileNotice("b.txt")),
            ImmutableList.of(new MissingRequiredFileNotice("a.txt")));
    NoticeContainer latestSystemErrors = new NoticeContainer();
    latestSystemErrors.addSystemError(
        new ThreadExecutionError(new ExecutionException(new OutOfMemoryError("Java heap space"))));
    writeFile(
        latestSystemErrors.exportSystemErrors(),
        reportDir.toPath().resolve(args.getLatestSystemErrorsName()));

    Result result =
        new ValidationReportComparator()
            .compareValidationRuns(args, ImmutableList.of(reportDir), constructSourceUrls());

    assertThat(result.reportSummary()).contains("1 dataset(s) experienced an OutOfMemoryError.");
    assertThat(result.reportSummary()).contains("| feed-id-a | ✅ | ⚠️ |");
    assertThat(result.report().droppedErrors()).isEmpty();
    assertThat(result.report().corruptedSources().corruptedSources()).isEmpty();
    assertThat(result.report().corruptedSources().sourceIdCount()).isEqualTo(0);
    // 1 latest out of memory source out of 1 = 100%, above the 25% threshold.
    assertThat(result.failure()).isTrue();
  }

  @Test
  public void outOfMemoryErrorWithoutReport_isReported() throws Exception {
    // The script only runs on the Linux runners of the acceptance tests, and bash on Windows
    // runners cannot be relied on to handle Windows paths.
    Assume.assumeFalse(System.getProperty("os.name").startsWith("Windows"));
    Arguments args = defaultArgs();
    // The reference JVM died of an OutOfMemoryError before writing its reports, and
    // scripts/write_oom_system_errors.sh wrote the system errors report.
    File reportDir =
        constructBeforeAndAfterReports(
            "feed-id-a", ImmutableList.of(), ImmutableList.of(new MissingRequiredFileNotice("a")));
    Files.delete(reportDir.toPath().resolve(REFERENCE_REPORT_NAME));
    // Runs the script itself so that this test fails if its output stops matching what the
    // comparator expects. Gradle runs the tests from the module directory.
    Process script =
        new ProcessBuilder(
                "bash",
                Path.of("..", "scripts", "write_oom_system_errors.sh").toString(),
                reportDir.toPath().resolve(args.getReferenceSystemErrorsName()).toString())
            .inheritIO()
            .start();
    assertThat(script.waitFor()).isEqualTo(0);

    Result result =
        new ValidationReportComparator()
            .compareValidationRuns(args, ImmutableList.of(reportDir), constructSourceUrls());

    assertThat(result.reportSummary()).contains("| feed-id-a | ⚠️ | ✅ |");
    assertThat(result.report().corruptedSources().corruptedSources()).isEmpty();
    assertThat(result.report().corruptedSources().sourceIdCount()).isEqualTo(0);
    // Only the reference ran out of memory, which is not a regression of the latest version.
    assertThat(result.failure()).isFalse();
  }

  private static Arguments defaultArgs() {
    Arguments args = new Arguments();
    args.setReferenceValidationReportName(REFERENCE_REPORT_NAME);
    args.setLatestValidationReportName(LATEST_REPORT_NAME);
    args.setPercentCorruptedSourcesThreshold(25);
    args.setPercentInvalidDatasetsThreshold(25);
    args.setNewErrorThreshold(1);
    return args;
  }

  private SourceUrlContainer constructSourceUrls() {
    ImmutableMap.Builder<String, String> sourceUrlMapping = ImmutableMap.builder();
    for (File path : reportsDir.getRoot().listFiles()) {
      sourceUrlMapping.put(path.getName(), "url");
    }
    return new SourceUrlContainer(sourceUrlMapping.build());
  }

  private File constructBeforeAndAfterReports(
      String sourceId,
      ImmutableList<ValidationNotice> beforeNotices,
      ImmutableList<ValidationNotice> afterNotices)
      throws IOException {
    Path reportDir = reportsDir.getRoot().toPath().resolve(sourceId);
    writeFile(
        new NoticeContainer().addValidationNotices(beforeNotices).exportValidationNotices(),
        reportDir.resolve(REFERENCE_REPORT_NAME));
    writeFile(
        new NoticeContainer().addValidationNotices(afterNotices).exportValidationNotices(),
        reportDir.resolve(LATEST_REPORT_NAME));
    return reportDir.toFile();
  }

  private static void writeUnparsableLatestReport(Path latestReport, String... files)
      throws IOException {
    com.google.gson.JsonObject root = new com.google.gson.JsonObject();
    com.google.gson.JsonObject summary = new com.google.gson.JsonObject();
    com.google.gson.JsonArray fileArray = new com.google.gson.JsonArray();
    for (String file : files) {
      fileArray.add(file);
    }
    summary.add("unparsableFiles", fileArray);
    root.add("summary", summary);
    root.add("notices", new com.google.gson.JsonArray());
    Files.writeString(latestReport, root.toString());
  }
}
