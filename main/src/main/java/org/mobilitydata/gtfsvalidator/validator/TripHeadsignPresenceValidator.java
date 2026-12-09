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

import javax.inject.Inject;
import org.mobilitydata.gtfsvalidator.annotation.GtfsValidator;
import org.mobilitydata.gtfsvalidator.notice.MissingRecommendedFieldNotice;
import org.mobilitydata.gtfsvalidator.notice.NoticeContainer;
import org.mobilitydata.gtfsvalidator.table.GtfsStopTimeTableContainer;
import org.mobilitydata.gtfsvalidator.table.GtfsTrip;
import org.mobilitydata.gtfsvalidator.table.GtfsTripTableContainer;

/**
 * Checks that `trips.trip_headsign` has a value, except for demand-responsive trips.
 *
 * <p>A trip is treated as demand-responsive when one of its stop times uses a GTFS-Flex
 * `location_id` or `location_group_id`. These trips usually have no fixed destination to show to
 * riders, so an empty headsign is expected.
 *
 * <p>Like the other recommended fields, nothing is reported when `trips.txt` has no `trip_headsign`
 * column.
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
    if (!tripTable.hasColumn(GtfsTrip.TRIP_HEADSIGN_FIELD_NAME)) {
      return;
    }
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
    return stopTimeTable.byTripId(trip.tripId()).stream()
        .anyMatch(stopTime -> stopTime.hasLocationId() || stopTime.hasLocationGroupId());
  }
}
