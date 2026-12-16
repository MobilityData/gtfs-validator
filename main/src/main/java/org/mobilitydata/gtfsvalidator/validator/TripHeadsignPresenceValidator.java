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

import java.util.List;
import javax.inject.Inject;
import org.mobilitydata.gtfsvalidator.annotation.GtfsValidator;
import org.mobilitydata.gtfsvalidator.notice.MissingRecommendedFieldNotice;
import org.mobilitydata.gtfsvalidator.notice.NoticeContainer;
import org.mobilitydata.gtfsvalidator.table.GtfsStopTime;
import org.mobilitydata.gtfsvalidator.table.GtfsStopTimeTableContainer;
import org.mobilitydata.gtfsvalidator.table.GtfsTrip;
import org.mobilitydata.gtfsvalidator.table.GtfsTripTableContainer;

/**
 * Checks that `trips.trip_headsign` has a value, except for demand-responsive trips.
 *
 * <p>A trip is treated as demand-responsive when all of its stop times use a GTFS-Flex
 * `location_id` or `location_group_id`. These trips usually have no fixed destination to show to
 * riders, so an empty headsign is expected. A trip that mixes fixed stops with flex zones still
 * has a destination to show, so it is not exempt.
 *
 * <p>Generated notice: {@link MissingRecommendedFieldNotice}.
 */
@GtfsValidator
public class TripHeadsignPresenceValidator extends FileValidator {
  private final GtfsTripTableContainer tripTable;
  private final GtfsStopTimeTableContainer stopTimeTable;

  @Inject
  TripHeadsignPresenceValidator(
      GtfsTripTableContainer tripTable, GtfsStopTimeTableContainer stopTimeTable) {
    this.tripTable = tripTable;
    this.stopTimeTable = stopTimeTable;
  }

  @Override
  public void validate(NoticeContainer noticeContainer) {
    for (GtfsTrip trip : tripTable.getEntities()) {
      if (trip.hasTripHeadsign() || isDemandResponsive(trip)) {
        continue;
      }
      noticeContainer.addValidationNotice(
          new MissingRecommendedFieldNotice(
              GtfsTrip.FILENAME, trip.csvRowNumber(), GtfsTrip.TRIP_HEADSIGN_FIELD_NAME));
    }
  }

  private boolean isDemandResponsive(GtfsTrip trip) {
    List<GtfsStopTime> stopTimes = stopTimeTable.byTripId(trip.tripId());
    return !stopTimes.isEmpty()
        && stopTimes.stream()
            .allMatch(stopTime -> stopTime.hasLocationId() || stopTime.hasLocationGroupId());
  }
}
