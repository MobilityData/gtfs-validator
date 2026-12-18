package org.mobilitydata.gtfsvalidator.table;

import static org.mobilitydata.gtfsvalidator.annotation.TranslationRecordIdType.UNSUPPORTED;

import org.mobilitydata.gtfsvalidator.annotation.CachedField;
import org.mobilitydata.gtfsvalidator.annotation.ConditionallyRequired;
import org.mobilitydata.gtfsvalidator.annotation.FieldType;
import org.mobilitydata.gtfsvalidator.annotation.FieldTypeEnum;
import org.mobilitydata.gtfsvalidator.annotation.ForeignKey;
import org.mobilitydata.gtfsvalidator.annotation.GtfsTable;
import org.mobilitydata.gtfsvalidator.annotation.PrimaryKey;
import org.mobilitydata.gtfsvalidator.annotation.Required;

@GtfsTable("notice_assignments.txt")
@ConditionallyRequired
public interface GtfsNoticeAssignmentSchema extends GtfsEntity {
  @FieldType(FieldTypeEnum.ID)
  @ForeignKey(table = "notices.txt", field = "notice_id")
  @PrimaryKey(translationRecordIdType = UNSUPPORTED)
  @Required
  String noticeId();

  @CachedField
  @PrimaryKey(translationRecordIdType = UNSUPPORTED)
  @Required
  String tableName();

  @FieldType(FieldTypeEnum.ID)
  @PrimaryKey(translationRecordIdType = UNSUPPORTED)
  @Required
  String recordId();
}
