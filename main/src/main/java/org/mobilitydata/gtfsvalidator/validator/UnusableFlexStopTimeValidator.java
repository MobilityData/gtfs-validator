package org.mobilitydata.gtfsvalidator.validator;

import static org.mobilitydata.gtfsvalidator.notice.SeverityLevel.ERROR;

import org.mobilitydata.gtfsvalidator.annotation.GtfsValidationNotice;
import org.mobilitydata.gtfsvalidator.annotation.GtfsValidator;
import org.mobilitydata.gtfsvalidator.notice.NoticeContainer;
import org.mobilitydata.gtfsvalidator.notice.ValidationNotice;
import org.mobilitydata.gtfsvalidator.table.GtfsPickupDropOff;
import org.mobilitydata.gtfsvalidator.table.GtfsStopTime;
import org.mobilitydata.gtfsvalidator.table.GtfsStopTimeSchema;

/**
 * Validates that each flex stop time allows pickup or drop-off.
 *
 * <p>Generated notices include {@link UnusableLocationInFlexTripNotice} and {@link
 * UnusableLocationGroupInFlexTripNotice}.
 */
@GtfsValidator
public class UnusableFlexStopTimeValidator extends SingleEntityValidator<GtfsStopTime> {
  @Override
  public void validate(GtfsStopTime stopTime, NoticeContainer noticeContainer) {
    if (!stopTime.stopId().isEmpty()
        || stopTime.pickupType() != GtfsPickupDropOff.NOT_AVAILABLE
        || stopTime.dropOffType() != GtfsPickupDropOff.NOT_AVAILABLE) {
      return;
    }
    if (!stopTime.locationId().isEmpty()) {
      noticeContainer.addValidationNotice(
          new UnusableLocationInFlexTripNotice(
              stopTime.csvRowNumber(),
              stopTime.tripId(),
              stopTime.stopSequence(),
              stopTime.locationId()));
    }
    if (!stopTime.locationGroupId().isEmpty()) {
      noticeContainer.addValidationNotice(
          new UnusableLocationGroupInFlexTripNotice(
              stopTime.csvRowNumber(),
              stopTime.tripId(),
              stopTime.stopSequence(),
              stopTime.locationGroupId()));
    }
  }

  /** The location has both pickup and drop-off unavailable for this stop time in a flex trip. */
  @GtfsValidationNotice(
      severity = ERROR,
      files = @GtfsValidationNotice.FileRefs(GtfsStopTimeSchema.class))
  public static class UnusableLocationInFlexTripNotice extends ValidationNotice {
    /** The row of the faulty record. */
    private final int csvRowNumber;

    /** The trip containing the faulty stop time. */
    private final String tripId;

    /** The sequence of the faulty stop time within the trip. */
    private final int stopSequence;

    /** The identifier of the unusable location. */
    private final String locationId;

    public UnusableLocationInFlexTripNotice(
        int csvRowNumber, String tripId, int stopSequence, String locationId) {
      this.csvRowNumber = csvRowNumber;
      this.tripId = tripId;
      this.stopSequence = stopSequence;
      this.locationId = locationId;
    }
  }

  /**
   * The location group has both pickup and drop-off unavailable for this stop time in a flex trip.
   */
  @GtfsValidationNotice(
      severity = ERROR,
      files = @GtfsValidationNotice.FileRefs(GtfsStopTimeSchema.class))
  public static class UnusableLocationGroupInFlexTripNotice extends ValidationNotice {
    /** The row of the faulty record. */
    private final int csvRowNumber;

    /** The trip containing the faulty stop time. */
    private final String tripId;

    /** The sequence of the faulty stop time within the trip. */
    private final int stopSequence;

    /** The identifier of the unusable location group. */
    private final String locationGroupId;

    public UnusableLocationGroupInFlexTripNotice(
        int csvRowNumber, String tripId, int stopSequence, String locationGroupId) {
      this.csvRowNumber = csvRowNumber;
      this.tripId = tripId;
      this.stopSequence = stopSequence;
      this.locationGroupId = locationGroupId;
    }
  }
}
