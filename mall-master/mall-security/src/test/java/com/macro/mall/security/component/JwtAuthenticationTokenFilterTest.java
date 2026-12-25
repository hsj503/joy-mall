package com.macro.mall.security.component;

import cn.hutool.jwt.JWTUtil;
import com.macro.mall.security.util.JwtTokenUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JwtAuthenticationTokenFilterTest {
    private final String key = UUID.randomUUID().toString();
    private final JwtTokenUtil tokens = new JwtTokenUtil();
    private final JwtAuthenticationTokenFilter filter = new JwtAuthenticationTokenFilter();
    private final UserDetailsService users = mock(UserDetailsService.class);
    private final UserDetails member = User.withUsername("member").password("unused").roles("MEMBER").build();

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        ReflectionTestUtils.setField(tokens, "secret", key);
        ReflectionTestUtils.setField(tokens, "expiration", 60L);
        ReflectionTestUtils.setField(tokens, "tokenHead", "Bearer ");
        ReflectionTestUtils.setField(filter, "jwtTokenUtil", tokens);
        ReflectionTestUtils.setField(filter, "userDetailsService", users);
        ReflectionTestUtils.setField(filter, "tokenHeader", "Authorization");
        ReflectionTestUtils.setField(filter, "tokenHead", "Bearer ");
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private Object authenticate(String token) throws Exception {
        var request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {});
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? null : auth.getPrincipal();
    }

    @Test
    void oneVerificationPerRequestAndNoCrossRequestUserCache() throws Exception {
        String token = tokens.generateToken(member);
        var disabled = User.withUserDetails(member).disabled(true).build();
        when(users.loadUserByUsername("member")).thenReturn(member, disabled);
        try (var jwt = mockStatic(JWTUtil.class, CALLS_REAL_METHODS)) {
            assertSame(member, authenticate(token));
            SecurityContextHolder.clearContext();
            assertNull(authenticate(token));
            jwt.verify(() -> JWTUtil.verify(eq(token), any(byte[].class)), times(2));
        }
        verify(users, times(2)).loadUserByUsername("member");
    }

    @Test
    void refreshReusesTheVerifiedPayloadAndRejectsAnExpiredToken() {
        String token = tokens.generateToken(member);
        try (var jwt = mockStatic(JWTUtil.class, CALLS_REAL_METHODS)) {
            String refreshed = tokens.refreshHeadToken("Bearer " + token);
            assertNotNull(refreshed);
            jwt.verify(() -> JWTUtil.verify(eq(token), any(byte[].class)));
            assertTrue(tokens.validateToken(refreshed, member));
        }
        ReflectionTestUtils.setField(tokens, "expiration", -60L);
        assertNull(tokens.refreshHeadToken("Bearer " + tokens.generateToken(member)));
    }

    @Test
    void expiredTokenCannotAuthenticateOrTriggerALookup() throws Exception {
        ReflectionTestUtils.setField(tokens, "expiration", -60L);
        String expired = tokens.generateToken(member);
        assertFalse(tokens.validateToken(expired, member));
        assertNull(authenticate(expired));
        verifyNoInteractions(users);
    }

    @Test
    void unmatchedSubjectOrInvalidSignatureDoesNotAuthenticate() throws Exception {
        var different = User.withUsername("other").password("unused").roles("MEMBER").build();
        when(users.loadUserByUsername("member")).thenReturn(different);
        String token = tokens.generateToken(member);
        assertTrue(tokens.validateToken(token, member));
        assertFalse(tokens.validateToken(token, different));
        assertNull(authenticate(token));
        ReflectionTestUtils.setField(tokens, "secret", UUID.randomUUID().toString());
        assertNull(authenticate(token));
        assertNull(authenticate("malformed"));
        verify(users).loadUserByUsername("member");
    }
}
