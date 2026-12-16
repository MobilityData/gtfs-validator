/*
 * Copyright 2026 MobilityData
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
package org.mobilitydata.gtfsvalidator.validator;

import static com.google.common.truth.Truth.assertThat;

import com.google.common.collect.ImmutableList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;
import org.mobilitydata.gtfsvalidator.notice.MissingRecommendedFieldNotice;
import org.mobilitydata.gtfsvalidator.notice.NoticeContainer;
import org.mobilitydata.gtfsvalidator.notice.ValidationNotice;
import org.mobilitydata.gtfsvalidator.parsing.CsvHeader;
import org.mobilitydata.gtfsvalidator.table.GtfsStopTime;
import org.mobilitydata.gtfsvalidator.table.GtfsStopTimeTableContainer;
import org.mobilitydata.gtfsvalidator.table.GtfsTrip;
import org.mobilitydata.gtfsvalidator.table.GtfsTripTableContainer;
import org.mobilitydata.gtfsvalidator.table.GtfsTripTableDescriptor;

@RunWith(JUnit4.class)
public class TripHeadsignPresenceValidatorTest {

  private static final CsvHeader HEADER_WITH_HEADSIGN =
      new CsvHeader(new String[] {"route_id", "service_id", "trip_id", "trip_headsign"});

  private static final CsvHeader HEADER_WITHOUT_HEADSIGN =
      new CsvHeader(new String[] {"route_id", "service_id", "trip_id"});

  @Test
  public void emptyHeadsignOnFixedRouteTripGeneratesNotice() {
    assertThat(
            generateNotices(
                HEADER_WITH_HEADSIGN,
                ImmutableList.of(createTrip(2, "t1", null)),
                ImmutableList.of(stopAtStop("t1", "stop_a", 1), stopAtStop("t1", "stop_b", 2))))
        .containsExactly(
            new MissingRecommendedFieldNotice(
                GtfsTrip.FILENAME, 2, GtfsTrip.TRIP_HEADSIGN_FIELD_NAME));
  }

  @Test
  public void emptyHeadsignOnTripWithoutStopTimesGeneratesNotice() {
    assertThat(
            generateNotices(
                HEADER_WITH_HEADSIGN, ImmutableList.of(createTrip(2, "t1", null)), List.of()))
        .containsExactly(
            new MissingRecommendedFieldNotice(
                GtfsTrip.FILENAME, 2, GtfsTrip.TRIP_HEADSIGN_FIELD_NAME));
  }

  @Test
  public void populatedHeadsignGeneratesNoNotice() {
    assertThat(
            generateNotices(
                HEADER_WITH_HEADSIGN,
                ImmutableList.of(createTrip(2, "t1", "Downtown")),
                ImmutableList.of(stopAtStop("t1", "stop_a", 1), stopAtStop("t1", "stop_b", 2))))
        .isEmpty();
  }

  @Test
  public void emptyHeadsignOnTripWithLocationIdGeneratesNoNotice() {
    assertThat(
            generateNotices(
                HEADER_WITH_HEADSIGN,
                ImmutableList.of(createTrip(2, "t1", null)),
                ImmutableList.of(
                    new GtfsStopTime.Builder()
                        .setCsvRowNumber(2)
                        .setTripId("t1")
                        .setLocationId("zone_1")
                        .setStopSequence(1)
                        .build())))
        .isEmpty();
  }

  @Test
  public void emptyHeadsignOnTripWithLocationGroupIdGeneratesNoNotice() {
    assertThat(
            generateNotices(
                HEADER_WITH_HEADSIGN,
                ImmutableList.of(createTrip(2, "t1", null)),
                ImmutableList.of(
                    new GtfsStopTime.Builder()
                        .setCsvRowNumber(2)
                        .setTripId("t1")
                        .setLocationGroupId("group_1")
                        .setStopSequence(1)
                        .build())))
        .isEmpty();
  }

  @Test
  public void emptyHeadsignOnTripMixingStopsAndLocationsGeneratesNotice() {
    assertThat(
            generateNotices(
                HEADER_WITH_HEADSIGN,
                ImmutableList.of(createTrip(2, "t1", null)),
                ImmutableList.of(
                    stopAtStop("t1", "stop_a", 1),
                    new GtfsStopTime.Builder()
                        .setCsvRowNumber(3)
                        .setTripId("t1")
                        .setLocationId("zone_1")
                        .setStopSequence(2)
                        .build())))
        .containsExactly(
            new MissingRecommendedFieldNotice(
                GtfsTrip.FILENAME, 2, GtfsTrip.TRIP_HEADSIGN_FIELD_NAME));
  }

  @Test
  public void onlyTheFixedRouteTripIsReported() {
    assertThat(
            generateNotices(
                HEADER_WITH_HEADSIGN,
                ImmutableList.of(createTrip(2, "fixed", null), createTrip(3, "flex", null)),
                ImmutableList.of(
                    stopAtStop("fixed", "stop_a", 1),
                    stopAtStop("fixed", "stop_b", 2),
                    new GtfsStopTime.Builder()
                        .setCsvRowNumber(4)
                        .setTripId("flex")
                        .setLocationId("zone_1")
                        .setStopSequence(1)
                        .build())))
        .containsExactly(
            new MissingRecommendedFieldNotice(
                GtfsTrip.FILENAME, 2, GtfsTrip.TRIP_HEADSIGN_FIELD_NAME));
  }

  @Test
  public void missingHeadsignColumnGeneratesNotice() {
    assertThat(
            generateNotices(
                HEADER_WITHOUT_HEADSIGN,
                ImmutableList.of(createTrip(2, "t1", null)),
                ImmutableList.of(stopAtStop("t1", "stop_a", 1), stopAtStop("t1", "stop_b", 2))))
        .containsExactly(
            new MissingRecommendedFieldNotice(
                GtfsTrip.FILENAME, 2, GtfsTrip.TRIP_HEADSIGN_FIELD_NAME));
  }

  private static List<ValidationNotice> generateNotices(
      CsvHeader tripHeader, List<GtfsTrip> trips, List<GtfsStopTime> stopTimes) {
    NoticeContainer noticeContainer = new NoticeContainer();
    new TripHeadsignPresenceValidator(
            GtfsTripTableContainer.forHeaderAndEntities(
                new GtfsTripTableDescriptor(), tripHeader, trips, noticeContainer),
            GtfsStopTimeTableContainer.forEntities(stopTimes, noticeContainer))
        .validate(noticeContainer);
    return noticeContainer.getValidationNotices();
  }

  private static GtfsTrip createTrip(int csvRowNumber, String tripId, String tripHeadsign) {
    return new GtfsTrip.Builder()
        .setCsvRowNumber(csvRowNumber)
        .setRouteId("r1")
        .setServiceId("s1")
        .setTripId(tripId)
        .setTripHeadsign(tripHeadsign)
        .build();
  }

  private static GtfsStopTime stopAtStop(String tripId, String stopId, int stopSequence) {
    return new GtfsStopTime.Builder()
        .setCsvRowNumber(stopSequence + 1)
        .setTripId(tripId)
        .setStopId(stopId)
        .setStopSequence(stopSequence)
        .build();
  }
}
