package com.ssafy.MalhaeBom.moderation.repository;

import com.ssafy.MalhaeBom.moderation.domain.BannedWord;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BannedWordRepository extends JpaRepository<BannedWord, Long> {}
