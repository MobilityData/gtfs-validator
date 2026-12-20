package org.mobilitydata.gtfsvalidator.outputcomparator.model.report;

import com.google.auto.value.AutoValue;
import java.util.List;

/** One acceptance-test feed and the files that had unparsable rows. */
@AutoValue
public abstract class UnparsableFileFeed {
  public abstract String sourceId();

  public abstract String sourceUrl();

  public abstract List<String> files();

  public static UnparsableFileFeed create(String sourceId, String sourceUrl, List<String> files) {
    return new AutoValue_UnparsableFileFeed(sourceId, sourceUrl, files);
  }
}
