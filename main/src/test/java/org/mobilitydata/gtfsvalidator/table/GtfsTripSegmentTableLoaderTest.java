package org.mobilitydata.gtfsvalidator.table;

import static com.google.common.truth.Truth.assertThat;

import org.junit.Test;
import org.mobilitydata.gtfsvalidator.notice.NumberOutOfRangeNotice;
import org.mobilitydata.gtfsvalidator.testing.LoadingHelper;
import org.mobilitydata.gtfsvalidator.validator.ValidatorLoaderException;

public class GtfsTripSegmentTableLoaderTest {
  @Test
  public void stopSequencesCanStartAtZero() throws ValidatorLoaderException {
    LoadingHelper helper = new LoadingHelper();
    helper.load(
        new GtfsTripSegmentTableDescriptor(),
        "trip_segment_id,trip_id,from_stop_sequence,to_stop_sequence",
        "S0,T1,0,0",
        "S1,T1,-1,1",
        "S2,T1,0,-1");

    assertThat(helper.getValidationNotices())
        .containsExactly(
            new NumberOutOfRangeNotice(
                "trip_segments.txt", 3, "from_stop_sequence", "non-negative integer", -1),
            new NumberOutOfRangeNotice(
                "trip_segments.txt", 4, "to_stop_sequence", "non-negative integer", -1));
  }
}
