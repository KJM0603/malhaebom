import { useCallback, useEffect, useRef, useState } from 'react';

export type MediaDeviceCheckStatus =
  'idle' | 'requesting' | 'ready' | 'denied' | 'unavailable' | 'error';

interface MediaDeviceCheckState {
  status: MediaDeviceCheckStatus;
  stream: MediaStream | null;
  cameraEnabled: boolean;
  microphoneEnabled: boolean;
  micLevel: number;
  message: string;
}

const initialState: MediaDeviceCheckState = {
  status: 'idle',
  stream: null,
  cameraEnabled: true,
  microphoneEnabled: true,
  micLevel: 0,
  message: '카메라와 마이크를 확인해 주세요.',
};

function getMediaErrorState(error: unknown): Pick<MediaDeviceCheckState, 'status' | 'message'> {
  if (!(error instanceof DOMException)) {
    return {
      status: 'error',
      message: '장치를 확인하는 중 문제가 생겼어요. 다시 시도해 주세요.',
    };
  }

  if (error.name === 'NotAllowedError' || error.name === 'SecurityError') {
    return {
      status: 'denied',
      message: '브라우저에서 카메라와 마이크 권한을 허용해야 입장할 수 있어요.',
    };
  }

  if (error.name === 'NotFoundError' || error.name === 'OverconstrainedError') {
    return {
      status: 'unavailable',
      message: '사용 가능한 카메라 또는 마이크를 찾지 못했어요.',
    };
  }

  if (error.name === 'NotReadableError' || error.name === 'AbortError') {
    return {
      status: 'error',
      message: '다른 앱이 장치를 사용 중일 수 있어요. 확인 후 다시 시도해 주세요.',
    };
  }

  return {
    status: 'error',
    message: '장치를 확인하는 중 문제가 생겼어요. 다시 시도해 주세요.',
  };
}

export function useMediaDeviceCheck() {
  const [state, setState] = useState<MediaDeviceCheckState>(initialState);
  const streamRef = useRef<MediaStream | null>(null);
  const audioContextRef = useRef<AudioContext | null>(null);
  const animationFrameRef = useRef<number | null>(null);

  const stopMeter = useCallback(() => {
    if (animationFrameRef.current !== null) {
      window.cancelAnimationFrame(animationFrameRef.current);
      animationFrameRef.current = null;
    }

    void audioContextRef.current?.close();
    audioContextRef.current = null;
  }, []);

  const stopStream = useCallback(() => {
    streamRef.current?.getTracks().forEach((track) => track.stop());
    streamRef.current = null;
  }, []);

  const cleanup = useCallback(() => {
    stopMeter();
    stopStream();
  }, [stopMeter, stopStream]);

  const startMeter = useCallback(
    (stream: MediaStream) => {
      stopMeter();

      const AudioContextClass = window.AudioContext || window.webkitAudioContext;
      if (!AudioContextClass) {
        return;
      }

      const audioContext = new AudioContextClass();
      const source = audioContext.createMediaStreamSource(stream);
      const analyser = audioContext.createAnalyser();

      analyser.fftSize = 512;
      const samples = new Uint8Array(analyser.fftSize);
      source.connect(analyser);
      audioContextRef.current = audioContext;

      const updateLevel = () => {
        analyser.getByteTimeDomainData(samples);

        let sum = 0;
        samples.forEach((sample) => {
          const centeredSample = sample - 128;
          sum += centeredSample * centeredSample;
        });

        const rms = Math.sqrt(sum / samples.length);
        const nextLevel = Math.min(100, Math.round((rms / 48) * 100));

        setState((prev) => ({ ...prev, micLevel: prev.microphoneEnabled ? nextLevel : 0 }));
        animationFrameRef.current = window.requestAnimationFrame(updateLevel);
      };

      updateLevel();
    },
    [stopMeter],
  );

  const requestDevices = useCallback(async () => {
    if (!navigator.mediaDevices?.getUserMedia) {
      setState({
        ...initialState,
        status: 'unavailable',
        message: '현재 브라우저에서는 카메라와 마이크 확인을 지원하지 않아요.',
      });
      return;
    }

    cleanup();
    setState({
      ...initialState,
      status: 'requesting',
      message: '브라우저 권한 요청을 확인해 주세요.',
    });

    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: true,
        audio: true,
      });

      streamRef.current = stream;
      setState({
        status: 'ready',
        stream,
        cameraEnabled: true,
        microphoneEnabled: true,
        micLevel: 0,
        message: '카메라와 마이크가 정상적으로 연결됐어요.',
      });
      startMeter(stream);
    } catch (error) {
      const errorState = getMediaErrorState(error);
      setState({
        ...initialState,
        ...errorState,
        cameraEnabled: false,
        microphoneEnabled: false,
      });
    }
  }, [cleanup, startMeter]);

  const toggleCamera = useCallback(() => {
    setState((prev) => {
      const nextEnabled = !prev.cameraEnabled;
      streamRef.current?.getVideoTracks().forEach((track) => {
        track.enabled = nextEnabled;
      });

      return { ...prev, cameraEnabled: nextEnabled };
    });
  }, []);

  const toggleMicrophone = useCallback(() => {
    setState((prev) => {
      const nextEnabled = !prev.microphoneEnabled;
      streamRef.current?.getAudioTracks().forEach((track) => {
        track.enabled = nextEnabled;
      });

      return { ...prev, microphoneEnabled: nextEnabled, micLevel: nextEnabled ? prev.micLevel : 0 };
    });
  }, []);

  useEffect(() => cleanup, [cleanup]);

  return {
    ...state,
    isChecking: state.status === 'requesting',
    isReady: state.status === 'ready',
    requestDevices,
    toggleCamera,
    toggleMicrophone,
    cleanup,
  };
}
