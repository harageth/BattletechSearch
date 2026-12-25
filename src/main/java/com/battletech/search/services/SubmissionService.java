package com.battletech.search.services;

import com.battletech.search.entities.Submission;
import com.battletech.search.model.SubmissionKind;
import com.battletech.search.model.SubmissionStatus;
import com.battletech.search.repositories.SubmissionRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Saves feedback form submissions and lists them for the admin endpoint. */
@Service
public class SubmissionService {
  // the column sizes (V3_30); String.length counts UTF-16 units, never fewer than Postgres' characters
  public static final int QUERY_LENGTH = 500;
  public static final int MESSAGE_LENGTH = 2000;

  public enum Outcome { SAVED, TOO_MANY }

  private final SubmissionRepository repository;
  private final SubmissionLimiter limiter;

  public SubmissionService(SubmissionRepository repository, SubmissionLimiter limiter) {
    this.repository = repository;
    this.limiter = limiter;
  }

  /** Saves a submission that's already been checked (the controller's job), unless the visitor is over the limit. */
  public Outcome submit(SubmissionKind kind, String query, String message, String visitor) {
    if (!limiter.tryAcquire(visitor)) {
      return Outcome.TOO_MANY;
    }
    repository.save(new Submission(kind, query, message, OffsetDateTime.now()));
    return Outcome.SAVED;
  }

  public List<Submission> list(SubmissionStatus status) {
    return repository.findByStatusOrderByCreatedAtAsc(status);
  }

  @Transactional
  public Optional<Submission> setStatus(UUID id, SubmissionStatus status) {
    return repository.findById(id).map(submission -> {
      submission.setStatus(status);
      return repository.save(submission);
    });
  }
}
