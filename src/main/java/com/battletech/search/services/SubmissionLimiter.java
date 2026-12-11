package com.battletech.search.services;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * How many feedback submissions are taken: a few per visitor an hour, and a cap for everyone together, so a
 * script can't fill the table (user, 2026-12-11: honeypot + rate limit, no outside service). Counted in memory
 * only, so nothing about a visitor is stored, and a restart starts the counts again.
 */
@Component
public class SubmissionLimiter {
  static final int PER_VISITOR = 5;
  static final int IN_ALL = 100;
  static final Duration WINDOW = Duration.ofHours(1);

  // nanoTime-style clock: only differences between readings mean anything
  private final LongSupplier clock;
  private final Deque<Long> all = new ArrayDeque<>();
  private final Map<String, Deque<Long>> byVisitor = new HashMap<>();

  @Autowired
  public SubmissionLimiter() {
    this(System::nanoTime);
  }

  SubmissionLimiter(LongSupplier clock) {
    this.clock = clock;
  }

  /** Counts one submission from this visitor, if both limits still allow it. */
  public synchronized boolean tryAcquire(String visitor) {
    long now = clock.getAsLong();
    dropExpired(all, now);
    Deque<Long> mine = byVisitor.get(visitor);
    if (mine != null) {
      dropExpired(mine, now);
    }
    if (all.size() >= IN_ALL || (mine != null && mine.size() >= PER_VISITOR)) {
      return false;
    }
    // a visitor with a submission in the window holds one of the IN_ALL places, and fewer than IN_ALL are taken
    // here, so IN_ALL entries or more means some have expired: drop those, which keeps the map from growing with every visitor ever seen
    if (byVisitor.size() >= IN_ALL) {
      byVisitor.values().removeIf(times -> {
        dropExpired(times, now);
        return times.isEmpty();
      });
    }
    all.addLast(now);
    byVisitor.computeIfAbsent(visitor, key -> new ArrayDeque<>()).addLast(now);
    return true;
  }

  // for tests: how many visitors are being counted
  synchronized int visitors() {
    return byVisitor.size();
  }

  private static void dropExpired(Deque<Long> times, long now) {
    // a difference, not a comparison of readings, so a clock below zero or wrapping still works
    while (!times.isEmpty() && now - times.peekFirst() >= WINDOW.toNanos()) {
      times.removeFirst();
    }
  }
}
