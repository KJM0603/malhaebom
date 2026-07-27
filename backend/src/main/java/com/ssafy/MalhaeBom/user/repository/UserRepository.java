package com.ssafy.MalhaeBom.user.repository;

import com.ssafy.MalhaeBom.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {}
