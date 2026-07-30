package com.ssafy.MalhaeBom.moderation.service;

import com.ssafy.MalhaeBom.moderation.domain.BannedWord;
import com.ssafy.MalhaeBom.moderation.repository.BannedWordRepository;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 채팅 등 사용자 입력의 욕설 키워드를 마스킹한다. 등록된 금칙어(banned)를 캐시해두고, 매칭되는 부분을 같은 길이의 '*'로 치환한다.
 */
@Component
public class BannedWordFilter {

  private final BannedWordRepository bannedWordRepository;
  private volatile List<String> cache;

  public BannedWordFilter(BannedWordRepository bannedWordRepository) {
    this.bannedWordRepository = bannedWordRepository;
  }

  public String filter(String content) {
    if (content == null || content.isBlank()) {
      return content;
    }

    String result = content;
    for (String word : bannedWords()) {
      result =
          Pattern.compile(Pattern.quote(word), Pattern.CASE_INSENSITIVE)
              .matcher(result)
              .replaceAll("*".repeat(word.length()));
    }
    return result;
  }

  /** 금칙어 목록을 최초 1회 로드해 캐시한다. */
  private List<String> bannedWords() {
    List<String> words = cache;
    if (words == null) {
      words =
          bannedWordRepository.findAll().stream()
              .map(BannedWord::getWord)
              .filter(Objects::nonNull)
              .filter(word -> !word.isBlank())
              .toList();
      cache = words;
    }
    return words;
  }
}
