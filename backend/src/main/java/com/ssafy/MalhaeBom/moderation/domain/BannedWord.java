package com.ssafy.MalhaeBom.moderation.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "banned")
public class BannedWord {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "banned_id")
  private Long id;

  @Column(name = "banned_word", length = 30)
  private String word;
}
