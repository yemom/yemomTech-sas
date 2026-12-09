package com.YemomBizGrow.auth;

import com.YemomBizGrow.auth.dto.AuthSessionResponse;
import com.YemomBizGrow.auth.dto.LoginRequest;
import com.YemomBizGrow.auth.dto.SessionResult;
import com.YemomBizGrow.common.security.ClientIpResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression: the login endpoint must not trust a client-supplied
 * X-Forwarded-For header. Only ClientIpResolver may decide the client IP
 * (it honours the header solely from a trusted proxy), otherwise an attacker
 * could rotate X-Forwarded-For values to evade the per-IP login throttle.
 */
@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock private AuthService authService;
    @Mock private CookieService cookieService;

    private AuthController controller;

    @BeforeEach
    void setUp() {
        controller = new AuthController(authService, cookieService, new ClientIpResolver());
        when(authService.login(any(), anyString(), anyString())).thenReturn(
                new SessionResult(new AuthSessionResponse("t", "Bearer", 900, "csrf", null), "r", "csrf"));
    }

    @Test
    @DisplayName("spoofed X-Forwarded-For from an untrusted peer is ignored for login throttling")
    void spoofedForwardedForIsIgnored() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.50");               // direct client, not a proxy
        request.addHeader("X-Forwarded-For", "8.8.8.8");       // spoofed

        controller.login(new LoginRequest("a@example.et", "Password1!"), request, new MockHttpServletResponse());

        ArgumentCaptor<String> ip = ArgumentCaptor.forClass(String.class);
        verify(authService).login(any(), anyString(), ip.capture());
        assertThat(ip.getValue()).isEqualTo("203.0.113.50");
    }

    @Test
    @DisplayName("X-Forwarded-For is honoured when the peer is a trusted proxy")
    void forwardedForFromTrustedProxyIsUsed() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");                    // trusted local proxy
        request.addHeader("X-Forwarded-For", "196.188.12.34, 10.0.0.1");

        controller.login(new LoginRequest("a@example.et", "Password1!"), request, new MockHttpServletResponse());

        ArgumentCaptor<String> ip = ArgumentCaptor.forClass(String.class);
        verify(authService).login(any(), anyString(), ip.capture());
        assertThat(ip.getValue()).isEqualTo("196.188.12.34");
    }
}
