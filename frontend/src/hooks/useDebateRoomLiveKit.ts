import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  ConnectionState,
  createLocalTracks,
  LocalTrack,
  RemoteTrack,
  Room,
  RoomEvent,
  Track,
  type RemoteParticipant,
} from 'livekit-client';
import {
  activateDebateRoomLiveKitParticipant,
  reconcileDebateRoomLiveKit,
  requestDebateRoomLiveKitToken,
} from '../api/livekit';

export interface RemoteTrackEntry {
  id: string;
  identity: string;
  track: RemoteTrack;
  muted: boolean;
  kind: string;
  sid: string;
}

type ConnectionStatus = 'disconnected' | 'connecting' | 'connected' | 'error';

interface UseDebateRoomLiveKitOptions {
  enabled: boolean;
  canPublish: boolean;
  requiresActivation: boolean;
}

export function useDebateRoomLiveKit(
  debateRoomId: number,
  { enabled, canPublish, requiresActivation }: UseDebateRoomLiveKitOptions,
) {
  const room = useMemo(() => {
    void debateRoomId;
    return new Room({ adaptiveStream: true, dynacast: true });
  }, [debateRoomId]);
  const [status, setStatus] = useState<ConnectionStatus>('disconnected');
  const [localTracks, setLocalTracks] = useState<LocalTrack[]>([]);
  const [remoteTracks, setRemoteTracks] = useState<RemoteTrackEntry[]>([]);
  const [error, setError] = useState('');
  const [retryCount, setRetryCount] = useState(0);

  const retry = useCallback(() => setRetryCount((count) => count + 1), []);

  useEffect(() => {
    if (!enabled || !Number.isSafeInteger(debateRoomId) || debateRoomId <= 0) {
      return;
    }

    let cancelled = false;
    let reconcileTimer: ReturnType<typeof setTimeout> | undefined;
    let mediaActivationPromise: Promise<void> | undefined;
    const shouldActivate = canPublish && requiresActivation;
    setStatus('connecting');
    setError('');

    const upsertRemoteTrack = (
      track: RemoteTrack,
      publication: { trackSid: string; isMuted: boolean },
      participant: RemoteParticipant,
    ) => {
      const id = `${participant.identity}-${publication.trackSid}`;
      setRemoteTracks((previous) => {
        const entry: RemoteTrackEntry = {
          id,
          identity: participant.identity,
          track,
          muted: publication.isMuted,
          kind: track.kind,
          sid: publication.trackSid,
        };
        const index = previous.findIndex((item) => item.id === id);
        if (index < 0) return [...previous, entry];
        const next = [...previous];
        next[index] = entry;
        return next;
      });
    };

    const refreshLocalTracks = () => {
      setLocalTracks(
        Array.from(room.localParticipant.trackPublications.values())
          .map((publication) => publication.track)
          .filter((track): track is LocalTrack => track instanceof LocalTrack),
      );
    };

    const hasPublishedMediaTracks = () => {
      const publishedKinds = new Set(
        Array.from(room.localParticipant.trackPublications.values())
          .map((publication) => publication.track?.kind)
          .filter((kind): kind is Track.Kind => kind !== undefined),
      );
      return publishedKinds.has(Track.Kind.Audio) && publishedKinds.has(Track.Kind.Video);
    };

    const refreshRemoteTracks = () => {
      const nextTracks: RemoteTrackEntry[] = [];
      room.remoteParticipants.forEach((participant) => {
        participant.trackPublications.forEach((publication) => {
          if (!(publication.track instanceof RemoteTrack)) {
            return;
          }
          nextTracks.push({
            id: `${participant.identity}-${publication.trackSid}`,
            identity: participant.identity,
            track: publication.track,
            muted: publication.isMuted,
            kind: publication.track.kind,
            sid: publication.trackSid,
          });
        });
      });
      setRemoteTracks(nextTracks);
    };

    const stopLocalTracks = () => {
      Array.from(room.localParticipant.trackPublications.values())
        .map((publication) => publication.track)
        .filter((track): track is LocalTrack => track instanceof LocalTrack)
        .forEach((track) => track.stop());
    };

    const failReconcile = async (reason: unknown) => {
      await room.disconnect();
      if (cancelled) return;
      setStatus('error');
      setError(
        reason instanceof Error ? reason.message : '현재 토론의 미디어 상태를 적용하지 못했습니다.',
      );
    };

    const scheduleReconcile = () => {
      if (!shouldActivate || !hasPublishedMediaTracks()) return;
      if (reconcileTimer) {
        clearTimeout(reconcileTimer);
      }
      reconcileTimer = setTimeout(() => {
        void reconcileDebateRoomLiveKit(debateRoomId).catch(failReconcile);
      }, 200);
    };

    const waitForPublishPermission = async () => {
      const deadline = Date.now() + 2_000;
      while (!room.localParticipant.permissions?.canPublish) {
        if (cancelled || room.state === ConnectionState.Disconnected) {
          throw new Error('LiveKit 연결이 종료되었습니다.');
        }
        if (Date.now() >= deadline) {
          throw new Error('LiveKit 발행 권한을 적용하지 못했습니다.');
        }
        await new Promise((resolve) => setTimeout(resolve, 50));
      }
    };

    const ensurePublishedMediaTracks = async () => {
      const publishedKinds = new Set(
        Array.from(room.localParticipant.trackPublications.values())
          .map((publication) => publication.track?.kind)
          .filter((kind): kind is Track.Kind => kind !== undefined),
      );
      const needsAudio = !publishedKinds.has(Track.Kind.Audio);
      const needsVideo = !publishedKinds.has(Track.Kind.Video);
      if (!needsAudio && !needsVideo) {
        refreshLocalTracks();
        return;
      }

      const tracks = await createLocalTracks({
        audio: needsAudio,
        video: needsVideo,
      });
      try {
        if (cancelled || room.state !== ConnectionState.Connected) {
          throw new Error('LiveKit 연결이 종료되었습니다.');
        }
        for (const track of tracks) {
          await room.localParticipant.publishTrack(track);
        }
      } catch (reason) {
        tracks.forEach((track) => track.stop());
        throw reason;
      }
      refreshLocalTracks();
    };

    const activateParticipantMedia = () => {
      if (mediaActivationPromise) {
        return mediaActivationPromise;
      }
      const operation = (async () => {
        if (shouldActivate) {
          await activateDebateRoomLiveKitParticipant(debateRoomId);
        }
        await waitForPublishPermission();
        await ensurePublishedMediaTracks();
        if (shouldActivate) {
          await reconcileDebateRoomLiveKit(debateRoomId);
        }
      })();
      mediaActivationPromise = operation;
      operation.then(
        () => {
          if (mediaActivationPromise === operation) {
            mediaActivationPromise = undefined;
          }
        },
        () => {
          if (mediaActivationPromise === operation) {
            mediaActivationPromise = undefined;
          }
        },
      );
      return operation;
    };

    const connect = async () => {
      try {
        if (room.state !== ConnectionState.Disconnected) {
          await room.disconnect();
        }
        if (cancelled) return;

        const tokenData = await requestDebateRoomLiveKitToken(debateRoomId);
        if (cancelled) return;

        room.on(RoomEvent.Connected, () => {
          if (!canPublish) {
            setStatus('connected');
          }
        });
        room.on(RoomEvent.Disconnected, () => {
          setStatus('disconnected');
          setLocalTracks([]);
          setRemoteTracks([]);
        });
        room.on(RoomEvent.Reconnecting, () => {
          const muteOperations = Array.from(room.localParticipant.trackPublications.values())
            .map((publication) => publication.track)
            .filter((track): track is LocalTrack => track instanceof LocalTrack)
            .map((track) => track.mute());
          void Promise.all(muteOperations).catch(failReconcile);
          setStatus('connecting');
        });
        room.on(RoomEvent.Reconnected, () => {
          void (async () => {
            if (canPublish) {
              await activateParticipantMedia();
            }
            if (cancelled) return;
            setStatus('connected');
            refreshLocalTracks();
            refreshRemoteTracks();
          })().catch(failReconcile);
        });
        room.on(RoomEvent.ParticipantPermissionsChanged, (previousPermissions, participant) => {
          const currentCanPublish = participant.permissions?.canPublish === true;
          const publishPermissionChanged = previousPermissions?.canPublish !== currentCanPublish;
          if (
            !publishPermissionChanged ||
            !canPublish ||
            !currentCanPublish ||
            room.state !== ConnectionState.Connected ||
            hasPublishedMediaTracks()
          ) {
            return;
          }
          void activateParticipantMedia().catch(failReconcile);
        });
        room.on(RoomEvent.ParticipantDisconnected, (participant) => {
          setRemoteTracks((previous) =>
            previous.filter((track) => track.identity !== participant.identity),
          );
        });
        room.on(RoomEvent.TrackSubscribed, (track, publication, participant: RemoteParticipant) => {
          upsertRemoteTrack(track, publication, participant);
        });
        room.on(
          RoomEvent.TrackUnsubscribed,
          (_track, publication, participant: RemoteParticipant) => {
            const id = `${participant.identity}-${publication.trackSid}`;
            setRemoteTracks((previous) => previous.filter((track) => track.id !== id));
          },
        );
        room.on(RoomEvent.TrackMuted, (publication, participant) => {
          setRemoteTracks((previous) =>
            previous.map((track) =>
              track.id === `${participant.identity}-${publication.trackSid}`
                ? { ...track, muted: true }
                : track,
            ),
          );
        });
        room.on(RoomEvent.TrackUnmuted, (publication, participant) => {
          setRemoteTracks((previous) =>
            previous.map((track) =>
              track.id === `${participant.identity}-${publication.trackSid}`
                ? { ...track, muted: false }
                : track,
            ),
          );
        });
        room.on(RoomEvent.LocalTrackPublished, () => {
          refreshLocalTracks();
          scheduleReconcile();
        });
        room.on(RoomEvent.LocalTrackUnpublished, refreshLocalTracks);

        await room.connect(tokenData.serverUrl, tokenData.token);
        refreshRemoteTracks();

        if (canPublish) {
          await activateParticipantMedia();
        }
        if (!cancelled) {
          setStatus('connected');
        }
      } catch (reason) {
        if (cancelled) return;
        await room.disconnect();
        if (cancelled) return;
        setStatus('error');
        setError(reason instanceof Error ? reason.message : 'LiveKit 연결에 실패했습니다.');
      }
    };

    void connect();
    return () => {
      cancelled = true;
      if (reconcileTimer) {
        clearTimeout(reconcileTimer);
      }
      room.removeAllListeners();
      stopLocalTracks();
      void room.disconnect();
      setStatus('disconnected');
      setLocalTracks([]);
      setRemoteTracks([]);
    };
  }, [canPublish, debateRoomId, enabled, requiresActivation, retryCount, room]);

  return { room, status, localTracks, remoteTracks, error, retry };
}
