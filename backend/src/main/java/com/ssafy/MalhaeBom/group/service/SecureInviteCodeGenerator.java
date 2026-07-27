package com.ssafy.MalhaeBom.group.service;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

@Component
public class SecureInviteCodeGenerator implements InviteCodeGenerator {

    private static final String CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int CODE_LENGTH = 4;

    private final SecureRandom secureRandom = new SecureRandom();

    @Override
    public String generate() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int index = 0; index < CODE_LENGTH; index++) {
            int characterIndex = secureRandom.nextInt(CHARACTERS.length());
            code.append(CHARACTERS.charAt(characterIndex));
        }
        return code.toString();
    }
}
