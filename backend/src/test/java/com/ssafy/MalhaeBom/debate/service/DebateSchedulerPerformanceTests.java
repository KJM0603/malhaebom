package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateScheduleIndex;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.recording.RecorderProperties;
import com.ssafy.MalhaeBom.recording.RecorderTransitionDispatcher;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

/**
 * Counts the current due-room scheduler path without Redis, LiveKit, or fixed-delay sleeps.
 *
 * <p>The wall-clock percentiles are useful only for Before/After comparisons on the same machine.
 * Redis command, container resource, and real LiveKit measurements are collected separately.
 */
@Tag("performance")
class DebateSchedulerPerformanceTests {

  private static final long LOGICAL_SCHEDULER_DELAY_MILLIS = 500L;
  private static final int PARTICIPANTS_PER_ROOM = 4;
  private static final String DEFAULT_ROOM_COUNTS = "1,10,100,500";
  private static final String DEFAULT_SCENARIOS =
      "WAITING,IN_PROGRESS_NOT_EXPIRED,EXPIRED_PREPARING_BURST";
  private static final int DEFAULT_TICKS = 120;
  private static final int DEFAULT_WARMUP_TICKS = 10;
  private static final int DEFAULT_REPETITIONS = 5;
  private static final String CSV_HEADER =
      "baseline_commit,run,mode,scenario,room_count,participants_per_room,"
          + "scheduler_delay_ms,ticks,logical_window_seconds,warmup_ticks,"
          + "find_all_calls,find_due_stage_calls,find_by_id_calls,enforce_current_policy_calls,"
          + "media_apply_calls,actual_transitions,tick_p50_ms,tick_p95_ms,"
          + "tick_p99_ms,tick_max_ms";

  @Test
  void recordsCurrentSchedulerCallCountsAndTickDurations() throws IOException {
    HarnessConfig config = HarnessConfig.fromSystemProperties();
    List<Measurement> measurements = new ArrayList<>();

    for (int run = 1; run <= config.repetitions(); run++) {
      for (Scenario scenario : config.scenarios()) {
        for (int roomCount : config.roomCounts()) {
          warmUp(scenario, roomCount, config.warmupTicks());
          measurements.add(
              measure(run, scenario, roomCount, config.ticks(), config.warmupTicks()));
        }
      }
    }

    writeCsv(config, measurements);
  }

  private void warmUp(Scenario scenario, int roomCount, int warmupTicks) {
    if (warmupTicks == 0) {
      return;
    }
    Fixture fixture = Fixture.create(scenario, roomCount);
    for (int tick = 0; tick < warmupTicks; tick++) {
      fixture.service().advanceExpiredStages();
    }
  }

  private Measurement measure(
      int run, Scenario scenario, int roomCount, int ticks, int warmupTicks) {
    Fixture fixture = Fixture.create(scenario, roomCount);
    long[] tickDurationsNanos = new long[ticks];

    for (int tick = 0; tick < ticks; tick++) {
      long startedAt = System.nanoTime();
      fixture.service().advanceExpiredStages();
      tickDurationsNanos[tick] = System.nanoTime() - startedAt;
    }

    Counters counters = fixture.counters();
    assertExpectedCounts(scenario, roomCount, ticks, counters);
    return Measurement.of(
        run, scenario, roomCount, ticks, warmupTicks, counters, tickDurationsNanos);
  }

  private void assertExpectedCounts(
      Scenario scenario, int roomCount, int ticks, Counters counters) {
    assertThat(counters.findAllCalls()).isZero();
    assertThat(counters.findDueStageCalls()).isEqualTo(ticks);
    assertThat(counters.enforceCurrentPolicyCalls()).isZero();

    if (scenario == Scenario.EXPIRED_PREPARING_BURST) {
      long transitions = Math.min(
          roomCount,
          (long) DebateStageTransitionService.DEFAULT_EXPIRED_STAGE_BATCH_SIZE * ticks);
      assertThat(counters.findByIdCalls()).isEqualTo(transitions);
      assertThat(counters.mediaApplyCalls()).isEqualTo(transitions);
      assertThat(counters.actualTransitions()).isEqualTo(transitions);
      return;
    }

    assertThat(counters.findByIdCalls()).isZero();
    assertThat(counters.mediaApplyCalls()).isZero();
    assertThat(counters.actualTransitions()).isZero();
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
        "Debate scheduler counting harness wrote %d rows to %s%n",
        measurements.size(),
        output);
  }

  private enum Scenario {
    WAITING,
    IN_PROGRESS_NOT_EXPIRED,
    EXPIRED_PREPARING_BURST
  }

  private record HarnessConfig(
      List<Integer> roomCounts,
      List<Scenario> scenarios,
      int ticks,
      int warmupTicks,
      int repetitions,
      String baselineCommit,
      Path output) {

    private static HarnessConfig fromSystemProperties() {
      List<Integer> roomCounts = parsePositiveIntegers(
          System.getProperty("debate.scheduler.perf.room-counts", DEFAULT_ROOM_COUNTS));
      List<Scenario> scenarios = Arrays.stream(
              System.getProperty("debate.scheduler.perf.scenarios", DEFAULT_SCENARIOS).split(","))
          .map(String::trim)
          .filter(value -> !value.isEmpty())
          .map(value -> Scenario.valueOf(value.toUpperCase(Locale.ROOT)))
          .distinct()
          .toList();
      int ticks = positiveIntProperty("debate.scheduler.perf.ticks", DEFAULT_TICKS);
      int warmupTicks = nonNegativeIntProperty(
          "debate.scheduler.perf.warmup-ticks", DEFAULT_WARMUP_TICKS);
      int repetitions = positiveIntProperty(
          "debate.scheduler.perf.repetitions", DEFAULT_REPETITIONS);
      String baselineCommit = System.getProperty(
          "debate.scheduler.perf.baseline-commit", "UNSPECIFIED");
      Path output = Path.of(System.getProperty(
          "debate.scheduler.perf.output",
          "build/reports/performance/debate-scheduler/current-counting-harness.csv"));

      if (scenarios.isEmpty()) {
        throw new IllegalArgumentException("At least one performance scenario is required.");
      }
      return new HarnessConfig(
          roomCounts, scenarios, ticks, warmupTicks, repetitions, baselineCommit, output);
    }

    private static List<Integer> parsePositiveIntegers(String value) {
      List<Integer> parsed = Arrays.stream(value.split(","))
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

    private static int positiveIntProperty(String name, int defaultValue) {
      int value = Integer.parseInt(System.getProperty(name, Integer.toString(defaultValue)));
      if (value <= 0) {
        throw new IllegalArgumentException(name + " must be greater than zero.");
      }
      return value;
    }

    private static int nonNegativeIntProperty(String name, int defaultValue) {
      int value = Integer.parseInt(System.getProperty(name, Integer.toString(defaultValue)));
      if (value < 0) {
        throw new IllegalArgumentException(name + " must not be negative.");
      }
      return value;
    }
  }

  private record Measurement(
      int run,
      Scenario scenario,
      int roomCount,
      int ticks,
      int warmupTicks,
      Counters counters,
      double tickP50Millis,
      double tickP95Millis,
      double tickP99Millis,
      double tickMaxMillis) {

    private static Measurement of(
        int run,
        Scenario scenario,
        int roomCount,
        int ticks,
        int warmupTicks,
        Counters counters,
        long[] tickDurationsNanos) {
      long[] sorted = tickDurationsNanos.clone();
      Arrays.sort(sorted);
      return new Measurement(
          run,
          scenario,
          roomCount,
          ticks,
          warmupTicks,
          counters,
          nanosToMillis(percentile(sorted, 0.50)),
          nanosToMillis(percentile(sorted, 0.95)),
          nanosToMillis(percentile(sorted, 0.99)),
          nanosToMillis(sorted[sorted.length - 1]));
    }

    private String toCsv(String baselineCommit) {
      double logicalWindowSeconds =
          ticks * LOGICAL_SCHEDULER_DELAY_MILLIS
              / (double) Duration.ofSeconds(1).toMillis();
      return String.join(",",
          baselineCommit,
          Integer.toString(run),
          "direct-invocation-counting",
          scenario.name(),
          Integer.toString(roomCount),
          Integer.toString(PARTICIPANTS_PER_ROOM),
          Long.toString(LOGICAL_SCHEDULER_DELAY_MILLIS),
          Integer.toString(ticks),
          format(logicalWindowSeconds),
          Integer.toString(warmupTicks),
          Long.toString(counters.findAllCalls()),
          Long.toString(counters.findDueStageCalls()),
          Long.toString(counters.findByIdCalls()),
          Long.toString(counters.enforceCurrentPolicyCalls()),
          Long.toString(counters.mediaApplyCalls()),
          Long.toString(counters.actualTransitions()),
          format(tickP50Millis),
          format(tickP95Millis),
          format(tickP99Millis),
          format(tickMaxMillis));
    }

    private static long percentile(long[] sortedValues, double percentile) {
      int index = Math.max(
          0,
          Math.min(
              sortedValues.length - 1,
              (int) Math.ceil(percentile * sortedValues.length) - 1));
      return sortedValues[index];
    }

    private static double nanosToMillis(long nanos) {
      return nanos / 1_000_000.0;
    }

    private static String format(double value) {
      return String.format(Locale.ROOT, "%.3f", value);
    }
  }

  private record Counters(
      AtomicLong findAll,
      AtomicLong findDueStage,
      AtomicLong findById,
      AtomicLong enforceCurrentPolicy,
      AtomicLong mediaApply,
      AtomicLong transitions) {

    private static Counters create() {
      return new Counters(
          new AtomicLong(),
          new AtomicLong(),
          new AtomicLong(),
          new AtomicLong(),
          new AtomicLong(),
          new AtomicLong());
    }

    private long findAllCalls() {
      return findAll.get();
    }

    private long findByIdCalls() {
      return findById.get();
    }

    private long findDueStageCalls() {
      return findDueStage.get();
    }

    private long enforceCurrentPolicyCalls() {
      return enforceCurrentPolicy.get();
    }

    private long mediaApplyCalls() {
      return mediaApply.get();
    }

    private long actualTransitions() {
      return transitions.get();
    }
  }

  private record Fixture(DebateStageTransitionService service, Counters counters) {

    private static Fixture create(Scenario scenario, int roomCount) {
      Counters counters = Counters.create();
      Map<Long, DebateRoomSession> sessions = new LinkedHashMap<>();
      for (long roomId = 1; roomId <= roomCount; roomId++) {
        sessions.put(roomId, session(roomId, scenario));
      }

      CurrentUserIdProvider currentUserIdProvider = mock(CurrentUserIdProvider.class);
      DebateRoomRepository roomRepository = mock(DebateRoomRepository.class);
      DebateRoomSessionRepository sessionRepository = mock(DebateRoomSessionRepository.class);
      DebateScheduleIndex scheduleIndex = mock(DebateScheduleIndex.class);
      DebateTranscriptRepository transcriptRepository = mock(DebateTranscriptRepository.class);
      DebateRoomStatePublisher statePublisher = mock(DebateRoomStatePublisher.class);
      DebateControlExecutor controlExecutor = mock(DebateControlExecutor.class);
      DebateRoomAccessService roomAccessService = mock(DebateRoomAccessService.class);
      RecorderTransitionDispatcher recorderDispatcher = mock(RecorderTransitionDispatcher.class);
      PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
      TransactionStatus transactionStatus = mock(TransactionStatus.class);

      when(sessionRepository.findAll()).thenAnswer(invocation -> {
        counters.findAll().incrementAndGet();
        return sessions.values();
      });
      when(scheduleIndex.findDueStages(anyLong(), anyInt())).thenAnswer(invocation -> {
        counters.findDueStage().incrementAndGet();
        long now = invocation.getArgument(0, Long.class);
        int limit = invocation.getArgument(1, Integer.class);
        return sessions.values().stream()
            .filter(session -> !session.isPaused())
            .filter(session -> DebateRoomSession.STATUS_PREPARING.equals(session.getStatus())
                || DebateRoomSession.STATUS_IN_PROGRESS.equals(session.getStatus()))
            .filter(session -> session.getStageEndsAtEpochMillis() != null)
            .filter(session -> session.getStageEndsAtEpochMillis() <= now)
            .limit(limit)
            .map(DebateRoomSession::getDebateRoomId)
            .toList();
      });
      when(sessionRepository.findById(anyLong())).thenAnswer(invocation -> {
        counters.findById().incrementAndGet();
        return Optional.ofNullable(sessions.get(invocation.getArgument(0, Long.class)));
      });
      when(sessionRepository.save(any(DebateRoomSession.class))).thenAnswer(invocation -> {
        counters.transitions().incrementAndGet();
        return invocation.getArgument(0, DebateRoomSession.class);
      });
      doAnswer(invocation -> {
        counters.enforceCurrentPolicy().incrementAndGet();
        return true;
      }).when(controlExecutor).enforceCurrentPolicy(any(DebateRoomSession.class));
      when(controlExecutor.apply(any(), any())).thenAnswer(invocation -> {
        counters.mediaApply().incrementAndGet();
        return true;
      });
      when(controlExecutor.compensate(any(), any())).thenReturn(true);
      when(transcriptRepository.findAllByDebateRoomIdAndStageOrderAndUserIdIn(
          anyLong(), anyInt(), any()))
          .thenReturn(List.of());
      when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
      when(recorderDispatcher.dispatch(anyLong(), any(), anyLong(), any(), any(), anyBoolean()))
          .thenReturn(true);

      DebateStageTransitionService service = new DebateStageTransitionService(
          currentUserIdProvider,
          roomRepository,
          sessionRepository,
          scheduleIndex,
          mock(DebateStageDeadlineSynchronizer.class),
          mock(DebateMediaReconcileSynchronizer.class),
          transcriptRepository,
          new DebateStateMachine(),
          statePublisher,
          controlExecutor,
          new DebateRoomLockRegistry(),
          roomAccessService,
          transactionManager,
          recorderDispatcher,
          recorderProperties());
      return new Fixture(service, counters);
    }

    private static RecorderProperties recorderProperties() {
      return new RecorderProperties(
          "http://ai",
          "be-ai",
          "ai-be",
          2_000,
          10_000,
          2,
          500,
          1_000,
          1,
          300,
          250);
    }

    private static DebateRoomSession session(long roomId, Scenario scenario) {
      long firstUserId = roomId * 10;
      List<DebateRoomSession.Member> members = new ArrayList<>();
      for (long offset = 1; offset <= PARTICIPANTS_PER_ROOM; offset++) {
        members.add(DebateRoomSession.Member.builder()
            .userId(firstUserId + offset)
            .userName("perf-user-" + roomId + "-" + offset)
            .role(DebateRoomSession.ROLE_PARTICIPANT)
            .team(offset % 2 == 0 ? DebateRoomSession.SIDE_CON : DebateRoomSession.SIDE_PRO)
            .ready(true)
            .build());
      }

      List<DebateRoomSession.Step> steps = List.of(
          DebateRoomSession.Step.builder()
              .order(1)
              .side(DebateRoomSession.SIDE_PRO)
              .label("찬성 입론")
              .seconds(60)
              .build(),
          DebateRoomSession.Step.builder()
              .order(2)
              .side(DebateRoomSession.SIDE_CON)
              .label("반대 입론")
              .seconds(60)
              .build());
      List<DebateRoomSession.RoleAssignment> roleAssignments = List.of(
          DebateRoomSession.RoleAssignment.builder()
              .stepOrder(1)
              .side(DebateRoomSession.SIDE_PRO)
              .roleLabel("찬성 입론")
              .userId(firstUserId + 1)
              .build(),
          DebateRoomSession.RoleAssignment.builder()
              .stepOrder(2)
              .side(DebateRoomSession.SIDE_CON)
              .roleLabel("반대 입론")
              .userId(firstUserId + 2)
              .build());

      DebateRoomSession.DebateRoomSessionBuilder builder = DebateRoomSession.builder()
          .debateRoomId(roomId)
          .hostUserId(firstUserId + 1)
          .participantCount(PARTICIPANTS_PER_ROOM)
          .prepBetweenEnabled(false)
          .prepFinalEnabled(false)
          .status(scenario == Scenario.WAITING
              ? DebateRoomSession.STATUS_WAITING
              : scenario == Scenario.EXPIRED_PREPARING_BURST
                  ? DebateRoomSession.STATUS_PREPARING
                  : DebateRoomSession.STATUS_IN_PROGRESS)
          .steps(steps)
          .roleAssignments(roleAssignments)
          .members(members);

      if (scenario != Scenario.WAITING) {
        builder
            .currentStageOrder(1)
            .currentSpeakerIds(List.of(firstUserId + 1))
            .remainingStageTimeSeconds(60)
            .stageElapsedSeconds(0)
            .stageEndsAtEpochMillis(
                scenario == Scenario.EXPIRED_PREPARING_BURST
                    ? 0L
                    : System.currentTimeMillis() + Duration.ofHours(1).toMillis());
      }
      return builder.build();
    }
  }
}
