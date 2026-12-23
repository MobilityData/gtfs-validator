package org.mobilitydata.gtfsvalidator.validator;

import static org.mobilitydata.gtfsvalidator.notice.SeverityLevel.WARNING;

import org.mobilitydata.gtfsvalidator.annotation.GtfsValidationNotice;
import org.mobilitydata.gtfsvalidator.annotation.GtfsValidationNotice.FileRefs;
import org.mobilitydata.gtfsvalidator.annotation.GtfsValidator;
import org.mobilitydata.gtfsvalidator.notice.NoticeContainer;
import org.mobilitydata.gtfsvalidator.notice.ValidationNotice;
import org.mobilitydata.gtfsvalidator.table.GtfsPickupDropOff;
import org.mobilitydata.gtfsvalidator.table.GtfsStopTime;
import org.mobilitydata.gtfsvalidator.table.GtfsStopTimeSchema;

/**
 * Validates that each stop time referencing a stop allows riders to board or alight.
 *
 * <p>Generated notice: {@link UnusableStopInTripNotice}.
 */
@GtfsValidator
public class UnusableStopInTripValidator extends SingleEntityValidator<GtfsStopTime> {

  @Override
  public void validate(GtfsStopTime stopTime, NoticeContainer noticeContainer) {
    // GTFS-Flex rows that use location_id or location_group_id are covered by separate rules.
    if (!stopTime.hasStopId()) {
      return;
    }
    if (stopTime.pickupType() == GtfsPickupDropOff.NOT_AVAILABLE
        && stopTime.dropOffType() == GtfsPickupDropOff.NOT_AVAILABLE) {
      noticeContainer.addValidationNotice(
          new UnusableStopInTripNotice(
              stopTime.csvRowNumber(),
              stopTime.stopId(),
              stopTime.tripId(),
              stopTime.stopSequence()));
    }
  }

  @Override
  public boolean shouldCallValidate(ColumnInspector header) {
    // pickup_type and drop_off_type default to 0 (regularly scheduled) when absent, so a notice is
    // only possible when stop_id and both columns are present.
    return header != null
        && header.hasColumn(GtfsStopTime.STOP_ID_FIELD_NAME)
        && header.hasColumn(GtfsStopTime.PICKUP_TYPE_FIELD_NAME)
        && header.hasColumn(GtfsStopTime.DROP_OFF_TYPE_FIELD_NAME);
  }

  /**
   * A stop in a trip has neither pickup nor drop-off available.
   *
   * <p>The `stop_times.txt` record references a `stop_id`, and both `pickup_type` and
   * `drop_off_type` are `1` (not available), so riders cannot board or alight at this stop for this
   * trip.
   */
  @GtfsValidationNotice(severity = WARNING, files = @FileRefs(GtfsStopTimeSchema.class))
  static class UnusableStopInTripNotice extends ValidationNotice {

    /** The row number of the faulty record. */
    private final int csvRowNumber;

    /** The `stop_times.stop_id` of the faulty record. */
    private final String stopId;

    /** The `stop_times.trip_id` of the faulty record. */
    private final String tripId;

    /** The `stop_times.stop_sequence` of the faulty record. */
    private final int stopSequence;

    UnusableStopInTripNotice(int csvRowNumber, String stopId, String tripId, int stopSequence) {
      this.csvRowNumber = csvRowNumber;
      this.stopId = stopId;
      this.tripId = tripId;
      this.stopSequence = stopSequence;
    }
  }
}
