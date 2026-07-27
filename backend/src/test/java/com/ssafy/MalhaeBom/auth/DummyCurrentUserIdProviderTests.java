package com.ssafy.MalhaeBom.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.MalhaeBom.common.exception.BusinessException;
import com.ssafy.MalhaeBom.common.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class DummyCurrentUserIdProviderTests {

    @Test
    void readsUserIdFromDevelopmentHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(DummyCurrentUserIdProvider.USER_ID_HEADER, "42");

        assertThat(new DummyCurrentUserIdProvider(request).currentUserId()).isEqualTo(42L);
    }

    @Test
    void rejectsMissingHeader() {
        DummyCurrentUserIdProvider provider =
                new DummyCurrentUserIdProvider(new MockHttpServletRequest());

        assertThatThrownBy(provider::currentUserId)
                .isInstanceOfSatisfying(BusinessException.class, exception ->
                        assertThat(exception.errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
    }
}
