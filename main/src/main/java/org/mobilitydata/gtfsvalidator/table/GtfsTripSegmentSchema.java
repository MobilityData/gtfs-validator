package org.mobilitydata.gtfsvalidator.table;

import org.mobilitydata.gtfsvalidator.annotation.FieldType;
import org.mobilitydata.gtfsvalidator.annotation.FieldTypeEnum;
import org.mobilitydata.gtfsvalidator.annotation.ForeignKey;
import org.mobilitydata.gtfsvalidator.annotation.GtfsTable;
import org.mobilitydata.gtfsvalidator.annotation.NonNegative;
import org.mobilitydata.gtfsvalidator.annotation.PrimaryKey;
import org.mobilitydata.gtfsvalidator.annotation.Required;

@GtfsTable("trip_segments.txt")
public interface GtfsTripSegmentSchema extends GtfsEntity {
  @FieldType(FieldTypeEnum.ID)
  @PrimaryKey
  @Required
  String tripSegmentId();

  @FieldType(FieldTypeEnum.ID)
  @ForeignKey(table = "trips.txt", field = "trip_id")
  @Required
  String tripId();

  @NonNegative
  @Required
  int fromStopSequence();

  @NonNegative
  @Required
  int toStopSequence();
}
