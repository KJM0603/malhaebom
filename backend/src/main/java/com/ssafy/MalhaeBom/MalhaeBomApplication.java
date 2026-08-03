package com.ssafy.MalhaeBom;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MalhaeBomApplication {

  /**
   * 호출·채팅·리포트 시각은 모두 LocalDateTime(오프셋 없는 벽시계)으로 만들어 그대로 JSON에 실린다. 브라우저는
   * 오프셋 없는 문자열을 로컬 시간으로 해석하므로, 컨테이너 기본 TZ(UTC)로 찍으면 화면에서 9시간 밀린다.
   * 배포 환경의 TZ 설정에 의존하지 않도록 JVM 기본 시간대를 KST로 못 박는다.
   */
  public static void main(String[] args) {
    TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));
    SpringApplication.run(MalhaeBomApplication.class, args);
  }
}
