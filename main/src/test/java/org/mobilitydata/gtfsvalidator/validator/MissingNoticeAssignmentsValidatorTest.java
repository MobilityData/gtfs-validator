package org.mobilitydata.gtfsvalidator.validator;

import static com.google.common.truth.Truth.assertThat;

import java.util.List;
import org.junit.Test;
import org.mobilitydata.gtfsvalidator.notice.MissingRequiredFileNotice;
import org.mobilitydata.gtfsvalidator.notice.NoticeContainer;
import org.mobilitydata.gtfsvalidator.notice.ValidationNotice;
import org.mobilitydata.gtfsvalidator.table.GtfsNoticeAssignmentTableContainer;
import org.mobilitydata.gtfsvalidator.table.GtfsNoticeAssignmentTableDescriptor;
import org.mobilitydata.gtfsvalidator.table.GtfsNoticeTableContainer;
import org.mobilitydata.gtfsvalidator.table.GtfsNoticeTableDescriptor;
import org.mobilitydata.gtfsvalidator.table.TableStatus;
import org.mobilitydata.gtfsvalidator.testing.LoadingHelper;

public class MissingNoticeAssignmentsValidatorTest {
  private final LoadingHelper helper = new LoadingHelper();
  private final GtfsNoticeAssignmentTableContainer missingAssignments =
      GtfsNoticeAssignmentTableContainer.forStatus(TableStatus.MISSING_FILE);

  private static List<ValidationNotice> generateNotices(
      GtfsNoticeTableContainer notices, GtfsNoticeAssignmentTableContainer assignments) {
    NoticeContainer noticeContainer = new NoticeContainer();
    new MissingNoticeAssignmentsValidator(notices, assignments).validate(noticeContainer);
    return noticeContainer.getValidationNotices();
  }

  private GtfsNoticeTableContainer notices() throws ValidatorLoaderException {
    return helper.load(
        new GtfsNoticeTableDescriptor(), "notice_id,display_text", "n1,Dining car available");
  }

  @Test
  public void missingAssignmentsWithNotices() throws ValidatorLoaderException {
    assertThat(generateNotices(notices(), missingAssignments))
        .containsExactly(new MissingRequiredFileNotice("notice_assignments.txt"));
  }

  @Test
  public void assignmentsWithOnlyHeaders() throws ValidatorLoaderException {
    GtfsNoticeAssignmentTableContainer assignments =
        helper.load(new GtfsNoticeAssignmentTableDescriptor(), "notice_id,table_name,record_id");
    assertThat(generateNotices(notices(), assignments))
        .containsExactly(new MissingRequiredFileNotice("notice_assignments.txt"));
  }

  @Test
  public void oneNoticeCanApplyToSeveralRecords() throws ValidatorLoaderException {
    GtfsNoticeAssignmentTableContainer assignments =
        helper.load(
            new GtfsNoticeAssignmentTableDescriptor(),
            "notice_id,table_name,record_id",
            "n1,routes,1",
            "n1,trips,1",
            "n1,trips,2");
    assertThat(helper.getValidationNotices()).isEmpty();
    assertThat(generateNotices(notices(), assignments)).isEmpty();
  }

  @Test
  public void noNoticeRows() throws ValidatorLoaderException {
    GtfsNoticeTableContainer notices =
        helper.load(new GtfsNoticeTableDescriptor(), "notice_id,display_text");
    assertThat(generateNotices(notices, missingAssignments)).isEmpty();
  }

  @Test
  public void bothFilesMissing() {
    assertThat(
            generateNotices(
                GtfsNoticeTableContainer.forStatus(TableStatus.MISSING_FILE), missingAssignments))
        .isEmpty();
  }
}
