package org.mobilitydata.gtfsvalidator.validator;

import static com.google.common.truth.Truth.assertThat;
import static org.mobilitydata.gtfsvalidator.notice.SeverityLevel.ERROR;

import java.util.List;
import org.junit.Test;
import org.mobilitydata.gtfsvalidator.notice.NoticeContainer;
import org.mobilitydata.gtfsvalidator.notice.ValidationNotice;
import org.mobilitydata.gtfsvalidator.table.GtfsPickupDropOff;
import org.mobilitydata.gtfsvalidator.table.GtfsStopTime;
import org.mobilitydata.gtfsvalidator.validator.UnusableFlexStopTimeValidator.UnusableLocationGroupInFlexTripNotice;
import org.mobilitydata.gtfsvalidator.validator.UnusableFlexStopTimeValidator.UnusableLocationInFlexTripNotice;

public class UnusableFlexStopTimeValidatorTest {
  private static GtfsStopTime.Builder stopTime() {
    return new GtfsStopTime.Builder()
        .setCsvRowNumber(7)
        .setTripId("trip")
        .setStopSequence(3)
        .setPickupType(GtfsPickupDropOff.NOT_AVAILABLE)
        .setDropOffType(GtfsPickupDropOff.NOT_AVAILABLE);
  }

  private static List<ValidationNotice> notices(GtfsStopTime.Builder builder) {
    NoticeContainer container = new NoticeContainer();
    new UnusableFlexStopTimeValidator().validate(builder.build(), container);
    return container.getValidationNotices();
  }

  @Test
  public void unusableLocation() {
    assertThat(notices(stopTime().setLocationId("zone")))
        .containsExactly(new UnusableLocationInFlexTripNotice(7, "trip", 3, "zone"));
    assertThat(ValidationNotice.getDefaultSeverityLevel(UnusableLocationInFlexTripNotice.class))
        .isEqualTo(ERROR);
  }

  @Test
  public void unusableLocationGroup() {
    assertThat(notices(stopTime().setLocationGroupId("group")))
        .containsExactly(new UnusableLocationGroupInFlexTripNotice(7, "trip", 3, "group"));
    assertThat(
            ValidationNotice.getDefaultSeverityLevel(UnusableLocationGroupInFlexTripNotice.class))
        .isEqualTo(ERROR);
  }

  @Test
  public void availablePickupOrDropOff() {
    for (GtfsPickupDropOff pickup : GtfsPickupDropOff.values()) {
      for (GtfsPickupDropOff dropOff : GtfsPickupDropOff.values()) {
        if (pickup == GtfsPickupDropOff.NOT_AVAILABLE
            && dropOff == GtfsPickupDropOff.NOT_AVAILABLE) {
          continue;
        }
        assertThat(
                notices(
                    stopTime().setLocationId("zone").setPickupType(pickup).setDropOffType(dropOff)))
            .isEmpty();
        assertThat(
                notices(
                    stopTime()
                        .setLocationGroupId("group")
                        .setPickupType(pickup)
                        .setDropOffType(dropOff)))
            .isEmpty();
      }
    }
  }

  @Test
  public void defaultsAllowPickupAndDropOff() {
    assertThat(notices(new GtfsStopTime.Builder().setLocationId("zone"))).isEmpty();
    assertThat(notices(new GtfsStopTime.Builder().setLocationGroupId("group"))).isEmpty();
  }

  @Test
  public void regularStopIsExcluded() {
    assertThat(notices(stopTime().setStopId("stop"))).isEmpty();
    assertThat(
            notices(stopTime().setStopId("stop").setLocationId("zone").setLocationGroupId("group")))
        .isEmpty();
  }

  @Test
  public void missingFlexIdentifiers() {
    assertThat(notices(stopTime())).isEmpty();
    assertThat(notices(stopTime().setLocationId("").setLocationGroupId(""))).isEmpty();
  }

  @Test
  public void bothFlexIdentifiers() {
    assertThat(notices(stopTime().setLocationId("zone").setLocationGroupId("group")))
        .containsExactly(
            new UnusableLocationInFlexTripNotice(7, "trip", 3, "zone"),
            new UnusableLocationGroupInFlexTripNotice(7, "trip", 3, "group"));
  }
}
