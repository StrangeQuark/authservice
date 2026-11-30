package com.strangequark.authservice.config;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class JwtAuthenticationFilterErrorResponseTest {
    @Mock
    private JwtService jwtService;
    @Mock
    private UserDetailsService userDetailsService;
    @Mock
    private FilterChain filterChain;

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void malformedTokenReturnsUnauthorizedTest() throws Exception {
        when(jwtService.extractUsername("test-token", false)).thenThrow(new MalformedJwtException("private token detail"));
        Assertions.assertEquals(401, filter().getStatus());
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void expiredTokenRemainsUnauthorizedTest() throws Exception {
        when(jwtService.extractUsername("test-token", false)).thenThrow(new ExpiredJwtException(null, null, "expired"));
        Assertions.assertEquals(401, filter().getStatus());
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void authenticationInfrastructureFailureReturnsInternalErrorTest() throws Exception {
        when(jwtService.extractUsername("test-token", false)).thenReturn("test-user");
        when(userDetailsService.loadUserByUsername("test-user")).thenThrow(new InternalAuthenticationServiceException("private database detail"));
        MockHttpServletResponse response = filter();
        Assertions.assertEquals(500, response.getStatus());
        Assertions.assertFalse(response.getContentAsString().contains("private database detail"));
        verify(filterChain, never()).doFilter(any(), any());
    }

    private MockHttpServletResponse filter() throws Exception {
        SecurityContextHolder.clearContext();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/user/get-user-id");
        request.setServletPath("/api/auth/user/get-user-id");
        request.addHeader("Authorization", "Bearer test-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        new JwtAuthenticationFilter(jwtService, userDetailsService).doFilter(request, response, filterChain);
        return response;
    }
}
