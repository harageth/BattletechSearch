package com.battletech.search.admin;

import com.battletech.search.entities.Submission;
import com.battletech.search.model.SubmissionStatus;
import com.battletech.search.services.SubmissionService;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.actuate.endpoint.InvalidEndpointRequestException;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.annotation.Selector;
import org.springframework.boot.actuate.endpoint.annotation.WriteOperation;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The feedback form's submissions, on the management port:
 * GET /actuator/submissions lists the new ones, oldest first (?status=DONE for the others), and
 * POST /actuator/submissions/{id} {"status": "DONE"} marks one read (or "NEW" again).
 */
@Component
@Endpoint(id = "submissions")
public class SubmissionsEndpoint {
  private final SubmissionService submissions;

  public SubmissionsEndpoint(SubmissionService submissions) {
    this.submissions = submissions;
  }

  @ReadOperation
  public List<Submission> list(@Nullable String status) {
    return submissions.list(status == null ? SubmissionStatus.NEW : parse(status));
  }

  @WriteOperation
  public Submission setStatus(@Selector String id, String status) {
    UUID uuid;
    try {
      uuid = UUID.fromString(id);
    } catch (IllegalArgumentException e) {
      throw new InvalidEndpointRequestException("Not a submission id: " + id, "Not a submission id");
    }
    return submissions.setStatus(uuid, parse(status)).orElseThrow(
        () -> new InvalidEndpointRequestException("No submission " + id, "No submission with that id"));
  }

  private static SubmissionStatus parse(String status) {
    return Arrays.stream(SubmissionStatus.values()).filter(value -> value.name().equalsIgnoreCase(status))
        .findFirst().orElseThrow(() -> new InvalidEndpointRequestException("Unknown status: " + status,
            "Unknown status; supported: " + Arrays.toString(SubmissionStatus.values())));
  }
}
