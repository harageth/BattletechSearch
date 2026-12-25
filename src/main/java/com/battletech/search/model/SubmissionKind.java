package com.battletech.search.model;

import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;

/** What a feedback form submission is about; the label is what the form shows. */
@Getter
public enum SubmissionKind {
  WRONG_RESULTS("The results are wrong"),
  NEW_SEARCH("I want to search for something the site doesn't understand"),
  OTHER("Something else");

  private final String label;

  SubmissionKind(String label) {
    this.label = label;
  }

  /** The kind with this name, ignoring case; empty for anything else (a link or form may carry any text). */
  public static Optional<SubmissionKind> fromName(String name) {
    return Arrays.stream(values()).filter(kind -> kind.name().equalsIgnoreCase(name)).findFirst();
  }
}
