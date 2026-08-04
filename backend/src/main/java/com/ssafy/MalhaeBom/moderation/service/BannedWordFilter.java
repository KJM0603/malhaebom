package com.ssafy.MalhaeBom.moderation.service;

import com.ssafy.MalhaeBom.moderation.domain.BannedWord;
import com.ssafy.MalhaeBom.moderation.repository.BannedWordRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 채팅 등 사용자 입력의 욕설 키워드를 마스킹한다. 등록된 금칙어(banned)를 하나의 패턴으로 컴파일해 캐시해두고,
 * 매칭되는 부분을 같은 길이의 '*'로 치환한다. 겹치는 금칙어는 긴 단어가 우선 매칭된다.
 */
@Component
public class BannedWordFilter {

  private final BannedWordRepository bannedWordRepository;
  private volatile Optional<Pattern> cache;

  public BannedWordFilter(BannedWordRepository bannedWordRepository) {
    this.bannedWordRepository = bannedWordRepository;
  }

  public String filter(String content) {
    if (content == null || content.isBlank()) {
      return content;
    }

    Pattern pattern = bannedWordPattern();
    if (pattern == null) {
      return content;
    }

    Matcher matcher = pattern.matcher(content);
    StringBuilder result = new StringBuilder();
    while (matcher.find()) {
      matcher.appendReplacement(result, "*".repeat(matcher.group().length()));
    }
    matcher.appendTail(result);
    return result.toString();
  }

  /** 금칙어 포함 여부를 검사한다. 방 제목처럼 마스킹 대신 거부해야 하는 입력에 사용한다. */
  public boolean containsBannedWord(String content) {
    if (content == null || content.isBlank()) {
      return false;
    }

    Pattern pattern = bannedWordPattern();
    return pattern != null && pattern.matcher(content).find();
  }

  /** 금칙어 목록을 최초 1회 로드해 하나의 패턴으로 컴파일해 캐시한다. 금칙어가 없으면 null 을 반환한다. */
  private Pattern bannedWordPattern() {
    Optional<Pattern> pattern = cache;
    if (pattern == null) {
      List<String> words =
          bannedWordRepository.findAll().stream()
              .map(BannedWord::getWord)
              .filter(Objects::nonNull)
              .filter(word -> !word.isBlank())
              .sorted(Comparator.comparingInt(String::length).reversed())
              .toList();
      pattern =
          words.isEmpty()
              ? Optional.empty()
              : Optional.of(
                  Pattern.compile(
                      words.stream().map(Pattern::quote).collect(Collectors.joining("|")),
                      Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
      cache = pattern;
    }
    return pattern.orElse(null);
  }
}
