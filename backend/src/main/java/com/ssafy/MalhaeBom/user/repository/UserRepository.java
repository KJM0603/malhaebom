package com.ssafy.MalhaeBom.user.repository;

import com.ssafy.MalhaeBom.user.domain.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {
  Optional<User> findByKakaoId(Long kakaoId);
}
