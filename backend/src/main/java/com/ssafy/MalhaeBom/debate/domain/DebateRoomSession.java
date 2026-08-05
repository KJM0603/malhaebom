package com.ssafy.MalhaeBom.debate.domain;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.redis.core.RedisHash;

/**
 * 토론방의 실시간 세션/설정 (Redis). RDB debate_room 은 방 메타만 갖고, 인원·발언 순서(steps)·준비시간·역할 배정·참여자/관전자
 * 상태 같은 대기방 세션은 이 객체가 Redis에 보관한다. key = debate_room_session:{debateRoomId}
 */
// timeToLive: 마지막 활동(save) 기준 6시간 뒤 세션 자동 만료. 활동이 있으면 save 때마다 TTL 이 갱신되고,
// 방치/종료된 방은 Redis 에서 자동 삭제된다. (RDB debate_room 은 기록용으로 남는다.)
@RedisHash(value = "debate_room_session", timeToLive = 21_600L)
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class DebateRoomSession {

    public static final String STATUS_WAITING = "WAITING";
    public static final String STATUS_PREPARING = "PREPARING";
    public static final String STATUS_IN_PROGRESS = "IN_PROGRESS";
    public static final String STATUS_FINISHED = "FINISHED";
    public static final String ROLE_PARTICIPANT = "PARTICIPANT";
    public static final String ROLE_SPECTATOR = "SPECTATOR";
    public static final String SIDE_PRO = "pro";
    public static final String SIDE_CON = "con";

    @Id
    private Long debateRoomId;

    private Long hostUserId;

    /** 그룹을 관리하는 교사 식별자. 일시정지 화면에서 교사 미디어를 식별할 때 사용한다. */
    private Long teacherUserId;

    /** RDB debate_room.room_name 사본. 대기방 상태 브로드캐스트에 함께 실어 보낸다. */
    private String roomName;

    /** RDB debate_room.debate_topic 사본. 대기방 상태 브로드캐스트에 함께 실어 보낸다. */
    private String debateTopic;

    private String debateType;

    private int participantCount;

    private boolean prepBetweenEnabled;

    private long prepBetweenSeconds;

    private boolean prepFinalEnabled;

    private long prepFinalSeconds;

    private String status;

    /** Whether the current preparation/speech timer and recorder are paused. */
    private boolean paused;

    /** Epoch milliseconds at which the current global pause started. */
    private Long pausedAtEpochMillis;

    /** 방 상태 변경마다 증가하는 버전. WebSocket 수신자가 오래된 상태를 무시할 때 사용한다. */
    private long stateVersion;

    /** Recorder worker session identity; remains stable for every transition in this room. */
    private String recorderSessionId;

    /** 현재 발언 단계. 대기실에서는 null이다. */
    private Integer currentStageOrder;

    /** 현재 단계에서 발언 가능한 사용자 목록. 동시 발언을 지원한다. */
    @Builder.Default
    private List<Long> currentSpeakerIds = new ArrayList<>();

    /** 현재 단계의 그룹 전체 남은 발언 시간(초). */
    private Integer remainingStageTimeSeconds;

    /** 현재 단계가 시작된 뒤 경과한 시간(초). */
    private Integer stageElapsedSeconds;

    /** 현재 단계 종료 예정 시각(epoch milliseconds). */
    private Long stageEndsAtEpochMillis;

    /** Teacher-controlled media state. Null means that the normal debate policy applies. */
    @Builder.Default
    private Map<Long, MediaOverride> mediaOverrides = new LinkedHashMap<>();

    @Builder.Default
    private List<Step> steps = new ArrayList<>();

    @Builder.Default
    private List<RoleAssignment> roleAssignments = new ArrayList<>();

    @Builder.Default
    private List<Member> members = new ArrayList<>();

    /** 대기방 입장(참여자로). 이미 있으면 무시. */
    public void enter(Long userId, String userName, Integer profileImageId) {
        requireWaiting();
        if (findMember(userId) == null) {
            requireParticipantCapacity();
            members.add(
                Member.builder()
                    .userId(userId)
                    .userName(userName)
                    .profileImageId(profileImageId)
                    .role(ROLE_PARTICIPANT)
                    .team(null)
                    .ready(false)
                    .build());
        }
    }

    /** 참여자 <-> 관전자 토글. 관전자로 바뀌면 선택한 역할/준비 상태를 모두 해제한다. */
    public void toggleSpectator(Long userId) {
        validateToggleSpectator(userId);
        Member member = requireMember(userId);
        if (ROLE_PARTICIPANT.equals(member.getRole())) {
            makeSpectator(member);
        } else {
            member.setRole(ROLE_PARTICIPANT);
        }
    }

    public void validateToggleSpectator(Long userId) {
        requireWaiting();
        Member member = requireMember(userId);
        if (ROLE_SPECTATOR.equals(member.getRole())) {
            requireParticipantCapacity();
        }
    }

    /** 관전자로 참여(단방향). 대기방에 없으면 관전자로 입장시키고, 참여자였으면 역할을 해제하고 관전자로 전환한다. */
    public void becomeSpectator(Long userId, String userName, Integer profileImageId) {
        validateBecomeSpectator(userId);
        Member member = findMember(userId);
        if (member == null) {
            addSpectator(userId, userName, profileImageId);
            return;
        }
        makeSpectator(member);
    }

    /** 방을 나갈 수 있는지 검증한다. 진행 중인 토론의 일반 참여자는 기록 보존을 위해 고정한다. */
    public void validateLeave(Long userId) {
        Member member = findMember(userId);
        if (member == null || STATUS_WAITING.equals(status)) {
            return;
        }
        if ((STATUS_PREPARING.equals(status) || STATUS_IN_PROGRESS.equals(status))
            && isTeacherParticipant(userId)
            && currentSpeakerIds.contains(userId)) {
            throw new BusinessException(ErrorCode.DEBATE_CURRENT_SPEAKER_CANNOT_LEAVE);
        }
        if ((STATUS_PREPARING.equals(status) || STATUS_IN_PROGRESS.equals(status))
            && (ROLE_SPECTATOR.equals(member.getRole()) || isTeacherParticipant(userId))) {
            return;
        }
        throw new BusinessException(ErrorCode.DEBATE_ALREADY_STARTED);
    }

    /** 대기 중인 참여자/관전자 또는 진행 중인 관전자를 세션에서 제거한다. */
    public boolean leave(Long userId) {
        Member member = findMember(userId);
        if (member == null) {
            return false;
        }
        validateLeave(userId);
        releaseSlots(userId);
        members = new ArrayList<>(members);
        return members.remove(member);
    }

    public void validateBecomeSpectator(Long userId) {
        Member member = findMember(userId);
        if (STATUS_WAITING.equals(status)) {
            return;
        }
        if ((STATUS_PREPARING.equals(status) || STATUS_IN_PROGRESS.equals(status))
            && (member == null || ROLE_SPECTATOR.equals(member.getRole()))) {
            return;
        }
        throw new BusinessException(ErrorCode.DEBATE_ALREADY_STARTED);
    }

    private void addSpectator(Long userId, String userName, Integer profileImageId) {
        members.add(
            Member.builder()
                .userId(userId)
                .userName(userName)
                .profileImageId(profileImageId)
                .role(ROLE_SPECTATOR)
                .team(null)
                .ready(false)
                .build());
    }

    private void makeSpectator(Member member) {
        releaseSlots(member.getUserId());
        member.setTeam(null);
        member.setReady(false);
        member.setRole(ROLE_SPECTATOR);
    }

    /** 발언 순서 선택. 같은 팀의 발언 순서는 여러 개 선택 가능하고, 다른 팀 발언 순서는 선택할 수 없다. */
    public void selectSlot(Long userId, int stepOrder) {
        selectSlot(userId, stepOrder, null);
    }

    public void selectSlot(Long userId, int stepOrder, String requestedSide) {
        requireWaiting();
        Member member = requireMember(userId);
        if (!ROLE_PARTICIPANT.equals(member.getRole())) {
            throw new BusinessException(ErrorCode.DEBATE_NOT_PARTICIPANT);
        }
        if (requestedSide != null
            && !SIDE_PRO.equals(requestedSide)
            && !SIDE_CON.equals(requestedSide)) {
            throw new BusinessException(ErrorCode.DEBATE_SLOT_NOT_SELECTABLE);
        }

        RoleAssignment slot = findSelectableSlot(stepOrder, userId, requestedSide);
        if (slot == null) {
            throw new BusinessException(ErrorCode.DEBATE_SLOT_NOT_FOUND);
        }
        if (!SIDE_PRO.equals(slot.getSide()) && !SIDE_CON.equals(slot.getSide())) {
            throw new BusinessException(ErrorCode.DEBATE_SLOT_NOT_SELECTABLE);
        }
        if (slot.getUserId() != null && !slot.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.DEBATE_SLOT_ALREADY_TAKEN);
        }
        if (member.getTeam() != null && !member.getTeam().equals(slot.getSide())) {
            throw new BusinessException(ErrorCode.DEBATE_TEAM_CONFLICT);
        }

        slot.setUserId(userId);
        member.setTeam(slot.getSide());
    }

    /**
     * 단일 발언 순서 해제. 내가 이미 선택한 슬롯을 한 번 더 누르면 그 슬롯만 비운다. 남은 슬롯이 없으면 팀도 함께 해제하며,
     * 선택이 바뀌었으므로 준비 상태는 항상 해제한다.
     */
    public void releaseSlot(Long userId, int stepOrder, String requestedSide) {
        requireWaiting();
        Member member = requireMember(userId);
        if (requestedSide != null
            && !SIDE_PRO.equals(requestedSide)
            && !SIDE_CON.equals(requestedSide)) {
            throw new BusinessException(ErrorCode.DEBATE_SLOT_NOT_SELECTABLE);
        }

        RoleAssignment slot = findOwnedSlot(stepOrder, userId, requestedSide);
        if (slot == null) {
            throw new BusinessException(ErrorCode.DEBATE_SLOT_NOT_FOUND);
        }

        slot.setUserId(null);
        if (!ownsSlot(userId)) {
            member.setTeam(null);
        }
        member.setReady(false);
    }

    /** 다시 선택하기: 내가 고른 발언 순서/팀/준비 상태 일괄 해제. */
    public void resetSelection(Long userId) {
        requireWaiting();
        Member member = requireMember(userId);
        releaseSlots(userId);
        member.setTeam(null);
        member.setReady(false);
    }

    public void setReady(Long userId, boolean ready) {
        requireWaiting();
        Member member = requireMember(userId);
        if (!ROLE_PARTICIPANT.equals(member.getRole())) {
            throw new BusinessException(ErrorCode.DEBATE_NOT_PARTICIPANT);
        }
        if (ready && member.getTeam() == null) {
            throw new BusinessException(ErrorCode.DEBATE_ROLE_REQUIRED);
        }
        member.setReady(ready);
    }

    /** 방장만 시작 가능하며, 모든 참여자가 역할을 선택하고 모든 발언 역할이 배정되어야 한다. */
    public void start(Long requesterUserId) {
        validateStart(requesterUserId);
        this.status = STATUS_IN_PROGRESS;
    }

    /** Validates the start preconditions without changing session state. */
    public void validateStart(Long requesterUserId) {
        if (!requesterUserId.equals(hostUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        if (!STATUS_WAITING.equals(status)) {
            throw new BusinessException(ErrorCode.DEBATE_ALREADY_STARTED);
        }
        if (!canStart()) {
            throw new BusinessException(ErrorCode.DEBATE_START_NOT_READY);
        }
    }

    public void beginPreparing(
        int stageOrder, List<Long> speakerIds, int preparationSeconds, long nowEpochMillis) {
        this.paused = false;
        this.pausedAtEpochMillis = null;
        this.status = STATUS_PREPARING;
        this.currentStageOrder = stageOrder;
        this.currentSpeakerIds = new ArrayList<>(speakerIds);
        this.remainingStageTimeSeconds = preparationSeconds;
        this.stageElapsedSeconds = 0;
        this.stageEndsAtEpochMillis = nowEpochMillis + preparationSeconds * 1000L;
    }

    public void beginSpeech(int speechSeconds, long nowEpochMillis) {
        this.paused = false;
        this.pausedAtEpochMillis = null;
        this.status = STATUS_IN_PROGRESS;
        this.remainingStageTimeSeconds = speechSeconds;
        this.stageElapsedSeconds = 0;
        this.stageEndsAtEpochMillis = nowEpochMillis + speechSeconds * 1000L;
    }

    public void finish() {
        this.paused = false;
        this.pausedAtEpochMillis = null;
        this.status = STATUS_FINISHED;
        this.currentStageOrder = null;
        this.currentSpeakerIds = new ArrayList<>();
        this.remainingStageTimeSeconds = null;
        this.stageElapsedSeconds = null;
        this.stageEndsAtEpochMillis = null;
    }

    /** Freezes the current stage timer without changing the debate phase. */
    public void pause(long nowEpochMillis) {
        if (!STATUS_PREPARING.equals(status) && !STATUS_IN_PROGRESS.equals(status)) {
            throw new BusinessException(ErrorCode.DEBATE_NOT_IN_PROGRESS);
        }
        if (paused) {
            return;
        }

        int stageTotalSeconds = (remainingStageTimeSeconds == null ? 0 : remainingStageTimeSeconds)
            + (stageElapsedSeconds == null ? 0 : stageElapsedSeconds);
        int elapsedSeconds = 0;
        if (stageEndsAtEpochMillis != null && stageTotalSeconds > 0) {
            long stageStartedAt = stageEndsAtEpochMillis - stageTotalSeconds * 1000L;
            long elapsed = Math.max(0L, (nowEpochMillis - stageStartedAt) / 1000L);
            elapsedSeconds = Math.toIntExact(Math.min(stageTotalSeconds, elapsed));
        }
        this.stageElapsedSeconds = elapsedSeconds;
        this.remainingStageTimeSeconds = Math.max(0, stageTotalSeconds - elapsedSeconds);
        this.stageEndsAtEpochMillis = null;
        this.paused = true;
        this.pausedAtEpochMillis = nowEpochMillis;
    }

    /** Resumes the current stage from the frozen remaining time. */
    public void resume(long nowEpochMillis) {
        if (!paused) {
            return;
        }
        int remaining = remainingStageTimeSeconds == null
            ? 0
            : Math.max(0, remainingStageTimeSeconds);
        this.stageEndsAtEpochMillis = nowEpochMillis + remaining * 1000L;
        this.paused = false;
        this.pausedAtEpochMillis = null;
    }

    public void setMediaOverride(Long userId, boolean audio, boolean enabled) {
        if (mediaOverrides == null) {
            mediaOverrides = new LinkedHashMap<>();
        }
        MediaOverride override = mediaOverrides.computeIfAbsent(userId, ignored -> new MediaOverride());
        if (audio) {
            override.setAudioEnabled(enabled);
        } else {
            override.setVideoEnabled(enabled);
        }
    }

    /** Resume 시 일시정지 중에만 유효했던 교사 미디어 제어를 단계 정책으로 되돌린다. */
    public void clearAudioOverrides() {
        if (mediaOverrides == null) {
            return;
        }
        mediaOverrides.values().forEach(override -> override.setAudioEnabled(null));
        mediaOverrides.entrySet().removeIf(entry -> {
            MediaOverride override = entry.getValue();
            return override.getAudioEnabled() == null && override.getVideoEnabled() == null;
        });
    }

    public boolean isAudioEnabled(Long userId) {
        if (STATUS_FINISHED.equals(status)) {
            return false;
        }
        if (isTeacherSpectator(userId)) {
            return isActiveDebate() && paused;
        }
        Boolean override = mediaOverride(userId).getAudioEnabled();
        return override != null
            ? override
            : STATUS_WAITING.equals(status)
                || (isTeacherParticipant(userId) && paused)
                || (STATUS_IN_PROGRESS.equals(status) && currentSpeakerIds.contains(userId));
    }

    public boolean isVideoEnabled(Long userId) {
        if (STATUS_FINISHED.equals(status)) {
            return false;
        }
        if (isTeacherSpectator(userId)) {
            return isActiveDebate() && paused;
        }
        Boolean override = mediaOverride(userId).getVideoEnabled();
        return override != null ? override : !STATUS_FINISHED.equals(status);
    }

    public boolean isParticipant(Long userId) {
        Member member = findMember(userId);
        return member != null && ROLE_PARTICIPANT.equals(member.getRole());
    }

    public boolean isTeacherParticipant(Long userId) {
        return Objects.equals(teacherUserId, userId) && isParticipant(userId);
    }

    public boolean isTeacherSpectator(Long userId) {
        return Objects.equals(teacherUserId, userId) && !isParticipant(userId);
    }

    /** 교사 관전자의 publish 권한은 진행 중 일시정지 상태에서만 허용한다. */
    public boolean isTeacherSpectatorMediaEnabled(Long userId) {
        return isTeacherSpectator(userId) && isActiveDebate() && paused;
    }

    private boolean isActiveDebate() {
        return STATUS_PREPARING.equals(status) || STATUS_IN_PROGRESS.equals(status);
    }

    private MediaOverride mediaOverride(Long userId) {
        if (mediaOverrides == null) {
            mediaOverrides = new LinkedHashMap<>();
        }
        return mediaOverrides.getOrDefault(userId, new MediaOverride());
    }

    /** 상태 전환 중 LiveKit 보상 처리에 사용할 깊은 복사본을 만든다. */
    public DebateRoomSession copy() {
        Map<Long, MediaOverride> copiedOverrides = new LinkedHashMap<>();
        if (mediaOverrides != null) {
            mediaOverrides.forEach(
                (userId, override) ->
                    copiedOverrides.put(
                        userId,
                        MediaOverride.builder()
                            .audioEnabled(override.getAudioEnabled())
                            .videoEnabled(override.getVideoEnabled())
                            .build()));
        }
        return DebateRoomSession.builder()
            .debateRoomId(debateRoomId)
            .hostUserId(hostUserId)
            .teacherUserId(teacherUserId)
            .roomName(roomName)
            .debateTopic(debateTopic)
            .debateType(debateType)
            .participantCount(participantCount)
            .prepBetweenEnabled(prepBetweenEnabled)
            .prepBetweenSeconds(prepBetweenSeconds)
            .prepFinalEnabled(prepFinalEnabled)
            .prepFinalSeconds(prepFinalSeconds)
            .status(status)
            .paused(paused)
            .pausedAtEpochMillis(pausedAtEpochMillis)
            .stateVersion(stateVersion)
            .recorderSessionId(recorderSessionId)
            .currentStageOrder(currentStageOrder)
            .currentSpeakerIds(new ArrayList<>(currentSpeakerIds))
            .remainingStageTimeSeconds(remainingStageTimeSeconds)
            .stageElapsedSeconds(stageElapsedSeconds)
            .stageEndsAtEpochMillis(stageEndsAtEpochMillis)
            .mediaOverrides(copiedOverrides)
            .steps(steps.stream().map(DebateRoomSession::copyStep).toList())
            .roleAssignments(roleAssignments.stream().map(DebateRoomSession::copyAssignment).toList())
            .members(members.stream().map(DebateRoomSession::copyMember).toList())
            .build();
    }

    private static Step copyStep(Step step) {
        return Step.builder()
            .order(step.getOrder())
            .side(step.getSide())
            .label(step.getLabel())
            .seconds(step.getSeconds())
            .build();
    }

    private static RoleAssignment copyAssignment(RoleAssignment assignment) {
        return RoleAssignment.builder()
            .stepOrder(assignment.getStepOrder())
            .side(assignment.getSide())
            .roleLabel(assignment.getRoleLabel())
            .userId(assignment.getUserId())
            .build();
    }

    private static Member copyMember(Member member) {
        return Member.builder()
            .userId(member.getUserId())
            .userName(member.getUserName())
            .profileImageId(member.getProfileImageId())
            .role(member.getRole())
            .team(member.getTeam())
            .ready(member.isReady())
            .build();
    }

    public long advanceStateVersion() {
        return ++stateVersion;
    }

    public void armRecorderSession(String recorderSessionId) {
        if (recorderSessionId == null || recorderSessionId.isBlank()) {
            throw new IllegalArgumentException("recorderSessionId is required");
        }
        if (this.recorderSessionId != null && !this.recorderSessionId.equals(recorderSessionId)) {
            throw new IllegalStateException("recorderSessionId is immutable");
        }
        this.recorderSessionId = recorderSessionId;
    }

    /** Returns the configured speech time for a slot. */
    public int speechSecondsFor(RoleAssignment assignment) {
        return Math.toIntExact(
            steps.stream()
                .filter(step -> step.getOrder() == assignment.getStepOrder())
                .filter(step -> Objects.equals(step.getSide(), assignment.getSide()))
                .filter(step -> Objects.equals(step.getLabel(), assignment.getRoleLabel()))
                .mapToLong(Step::getSeconds)
                .findFirst()
                .orElseGet(() -> stageSecondsFor(assignment.getStepOrder())));
    }

    /** Returns the shared speech time for a stage. */
    public int stageSecondsFor(int stageOrder) {
        return Math.toIntExact(
            steps.stream()
                .filter(step -> step.getOrder() == stageOrder)
                .mapToLong(Step::getSeconds)
                .max()
                .orElseThrow(() -> new IllegalStateException("발언 단계 설정이 없습니다.")));
    }

    /**
     * Returns the configured total speech time per side.
     * Multiple slots in the same stage share one group-wide timer and are counted once.
     */
    public Map<String, Integer> teamTotalTimeSeconds() {
        Map<String, Set<Integer>> stageOrdersByTeam = stageOrdersByTeam();
        Map<Integer, Integer> stageSecondsByOrder = stageSecondsByOrder();
        Map<String, Integer> result = new LinkedHashMap<>();

        stageOrdersByTeam.forEach(
            (team, stageOrders) ->
                result.put(
                    team,
                    stageOrders.stream()
                        .mapToInt(stageOrder -> stageSecondsByOrder.get(stageOrder))
                        .sum()));
        return result;
    }

    /**
     * Returns the remaining speech time per side at the given server time.
     * Preparation time does not consume a team's speech time.
     */
    public Map<String, Integer> remainingTeamTimeSeconds(long nowEpochMillis) {
        Map<String, Integer> total = teamTotalTimeSeconds();
        Map<String, Integer> remaining = new LinkedHashMap<>(total);

        if (STATUS_FINISHED.equals(status) || currentStageOrder == null) {
            if (STATUS_FINISHED.equals(status)) {
                remaining.replaceAll((team, ignored) -> 0);
            }
            return remaining;
        }

        Map<Integer, Integer> stageSecondsByOrder = stageSecondsByOrder();
        Map<String, Set<Integer>> stageOrdersByTeam = stageOrdersByTeam();
        int currentStage = currentStageOrder;

        stageOrdersByTeam.forEach(
            (team, stageOrders) -> {
                int consumed = stageOrders.stream()
                    .filter(stageOrder -> stageOrder < currentStage)
                    .mapToInt(stageOrder -> stageSecondsByOrder.get(stageOrder))
                    .sum();

                if (STATUS_IN_PROGRESS.equals(status) && stageOrders.contains(currentStage)) {
                    int stageSeconds = stageSecondsByOrder.get(currentStage);
                    long elapsedSeconds;
                    if (paused) {
                        elapsedSeconds = stageElapsedSeconds == null ? 0L : stageElapsedSeconds;
                    } else if (stageEndsAtEpochMillis != null) {
                        long stageStartedAt = stageEndsAtEpochMillis - stageSeconds * 1000L;
                        elapsedSeconds = Math.max(
                            0L,
                            Math.min(
                                stageSeconds,
                                (nowEpochMillis - stageStartedAt) / 1000L));
                    } else {
                        elapsedSeconds = 0L;
                    }
                    consumed += Math.toIntExact(elapsedSeconds);
                }

                remaining.put(team, Math.max(0, total.get(team) - consumed));
            });
        return remaining;
    }

    private Map<Integer, Integer> stageSecondsByOrder() {
        return steps.stream()
            .collect(
                Collectors.toMap(
                    Step::getOrder,
                    step -> Math.toIntExact(step.getSeconds()),
                    Math::max,
                    LinkedHashMap::new));
    }

    private Map<String, Set<Integer>> stageOrdersByTeam() {
        Map<String, Set<Integer>> result = new LinkedHashMap<>();
        for (Step step : steps) {
            result.computeIfAbsent(step.getSide(), ignored -> new LinkedHashSet<>())
                .add(step.getOrder());
        }
        return result;
    }

    /** 참여자가 1명 이상이고, 방장이 방에 있으며, 모든 참여자와 발언 역할이 배정된 경우 true. */
    public boolean canStart() {
        if (!STATUS_WAITING.equals(status)) {
            return false;
        }
        List<Member> participants =
            members.stream().filter(m -> ROLE_PARTICIPANT.equals(m.getRole())).toList();
        return !participants.isEmpty()
            && members.stream().anyMatch(member -> Objects.equals(hostUserId, member.getUserId()))
            && !roleAssignments.isEmpty()
            && roleAssignments.stream().allMatch(slot -> slot.getUserId() != null)
            && participants.stream().allMatch(m -> ownsSlot(m.getUserId()));
    }

    public boolean ownsSlot(Long userId) {
        return roleAssignments.stream().anyMatch(slot -> userId.equals(slot.getUserId()));
    }

    private void releaseSlots(Long userId) {
        roleAssignments.stream()
            .filter(slot -> userId.equals(slot.getUserId()))
            .forEach(slot -> slot.setUserId(null));
    }

    private Member findMember(Long userId) {
        return members.stream().filter(m -> userId.equals(m.getUserId())).findFirst().orElse(null);
    }

    private Member requireMember(Long userId) {
        Member member = findMember(userId);
        if (member == null) {
            throw new BusinessException(ErrorCode.DEBATE_NOT_IN_ROOM);
        }
        return member;
    }

    private void requireWaiting() {
        if (!STATUS_WAITING.equals(status)) {
            throw new BusinessException(ErrorCode.DEBATE_ALREADY_STARTED);
        }
    }

    private void requireParticipantCapacity() {
        long participants = members.stream()
            .filter(member -> ROLE_PARTICIPANT.equals(member.getRole()))
            .count();
        if (participants >= participantCount) {
            throw new BusinessException(ErrorCode.DEBATE_ROOM_FULL);
        }
    }

    private RoleAssignment findSelectableSlot(
        int stepOrder, Long userId, String requestedSide) {
        return roleAssignments.stream()
            .filter(slot -> slot.getStepOrder() == stepOrder)
            .filter(slot -> requestedSide == null || requestedSide.equals(slot.getSide()))
            .filter(slot -> slot.getUserId() == null || userId.equals(slot.getUserId()))
            .findFirst()
            .orElse(null);
    }

    private RoleAssignment findOwnedSlot(int stepOrder, Long userId, String requestedSide) {
        return roleAssignments.stream()
            .filter(slot -> slot.getStepOrder() == stepOrder)
            .filter(slot -> requestedSide == null || requestedSide.equals(slot.getSide()))
            .filter(slot -> userId.equals(slot.getUserId()))
            .findFirst()
            .orElse(null);
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Step {

        private int order;
        private String side;
        private String label;
        private long seconds;
    }

    /** 발언 순서 배정(누가 어떤 역할). userId 가 null 이면 비어 있는 자리다. */
    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RoleAssignment {

        private int stepOrder;
        private String side;
        private String roleLabel;
        private Long userId;
    }

    /** 대기방 구성원. role = PARTICIPANT/SPECTATOR, team = pro/con/null. */
    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Member {

        private Long userId;
        private String userName;

        /**
         * users.profile_image_id 사본. 다른 참가자의 아바타를 그리려면 클라이언트가 이 값을 알아야 한다.
         * 이 필드가 추가되기 전에 저장된 세션은 null 로 역직렬화된다.
         */
        private Integer profileImageId;

        private String role;
        private String team;
        private boolean ready;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MediaOverride {

        private Boolean audioEnabled;
        private Boolean videoEnabled;
    }
}
