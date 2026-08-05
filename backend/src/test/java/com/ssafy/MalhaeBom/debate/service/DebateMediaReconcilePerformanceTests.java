package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateScheduleIndex;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** 1초·2초·5초 media reconcile 간격의 호출량과 batch 포화 여부를 비교한다. */
@Tag("performance")
class DebateMediaReconcilePerformanceTests {

  private static final long SCHEDULER_DELAY_MILLIS = 1_000L;
  private static final int DEFAULT_TICKS = 60;
  private static final int DEFAULT_BATCH_SIZE = 100;
  private static final int DEFAULT_REPETITIONS = 5;
  private static final String DEFAULT_ROOM_COUNTS = "1,10,100,500";
  private static final String DEFAULT_INTERVALS = "1000,2000,5000";
  private static final String CSV_HEADER =
      "baseline_commit,run,mode,room_count,reconcile_interval_ms,scheduler_delay_ms,"
          + "batch_size,ticks,logical_window_seconds,due_index_queries,find_by_id_calls,"
          + "enforce_policy_calls,ideal_enforce_calls,completion_ratio,"
          + "pending_due_rooms,max_lateness_ms,tick_p50_ms,tick_p95_ms,tick_p99_ms,tick_max_ms";

  @Test
  void comparesOneTwoAndFiveSecondReconcileIntervals() throws IOException {
    HarnessConfig config = HarnessConfig.fromSystemProperties();
    List<Measurement> measurements = new ArrayList<>();

    for (int run = 1; run <= config.repetitions(); run++) {
      for (long intervalMillis : config.intervalsMillis()) {
        for (int roomCount : config.roomCounts()) {
          measurements.add(measure(run, intervalMillis, roomCount, config));
        }
      }
    }

    writeCsv(config, measurements);
  }

  private Measurement measure(
      int run, long intervalMillis, int roomCount, HarnessConfig config) {
    Fixture fixture = Fixture.create(intervalMillis, roomCount, config.batchSize());
    long[] tickDurationsNanos = new long[config.ticks()];
    Instant lastTick = Instant.EPOCH;

    for (int tick = 0; tick < config.ticks(); tick++) {
      lastTick = Instant.ofEpochMilli((tick + 1L) * SCHEDULER_DELAY_MILLIS);
      long startedAt = System.nanoTime();
      fixture.scheduler().reconcileDueRooms(lastTick);
      tickDurationsNanos[tick] = System.nanoTime() - startedAt;
    }

    long idealCalls = fixture.idealCalls(config.ticks(), intervalMillis);
    Counters counters = fixture.counters();
    assertThat(counters.dueIndexQueries()).isEqualTo(config.ticks());
    assertThat(counters.findByIdCalls()).isEqualTo(counters.enforcePolicyCalls());
    assertThat(counters.enforcePolicyCalls())
        .isLessThanOrEqualTo((long) config.ticks() * config.batchSize());
    assertThat(counters.enforcePolicyCalls()).isLessThanOrEqualTo(idealCalls);
    if (roomCount <= config.batchSize()) {
      assertThat(counters.enforcePolicyCalls()).isEqualTo(idealCalls);
    }

    return Measurement.of(
        run,
        intervalMillis,
        roomCount,
        config,
        idealCalls,
        fixture.pendingDueRooms(lastTick.toEpochMilli()),
        fixture.maxLatenessMillis(lastTick.toEpochMilli()),
        counters,
        tickDurationsNanos);
  }

  private void writeCsv(HarnessConfig config, List<Measurement> measurements)
      throws IOException {
    Path output = config.output().toAbsolutePath().normalize();
    if (output.getParent() != null) {
      Files.createDirectories(output.getParent());
    }
    List<String> lines = new ArrayList<>();
    lines.add(CSV_HEADER);
    measurements.stream()
        .map(measurement -> measurement.toCsv(config.baselineCommit()))
        .forEach(lines::add);
    Files.write(output, lines, StandardCharsets.UTF_8);
    System.out.printf(
        Locale.ROOT,
        "Debate media reconcile harness wrote %d rows to %s%n",
        measurements.size(),
        output);
  }

  private record HarnessConfig(
      List<Integer> roomCounts,
      List<Long> intervalsMillis,
      int ticks,
      int batchSize,
      int repetitions,
      String baselineCommit,
      Path output) {

    private static HarnessConfig fromSystemProperties() {
      return new HarnessConfig(
          positiveInts(
              System.getProperty(
                  "debate.media-reconcile.perf.room-counts", DEFAULT_ROOM_COUNTS)),
          positiveLongs(
              System.getProperty(
                  "debate.media-reconcile.perf.intervals-ms", DEFAULT_INTERVALS)),
          positiveIntProperty("debate.media-reconcile.perf.ticks", DEFAULT_TICKS),
          positiveIntProperty("debate.media-reconcile.perf.batch-size", DEFAULT_BATCH_SIZE),
          positiveIntProperty(
              "debate.media-reconcile.perf.repetitions", DEFAULT_REPETITIONS),
          System.getProperty("debate.media-reconcile.perf.baseline-commit", "UNSPECIFIED"),
          Path.of(
              System.getProperty(
                  "debate.media-reconcile.perf.output",
                  "build/reports/performance/debate-scheduler/"
                      + "media-reconcile-counting-harness.csv")));
    }

    private static List<Integer> positiveInts(String value) {
      List<Integer> parsed =
          Arrays.stream(value.split(","))
              .map(String::trim)
              .filter(token -> !token.isEmpty())
              .map(Integer::parseInt)
              .distinct()
              .toList();
      if (parsed.isEmpty() || parsed.stream().anyMatch(number -> number <= 0)) {
        throw new IllegalArgumentException("Room counts must contain positive integers.");
      }
      return parsed;
    }

    private static List<Long> positiveLongs(String value) {
      List<Long> parsed =
          Arrays.stream(value.split(","))
              .map(String::trim)
              .filter(token -> !token.isEmpty())
              .map(Long::parseLong)
              .distinct()
              .toList();
      if (parsed.isEmpty() || parsed.stream().anyMatch(number -> number <= 0)) {
        throw new IllegalArgumentException("Intervals must contain positive milliseconds.");
      }
      return parsed;
    }

    private static int positiveIntProperty(String name, int defaultValue) {
      int value = Integer.parseInt(System.getProperty(name, Integer.toString(defaultValue)));
      if (value <= 0) {
        throw new IllegalArgumentException(name + " must be greater than zero.");
      }
      return value;
    }
  }

  private record Measurement(
      int run,
      long intervalMillis,
      int roomCount,
      int batchSize,
      int ticks,
      long idealCalls,
      long pendingDueRooms,
      long maxLatenessMillis,
      Counters counters,
      double tickP50Millis,
      double tickP95Millis,
      double tickP99Millis,
      double tickMaxMillis) {

    private static Measurement of(
        int run,
        long intervalMillis,
        int roomCount,
        HarnessConfig config,
        long idealCalls,
        long pendingDueRooms,
        long maxLatenessMillis,
        Counters counters,
        long[] tickDurationsNanos) {
      long[] sorted = tickDurationsNanos.clone();
      Arrays.sort(sorted);
      return new Measurement(
          run,
          intervalMillis,
          roomCount,
          config.batchSize(),
          config.ticks(),
          idealCalls,
          pendingDueRooms,
          maxLatenessMillis,
          counters,
          millis(percentile(sorted, 0.50)),
          millis(percentile(sorted, 0.95)),
          millis(percentile(sorted, 0.99)),
          millis(sorted[sorted.length - 1]));
    }

    private String toCsv(String baselineCommit) {
      double logicalWindowSeconds =
          ticks * SCHEDULER_DELAY_MILLIS / 1_000.0;
      double completionRatio =
          idealCalls == 0 ? 1.0 : counters.enforcePolicyCalls() / (double) idealCalls;
      return String.join(
          ",",
          baselineCommit,
          Integer.toString(run),
          "media-reconcile-after",
          Integer.toString(roomCount),
          Long.toString(intervalMillis),
          Long.toString(SCHEDULER_DELAY_MILLIS),
          Integer.toString(batchSize),
          Integer.toString(ticks),
          format(logicalWindowSeconds),
          Long.toString(counters.dueIndexQueries()),
          Long.toString(counters.findByIdCalls()),
          Long.toString(counters.enforcePolicyCalls()),
          Long.toString(idealCalls),
          format(completionRatio),
          Long.toString(pendingDueRooms),
          Long.toString(maxLatenessMillis),
          format(tickP50Millis),
          format(tickP95Millis),
          format(tickP99Millis),
          format(tickMaxMillis));
    }

    private static long percentile(long[] sortedValues, double percentile) {
      int index =
          Math.max(
              0,
              Math.min(
                  sortedValues.length - 1,
                  (int) Math.ceil(percentile * sortedValues.length) - 1));
      return sortedValues[index];
    }

    private static double millis(long nanos) {
      return nanos / 1_000_000.0;
    }

    private static String format(double value) {
      return String.format(Locale.ROOT, "%.3f", value);
    }
  }

  private record Counters(
      AtomicLong dueIndexQuery,
      AtomicLong findById,
      AtomicLong enforcePolicy,
      AtomicLong selectedMaxLatenessMillis) {

    private static Counters create() {
      return new Counters(new AtomicLong(), new AtomicLong(), new AtomicLong(), new AtomicLong());
    }

    private long dueIndexQueries() {
      return dueIndexQuery.get();
    }

    private long findByIdCalls() {
      return findById.get();
    }

    private long enforcePolicyCalls() {
      return enforcePolicy.get();
    }
  }

  private record Fixture(
      DebateMediaReconcileScheduler scheduler,
      Map<Long, Long> dueAtByRoom,
      Map<Long, Long> initialDueAtByRoom,
      Counters counters) {

    private static Fixture create(long intervalMillis, int roomCount, int batchSize) {
      DebateRoomSessionRepository sessionRepository = mock(DebateRoomSessionRepository.class);
      DebateScheduleIndex scheduleIndex = mock(DebateScheduleIndex.class);
      DebateControlExecutor controlExecutor = mock(DebateControlExecutor.class);
      DebateMediaReconcileProperties properties =
          new DebateMediaReconcileProperties(intervalMillis, batchSize);
      Clock clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);
      DebateMediaReconcileSynchronizer synchronizer =
          new DebateMediaReconcileSynchronizer(scheduleIndex, properties, clock);
      Map<Long, DebateRoomSession> sessions = new LinkedHashMap<>();
      Map<Long, Long> dueAtByRoom = new LinkedHashMap<>();
      Counters counters = Counters.create();

      for (long roomId = 1; roomId <= roomCount; roomId++) {
        sessions.put(
            roomId,
            DebateRoomSession.builder()
                .debateRoomId(roomId)
                .status(DebateRoomSession.STATUS_IN_PROGRESS)
                .build());
        dueAtByRoom.put(roomId, synchronizer.staggerDelayMillis(roomId));
      }

      when(scheduleIndex.findDueMediaReconciles(anyLong(), eq(batchSize)))
          .thenAnswer(
              invocation -> {
                long nowEpochMillis = invocation.getArgument(0, Long.class);
                counters.dueIndexQuery().incrementAndGet();
                List<Map.Entry<Long, Long>> dueEntries =
                    dueAtByRoom.entrySet().stream()
                        .filter(entry -> entry.getValue() <= nowEpochMillis)
                        .sorted(
                            Comparator.<Map.Entry<Long, Long>, Long>comparing(Map.Entry::getValue)
                                .thenComparing(Map.Entry::getKey))
                        .limit(batchSize)
                        .toList();
                for (Map.Entry<Long, Long> entry : dueEntries) {
                  counters.selectedMaxLatenessMillis().accumulateAndGet(
                      nowEpochMillis - entry.getValue(), Math::max);
                }
                return dueEntries.stream().map(Map.Entry::getKey).toList();
              });
      doAnswer(
              invocation -> {
                dueAtByRoom.put(
                    invocation.getArgument(0, Long.class),
                    invocation.getArgument(1, Long.class));
                return null;
              })
          .when(scheduleIndex)
          .scheduleMediaReconcile(anyLong(), anyLong());
      when(sessionRepository.findById(anyLong()))
          .thenAnswer(
              invocation -> {
                counters.findById().incrementAndGet();
                return Optional.ofNullable(sessions.get(invocation.getArgument(0, Long.class)));
              });
      when(controlExecutor.enforceCurrentPolicy(any()))
          .thenAnswer(
              invocation -> {
                counters.enforcePolicy().incrementAndGet();
                return true;
              });

      DebateMediaReconcileScheduler scheduler =
          new DebateMediaReconcileScheduler(
              sessionRepository,
              scheduleIndex,
              synchronizer,
              controlExecutor,
              new DebateRoomLockRegistry(),
              properties,
              clock);
      return new Fixture(
          scheduler,
          dueAtByRoom,
          Map.copyOf(dueAtByRoom),
          counters);
    }

    private long idealCalls(int ticks, long intervalMillis) {
      long calls = 0L;
      for (long initialDueAt : initialDueAtByRoom.values()) {
        long dueAt = initialDueAt;
        for (int tick = 0; tick < ticks; tick++) {
          long now = (tick + 1L) * SCHEDULER_DELAY_MILLIS;
          if (dueAt <= now) {
            calls++;
            dueAt = now + intervalMillis;
          }
        }
      }
      return calls;
    }

    private long pendingDueRooms(long nowEpochMillis) {
      return dueAtByRoom.values().stream().filter(dueAt -> dueAt <= nowEpochMillis).count();
    }

    private long maxLatenessMillis(long nowEpochMillis) {
      long pendingMax =
          dueAtByRoom.values().stream()
              .filter(dueAt -> dueAt <= nowEpochMillis)
              .mapToLong(dueAt -> nowEpochMillis - dueAt)
              .max()
              .orElse(0L);
      return Math.max(counters.selectedMaxLatenessMillis().get(), pendingMax);
    }
  }
}
