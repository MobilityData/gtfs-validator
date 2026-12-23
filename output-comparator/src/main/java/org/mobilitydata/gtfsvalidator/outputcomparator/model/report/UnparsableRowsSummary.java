package org.mobilitydata.gtfsvalidator.outputcomparator.model.report;

import com.google.auto.value.AutoValue;
import java.util.List;

/**
 * Feeds in the latest acceptance-test run that had unparsable rows, grouped by file.
 *
 * <p>{@code unavailableFeeds} lists feeds whose latest report did not provide readable {@code
 * summary.unparsableFiles} metadata. Those feeds are not treated as having no unparsable rows.
 */
@AutoValue
public abstract class UnparsableRowsSummary {
  public abstract int feedCount();

  public abstract List<UnparsableFileFeed> feeds();

  public abstract int unavailableFeedCount();

  public abstract List<UnparsableFileFeed> unavailableFeeds();

  public static UnparsableRowsSummary create(
      int feedCount,
      List<UnparsableFileFeed> feeds,
      int unavailableFeedCount,
      List<UnparsableFileFeed> unavailableFeeds) {
    return new AutoValue_UnparsableRowsSummary(
        feedCount, feeds, unavailableFeedCount, unavailableFeeds);
  }
}
