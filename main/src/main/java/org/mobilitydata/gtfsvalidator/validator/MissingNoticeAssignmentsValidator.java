package org.mobilitydata.gtfsvalidator.validator;

import javax.inject.Inject;
import org.mobilitydata.gtfsvalidator.annotation.GtfsValidator;
import org.mobilitydata.gtfsvalidator.notice.MissingRequiredFileNotice;
import org.mobilitydata.gtfsvalidator.notice.NoticeContainer;
import org.mobilitydata.gtfsvalidator.table.GtfsNoticeAssignment;
import org.mobilitydata.gtfsvalidator.table.GtfsNoticeAssignmentTableContainer;
import org.mobilitydata.gtfsvalidator.table.GtfsNoticeTableContainer;

@GtfsValidator
public class MissingNoticeAssignmentsValidator extends FileValidator {
  private final GtfsNoticeTableContainer notices;
  private final GtfsNoticeAssignmentTableContainer assignments;

  @Inject
  MissingNoticeAssignmentsValidator(
      GtfsNoticeTableContainer notices, GtfsNoticeAssignmentTableContainer assignments) {
    this.notices = notices;
    this.assignments = assignments;
  }

  @Override
  public void validate(NoticeContainer noticeContainer) {
    if (notices.entityCount() > 0 && assignments.entityCount() == 0) {
      noticeContainer.addValidationNotice(
          new MissingRequiredFileNotice(GtfsNoticeAssignment.FILENAME));
    }
  }
}
