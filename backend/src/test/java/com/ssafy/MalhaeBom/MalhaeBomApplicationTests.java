package com.ssafy.MalhaeBom;

import com.ssafy.MalhaeBom.config.TestRedisRepositoryConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(TestRedisRepositoryConfig.class)
class MalhaeBomApplicationTests {

  @Test
  void contextLoads() {}
}
