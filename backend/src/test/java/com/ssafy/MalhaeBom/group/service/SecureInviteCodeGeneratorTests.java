package com.ssafy.MalhaeBom.group.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SecureInviteCodeGeneratorTests {

    private final SecureInviteCodeGenerator generator = new SecureInviteCodeGenerator();

    @Test
    void generatesFourUppercaseAlphaNumericCharacters() {
        for (int count = 0; count < 100; count++) {
            assertThat(generator.generate()).matches("[A-Z0-9]{4}");
        }
    }
}
