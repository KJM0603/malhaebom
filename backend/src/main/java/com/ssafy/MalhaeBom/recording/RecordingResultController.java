package com.ssafy.MalhaeBom.recording;

import com.ssafy.MalhaeBom.common.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/backend/v1/debate-transcripts")
@RequiredArgsConstructor
public class RecordingResultController {
  private final RecordingResultService service;

  @PutMapping("/{transcriptId}/transcription")
  public ResponseEntity<ApiResponse<RecordingResultService.Result>> result(
      @org.springframework.web.bind.annotation.PathVariable Long transcriptId,
      @Valid @RequestBody RecordingResultRequest request) {
    RecordingResultService.Result applied = service.apply(
        new RecordingResultService.Result(transcriptId, request.recordingId(), request.attempt(),
            request.jobId(), request.status(), request.text(), request.failureCode(),
            request.language(), request.model()));
    return ResponseEntity.ok(ApiResponse.success(applied));
  }

  public record RecordingResultRequest(@NotBlank String recordingId, @Min(1) int attempt,
      @NotBlank String jobId, @NotBlank String status, String text, String failureCode,
      String language, String model) {}
}
