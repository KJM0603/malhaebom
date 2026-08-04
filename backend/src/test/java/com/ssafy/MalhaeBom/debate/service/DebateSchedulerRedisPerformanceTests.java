package com.ssafy.MalhaeBom.debate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.auth.CurrentUserIdProvider;
import com.ssafy.MalhaeBom.config.RedisRepositoryConfig;
import com.ssafy.MalhaeBom.debate.domain.DebateRoomSession;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.debate.repository.DebateScheduleIndex;
import com.ssafy.MalhaeBom.debate.repository.DebateTranscriptRepository;
import com.ssafy.MalhaeBom.debate.repository.RedisDebateScheduleIndex;
import com.ssafy.MalhaeBom.recording.RecorderProperties;
import com.ssafy.MalhaeBom.recording.RecorderTransitionDispatcher;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import jdk.jfr.Configuration;
import jdk.jfr.Recording;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

/** Measures the due-room scheduler path against an explicitly configured isolated Redis. */
@Tag("redis-performance")
@org.springframework.boot.test.context.SpringBootTest(
    classes = DebateSchedulerRedisPerformanceTests.RedisPerformanceApplication.class,
    webEnvironment = org.springframework.boot.test.context.SpringBootTest.WebEnvironment.NONE)
class DebateSchedulerRedisPerformanceTests {

  private static final int PARTICIPANTS_PER_ROOM = 4;
  private static final long LOGICAL_SCHEDULER_DELAY_MILLIS = 500L;
  private static final String FLUSH_ACK_PROPERTY = "debate.scheduler.redis.flush-ack";
  private static final String REQUIRED_FLUSH_ACK = "ISOLATED_REDIS_ONLY";
  private static final String DEFAULT_ROOM_COUNTS = "1,10,100,500";
  private static final String DEFAULT_SCENARIOS = "WAITING,IN_PROGRESS_NOT_EXPIRED";
  private static final String CSV_HEADER =
      "run,baseline_commit,mode,scenario,room_count,participants_per_room,"
          + "scheduler_delay_ms,ticks,logical_window_seconds,warmup_ticks,"
          + "redis_total_calls,redis_total_usec,smembers_calls,hgetall_calls,pttl_calls,"
          + "expire_calls,sadd_calls,zrange_calls,zrangebyscore_calls,zadd_calls,zrem_calls,"
          + "tick_p50_ms,tick_p95_ms,tick_p99_ms,tick_max_ms";

  @Autowired private DebateRoomSessionRepository sessionRepository;
  @Autowired private DebateScheduleIndex scheduleIndex;
  @Autowired private DebateStageDeadlineSynchronizer stageDeadlineSynchronizer;
  @Autowired private RedisConnectionFactory connectionFactory;

  @DynamicPropertySource
  static void redisProperties(DynamicPropertyRegistry registry) {
    registry.add(
        "spring.data.redis.host",
        () -> requiredSystemProperty("debate.scheduler.redis.host"));
    registry.add(
        "spring.data.redis.port",
        () -> Integer.parseInt(requiredSystemProperty("debate.scheduler.redis.port")));
    registry.add("app.redis.repositories.enabled", () -> "true");
    registry.add("spring.data.redis.repositories.enabled", () -> "true");
  }

  @AfterEach
  void cleanIsolatedRedis() {
    if (hasFlushAcknowledgement()) {
      flushDb();
    }
  }

  @Test
  void recordsRedisCommandsAndSchedulerTickDurations() throws Exception {
    requireFlushAcknowledgement();
    Config config = Config.fromSystemProperties();
    List<Result> results = new ArrayList<>();
    Recording recording = startRecording(config.jfrOutput());

    try {
      for (int run = 1; run <= config.repetitions(); run++) {
        for (Scenario scenario : config.scenarios()) {
          for (int roomCount : config.roomCounts()) {
            results.add(measure(run, scenario, roomCount, config));
          }
        }
      }
    } finally {
      finishRecording(recording, config.jfrOutput());
    }

    writeCsv(config, results);
  }

  private Recording startRecording(Path output) throws Exception {
    if (output == null) {
      return null;
    }
    if (output.toAbsolutePath().getParent() != null) {
      Files.createDirectories(output.toAbsolutePath().getParent());
    }
    Recording recording = new Recording(Configuration.getConfiguration("profile"));
    recording.setName("debate-scheduler-current");
    recording.start();
    return recording;
  }

  private void finishRecording(Recording recording, Path output) throws IOException {
    if (recording == null || output == null) {
      return;
    }
    try (recording) {
      recording.stop();
      recording.dump(output.toAbsolutePath().normalize());
    }
  }

  private Result measure(int run, Scenario scenario, int roomCount, Config config) {
    flushDb();
    seedSessions(scenario, roomCount);
    DebateStageTransitionService service = transitionService();

    for (int tick = 0; tick < config.warmupTicks(); tick++) {
      service.advanceExpiredStages();
    }
    resetCommandStats();

    long[] tickDurations = new long[config.ticks()];
    for (int tick = 0; tick < config.ticks(); tick++) {
      long startedAt = System.nanoTime();
      service.advanceExpiredStages();
      tickDurations[tick] = System.nanoTime() - startedAt;
    }

    CommandStats commandStats = commandStats();
    assertThat(commandStats.calls("smembers")).isZero();
    assertThat(commandStats.calls("hgetall")).isZero();
    assertThat(commandStats.calls("zrange") + commandStats.calls("zrangebyscore"))
        .isEqualTo(config.ticks());
    return Result.of(run, scenario, roomCount, config, commandStats, tickDurations);
  }

  private void seedSessions(Scenario scenario, int roomCount) {
    List<DebateRoomSession> sessions = new ArrayList<>();
    for (long roomId = 1; roomId <= roomCount; roomId++) {
      sessions.add(session(roomId, scenario));
    }
    sessionRepository.saveAll(sessions);
    sessions.forEach(stageDeadlineSynchronizer::synchronize);
    assertThat(sessionRepository.count()).isEqualTo(roomCount);
  }

  private DebateStageTransitionService transitionService() {
    CurrentUserIdProvider currentUserIdProvider = mock(CurrentUserIdProvider.class);
    DebateRoomRepository roomRepository = mock(DebateRoomRepository.class);
    DebateTranscriptRepository transcriptRepository = mock(DebateTranscriptRepository.class);
    DebateRoomStatePublisher statePublisher = mock(DebateRoomStatePublisher.class);
    DebateControlExecutor controlExecutor = mock(DebateControlExecutor.class);
    DebateRoomAccessService roomAccessService = mock(DebateRoomAccessService.class);
    RecorderTransitionDispatcher recorderDispatcher = mock(RecorderTransitionDispatcher.class);
    PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    TransactionStatus transactionStatus = mock(TransactionStatus.class);

    when(controlExecutor.apply(any(), any())).thenReturn(true);
    when(controlExecutor.compensate(any(), any())).thenReturn(true);
    when(transcriptRepository.findAllByDebateRoomIdAndStageOrderAndUserIdIn(
        anyLong(), anyInt(), any()))
        .thenReturn(List.of());
    when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
    when(recorderDispatcher.dispatch(anyLong(), any(), anyLong(), any(), any(), anyBoolean()))
        .thenReturn(true);

    return new DebateStageTransitionService(
        currentUserIdProvider,
        roomRepository,
        sessionRepository,
        scheduleIndex,
        stageDeadlineSynchronizer,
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
  }

  private void flushDb() {
    try (RedisConnection connection = connectionFactory.getConnection()) {
      connection.serverCommands().flushDb();
    }
  }

  private static String requiredSystemProperty(String propertyName) {
    String value = System.getProperty(propertyName);
    if (value == null || value.isBlank()) {
      throw new IllegalStateException(
          propertyName + " must point to an explicitly configured isolated Redis.");
    }
    return value;
  }

  private static boolean hasFlushAcknowledgement() {
    return REQUIRED_FLUSH_ACK.equals(System.getProperty(FLUSH_ACK_PROPERTY));
  }

  private static void requireFlushAcknowledgement() {
    if (!hasFlushAcknowledgement()) {
      throw new IllegalStateException(
          FLUSH_ACK_PROPERTY + "=" + REQUIRED_FLUSH_ACK + " is required before FLUSHDB.");
    }
  }

  private void resetCommandStats() {
    try (RedisConnection connection = connectionFactory.getConnection()) {
      connection.execute(
          "CONFIG",
          "RESETSTAT".getBytes(StandardCharsets.UTF_8));
    }
  }

  private CommandStats commandStats() {
    try (RedisConnection connection = connectionFactory.getConnection()) {
      Properties info = connection.serverCommands().info("commandstats");
      return CommandStats.from(info);
    }
  }

  private void writeCsv(Config config, List<Result> results) throws IOException {
    Path output = config.output().toAbsolutePath().normalize();
    if (output.getParent() != null) {
      Files.createDirectories(output.getParent());
    }
    List<String> lines = new ArrayList<>();
    lines.add(CSV_HEADER);
    results.stream().map(result -> result.toCsv(config.baselineCommit())).forEach(lines::add);
    Files.write(output, lines, StandardCharsets.UTF_8);
    System.out.printf(
        Locale.ROOT,
        "Debate scheduler Redis harness wrote %d rows to %s%n",
        results.size(),
        output);
  }

  private static DebateRoomSession session(long roomId, Scenario scenario) {
    long firstUserId = roomId * 10;
    List<DebateRoomSession.Member> members = new ArrayList<>();
    for (long offset = 1; offset <= PARTICIPANTS_PER_ROOM; offset++) {
      members.add(
          DebateRoomSession.Member.builder()
              .userId(firstUserId + offset)
              .userName("perf-user-" + roomId + "-" + offset)
              .role(DebateRoomSession.ROLE_PARTICIPANT)
              .team(offset % 2 == 0 ? DebateRoomSession.SIDE_CON : DebateRoomSession.SIDE_PRO)
              .ready(true)
              .build());
    }

    DebateRoomSession.DebateRoomSessionBuilder builder =
        DebateRoomSession.builder()
            .debateRoomId(roomId)
            .hostUserId(firstUserId + 1)
            .participantCount(PARTICIPANTS_PER_ROOM)
            .prepBetweenEnabled(false)
            .prepFinalEnabled(false)
            .status(
                scenario == Scenario.WAITING
                    ? DebateRoomSession.STATUS_WAITING
                    : DebateRoomSession.STATUS_IN_PROGRESS)
            .steps(
                List.of(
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
                        .build()))
            .roleAssignments(
                List.of(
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
                        .build()))
            .members(members);

    if (scenario == Scenario.IN_PROGRESS_NOT_EXPIRED) {
      builder
          .currentStageOrder(1)
          .currentSpeakerIds(List.of(firstUserId + 1))
          .remainingStageTimeSeconds(60)
          .stageElapsedSeconds(0)
          .stageEndsAtEpochMillis(System.currentTimeMillis() + Duration.ofHours(1).toMillis());
    }
    return builder.build();
  }

  private static RecorderProperties recorderProperties() {
    return new RecorderProperties(
        "http://ai", "be-ai", "ai-be", 2_000, 10_000, 2, 500, 1_000, 1, 300, 250);
  }

  private enum Scenario {
    WAITING,
    IN_PROGRESS_NOT_EXPIRED
  }

  private record Config(
      List<Integer> roomCounts,
      List<Scenario> scenarios,
      int ticks,
      int warmupTicks,
      int repetitions,
      String baselineCommit,
      Path output,
      Path jfrOutput) {

    private static Config fromSystemProperties() {
      List<Integer> roomCounts =
          Arrays.stream(
                  System.getProperty("debate.scheduler.redis.room-counts", DEFAULT_ROOM_COUNTS)
                      .split(","))
              .map(String::trim)
              .filter(token -> !token.isEmpty())
              .map(Integer::parseInt)
              .distinct()
              .toList();
      List<Scenario> scenarios =
          Arrays.stream(
                  System.getProperty("debate.scheduler.redis.scenarios", DEFAULT_SCENARIOS)
                      .split(","))
              .map(String::trim)
              .filter(token -> !token.isEmpty())
              .map(token -> Scenario.valueOf(token.toUpperCase(Locale.ROOT)))
              .distinct()
              .toList();
      int ticks = positiveProperty("debate.scheduler.redis.ticks", 120);
      int warmupTicks = nonNegativeProperty("debate.scheduler.redis.warmup-ticks", 60);
      int repetitions = positiveProperty("debate.scheduler.redis.repetitions", 5);
      String baselineCommit =
          System.getProperty("debate.scheduler.redis.baseline-commit", "UNSPECIFIED");
      Path output =
          Path.of(
              System.getProperty(
                  "debate.scheduler.redis.output",
                  "build/reports/performance/debate-scheduler/current-redis-harness.csv"));
      String configuredJfrOutput = System.getProperty("debate.scheduler.redis.jfr-output");
      Path jfrOutput =
          configuredJfrOutput == null || configuredJfrOutput.isBlank()
              ? null
              : Path.of(configuredJfrOutput);

      if (roomCounts.isEmpty() || roomCounts.stream().anyMatch(value -> value <= 0)) {
        throw new IllegalArgumentException("Room counts must contain positive integers.");
      }
      if (scenarios.isEmpty()) {
        throw new IllegalArgumentException("At least one Redis scenario is required.");
      }
      return new Config(
          roomCounts,
          scenarios,
          ticks,
          warmupTicks,
          repetitions,
          baselineCommit,
          output,
          jfrOutput);
    }

    private static int positiveProperty(String name, int defaultValue) {
      int value = Integer.parseInt(System.getProperty(name, Integer.toString(defaultValue)));
      if (value <= 0) {
        throw new IllegalArgumentException(name + " must be greater than zero.");
      }
      return value;
    }

    private static int nonNegativeProperty(String name, int defaultValue) {
      int value = Integer.parseInt(System.getProperty(name, Integer.toString(defaultValue)));
      if (value < 0) {
        throw new IllegalArgumentException(name + " must not be negative.");
      }
      return value;
    }
  }

  private record CommandStats(Properties values) {

    private static CommandStats from(Properties values) {
      return new CommandStats(values == null ? new Properties() : values);
    }

    private long calls(String command) {
      return metric(command, "calls");
    }

    private long usec(String command) {
      return metric(command, "usec");
    }

    private long totalCalls() {
      return values.stringPropertyNames().stream()
          .mapToLong(name -> metricValue(values.getProperty(name), "calls"))
          .sum();
    }

    private long totalUsec() {
      return values.stringPropertyNames().stream()
          .mapToLong(name -> metricValue(values.getProperty(name), "usec"))
          .sum();
    }

    private long metric(String command, String metric) {
      return metricValue(values.getProperty("cmdstat_" + command, ""), metric);
    }

    private static long metricValue(String value, String metric) {
      for (String token : value.split(",")) {
        String prefix = metric + "=";
        if (token.startsWith(prefix)) {
          return Long.parseLong(token.substring(prefix.length()));
        }
      }
      return 0L;
    }
  }

  private record Result(
      int run,
      Scenario scenario,
      int roomCount,
      Config config,
      CommandStats stats,
      double tickP50Millis,
      double tickP95Millis,
      double tickP99Millis,
      double tickMaxMillis) {

    private static Result of(
        int run,
        Scenario scenario,
        int roomCount,
        Config config,
        CommandStats stats,
        long[] tickDurations) {
      long[] sorted = tickDurations.clone();
      Arrays.sort(sorted);
      return new Result(
          run,
          scenario,
          roomCount,
          config,
          stats,
          millis(percentile(sorted, 0.50)),
          millis(percentile(sorted, 0.95)),
          millis(percentile(sorted, 0.99)),
          millis(sorted[sorted.length - 1]));
    }

    private String toCsv(String baselineCommit) {
      double logicalWindowSeconds =
          config.ticks() * LOGICAL_SCHEDULER_DELAY_MILLIS / 1_000.0;
      return String.join(
          ",",
          Integer.toString(run),
          baselineCommit,
          "isolated-redis",
          scenario.name(),
          Integer.toString(roomCount),
          Integer.toString(PARTICIPANTS_PER_ROOM),
          Long.toString(LOGICAL_SCHEDULER_DELAY_MILLIS),
          Integer.toString(config.ticks()),
          format(logicalWindowSeconds),
          Integer.toString(config.warmupTicks()),
          Long.toString(stats.totalCalls()),
          Long.toString(stats.totalUsec()),
          Long.toString(stats.calls("smembers")),
          Long.toString(stats.calls("hgetall")),
          Long.toString(stats.calls("pttl")),
          Long.toString(stats.calls("expire")),
          Long.toString(stats.calls("sadd")),
          Long.toString(stats.calls("zrange")),
          Long.toString(stats.calls("zrangebyscore")),
          Long.toString(stats.calls("zadd")),
          Long.toString(stats.calls("zrem")),
          format(tickP50Millis),
          format(tickP95Millis),
          format(tickP99Millis),
          format(tickMaxMillis));
    }

    private static long percentile(long[] sorted, double percentile) {
      int index =
          Math.max(
              0,
              Math.min(
                  sorted.length - 1, (int) Math.ceil(percentile * sorted.length) - 1));
      return sorted[index];
    }

    private static double millis(long nanos) {
      return nanos / 1_000_000.0;
    }

    private static String format(double value) {
      return String.format(Locale.ROOT, "%.3f", value);
    }
  }

  @SpringBootConfiguration
  @Import({
    RedisRepositoryConfig.class,
    RedisDebateScheduleIndex.class,
    DebateStageDeadlineSynchronizer.class
  })
  @ImportAutoConfiguration(DataRedisAutoConfiguration.class)
  static class RedisPerformanceApplication {}
}
