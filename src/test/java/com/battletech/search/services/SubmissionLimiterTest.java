package com.battletech.search.services;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

/** The feedback form's limits, on a clock the test moves. */
class SubmissionLimiterTest {
  private final AtomicLong now = new AtomicLong(1_000);
  private final SubmissionLimiter limiter = new SubmissionLimiter(now::get);

  @Test
  void aFewPerVisitorAnHour() {
    for (int i = 0; i < SubmissionLimiter.PER_VISITOR; i++) {
      assertThat(limiter.tryAcquire("10.0.0.1")).as("submission %d", i + 1).isTrue();
    }
    assertThat(limiter.tryAcquire("10.0.0.1")).isFalse();
    // someone else still can
    assertThat(limiter.tryAcquire("10.0.0.2")).isTrue();
    // once the first ones are an hour old, the visitor can again
    now.addAndGet(SubmissionLimiter.WINDOW.toNanos() - 1);
    assertThat(limiter.tryAcquire("10.0.0.1")).isFalse();
    now.incrementAndGet();
    assertThat(limiter.tryAcquire("10.0.0.1")).isTrue();
  }

  @Test
  void aCapForEveryoneTogether() {
    for (int i = 0; i < SubmissionLimiter.IN_ALL; i++) {
      assertThat(limiter.tryAcquire("visitor " + i)).isTrue();
    }
    assertThat(limiter.tryAcquire("one more")).isFalse();
    now.addAndGet(SubmissionLimiter.WINDOW.toNanos());
    assertThat(limiter.tryAcquire("one more")).isTrue();
  }

  @Test
  void aRefusedSubmissionIsNotCounted() {
    for (int i = 0; i < SubmissionLimiter.PER_VISITOR; i++) {
      limiter.tryAcquire("10.0.0.1");
    }
    // trying again and again doesn't push the wait back
    for (int i = 0; i < 20; i++) {
      now.addAndGet(SubmissionLimiter.WINDOW.toNanos() / 40);
      assertThat(limiter.tryAcquire("10.0.0.1")).isFalse();
    }
    now.addAndGet(SubmissionLimiter.WINDOW.toNanos() / 2);
    assertThat(limiter.tryAcquire("10.0.0.1")).isTrue();
  }

  @Test
  void aClockBelowZeroStillWorks() {
    // System.nanoTime may be negative
    now.set(Long.MIN_VALUE / 2);
    for (int i = 0; i < SubmissionLimiter.PER_VISITOR; i++) {
      limiter.tryAcquire("10.0.0.1");
    }
    assertThat(limiter.tryAcquire("10.0.0.1")).isFalse();
    now.addAndGet(SubmissionLimiter.WINDOW.toNanos());
    assertThat(limiter.tryAcquire("10.0.0.1")).isTrue();
  }

  @Test
  void forgetsVisitorsWhoseSubmissionsHaveExpired() {
    // many visitors over many hours: the map holds only those with a submission in the last hour
    for (int hour = 0; hour < 5; hour++) {
      for (int i = 0; i < SubmissionLimiter.IN_ALL; i++) {
        assertThat(limiter.tryAcquire("hour " + hour + " visitor " + i)).isTrue();
      }
      now.addAndGet(SubmissionLimiter.WINDOW.toNanos());
    }
    assertThat(limiter.visitors()).isLessThanOrEqualTo(SubmissionLimiter.IN_ALL);
  }
}
