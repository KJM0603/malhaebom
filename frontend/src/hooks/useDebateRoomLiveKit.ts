import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  ConnectionState,
  LocalTrack,
  RemoteTrack,
  Room,
  RoomEvent,
  type RemoteParticipant,
} from 'livekit-client';
import { requestDebateRoomLiveKitToken } from '../api/livekit';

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
}

export function useDebateRoomLiveKit(
  debateRoomId: number,
  { enabled, canPublish }: UseDebateRoomLiveKitOptions,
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

    const connect = async () => {
      try {
        if (room.state !== ConnectionState.Disconnected) {
          await room.disconnect();
        }
        if (cancelled) return;

        const tokenData = await requestDebateRoomLiveKitToken(debateRoomId);
        if (cancelled) return;

        room.on(RoomEvent.Connected, () => setStatus('connected'));
        room.on(RoomEvent.Disconnected, () => {
          setStatus('disconnected');
          setLocalTracks([]);
          setRemoteTracks([]);
        });
        room.on(RoomEvent.Reconnecting, () => setStatus('connecting'));
        room.on(RoomEvent.Reconnected, () => setStatus('connected'));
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
        room.on(RoomEvent.LocalTrackPublished, refreshLocalTracks);
        room.on(RoomEvent.LocalTrackUnpublished, refreshLocalTracks);

        await room.connect(tokenData.serverUrl, tokenData.token);
        room.remoteParticipants.forEach((participant) => {
          participant.trackPublications.forEach((publication) => {
            if (publication.track instanceof RemoteTrack) {
              upsertRemoteTrack(publication.track, publication, participant);
            }
          });
        });

        if (canPublish) {
          await room.localParticipant.enableCameraAndMicrophone();
          refreshLocalTracks();
        }
      } catch (reason) {
        if (cancelled) return;
        setStatus('error');
        setError(reason instanceof Error ? reason.message : 'LiveKit 연결에 실패했습니다.');
      }
    };

    void connect();
    return () => {
      cancelled = true;
      room.removeAllListeners();
      void room.disconnect();
      setStatus('disconnected');
      setLocalTracks([]);
      setRemoteTracks([]);
    };
  }, [canPublish, debateRoomId, enabled, retryCount, room]);

  return { room, status, localTracks, remoteTracks, error, retry };
}
