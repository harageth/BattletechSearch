package com.battletech.search.entities;

import com.battletech.search.model.SubmissionKind;
import com.battletech.search.model.SubmissionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A report from the feedback form (V3_30). Nothing about the visitor is stored. */
@Entity
@Data
@NoArgsConstructor
public class Submission {
  @Id
  @GeneratedValue
  UUID id;
  @Enumerated(EnumType.STRING)
  SubmissionKind kind;
  // the search, as typed; null if none was given
  String query;
  String message;
  @Enumerated(EnumType.STRING)
  SubmissionStatus status = SubmissionStatus.NEW;
  @Column(name = "created_at")
  OffsetDateTime createdAt;

  public Submission(SubmissionKind kind, String query, String message, OffsetDateTime createdAt) {
    this.kind = kind;
    this.query = query;
    this.message = message;
    this.createdAt = createdAt;
  }
}
