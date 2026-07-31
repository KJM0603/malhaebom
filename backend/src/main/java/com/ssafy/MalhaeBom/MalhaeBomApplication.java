package com.ssafy.MalhaeBom;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MalhaeBomApplication {

  public static void main(String[] args) {
    SpringApplication.run(MalhaeBomApplication.class, args);
  }
}
