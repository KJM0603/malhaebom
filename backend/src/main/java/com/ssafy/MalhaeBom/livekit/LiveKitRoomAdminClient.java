package com.ssafy.MalhaeBom.livekit;

import java.util.List;
import livekit.LivekitModels;

/** LiveKit Room Service의 미디어 제어 경계. */
public interface LiveKitRoomAdminClient {

  List<LivekitModels.ParticipantInfo> listParticipants(String roomName);

  boolean mutePublishedTrack(String roomName, String identity, String trackSid, boolean muted);

  boolean updateParticipantPermission(String roomName, String identity, boolean canPublish);
}
