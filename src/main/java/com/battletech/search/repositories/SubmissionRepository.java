package com.battletech.search.repositories;

import com.battletech.search.entities.Submission;
import com.battletech.search.model.SubmissionStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.CrudRepository;

public interface SubmissionRepository extends CrudRepository<Submission, UUID> {
  // oldest first (index submission_status_created)
  List<Submission> findByStatusOrderByCreatedAtAsc(SubmissionStatus status);
}
