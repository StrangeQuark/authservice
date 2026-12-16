package com.strangequark.authservice.servicetests;

import com.strangequark.authservice.auth.AuthenticationRequest;
import com.strangequark.authservice.auth.AuthenticationService;
import com.strangequark.authservice.auth.RegistrationRequest;
import com.strangequark.authservice.utility.EmailType;
import com.strangequark.authservice.utility.EmailUtility;
import com.strangequark.authservice.user.User;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class AuthenticationServiceTest extends BaseServiceTest{
    @Autowired
    private AuthenticationService authenticationService;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @MockitoBean
    private EmailUtility emailUtility;

    @BeforeEach
    void setupEmailUtility() {
        ReflectionTestUtils.setField(authenticationService, "INVITE_ONLY", false);
        ReflectionTestUtils.setField(authenticationService, "emailserviceIntegration", true);
        when(emailUtility.sendEmail(anyString(), eq(EmailType.REGISTER))).thenReturn(ResponseEntity.ok().build());
    }

    @Test
    void registerTest() {
        RegistrationRequest request = new RegistrationRequest("registerTestUser", "registerTest@test.com", "registerPassword");

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            ResponseEntity<?> response = authenticationService.register(request);
            Assertions.assertEquals(200, response.getStatusCode().value());
            verify(emailUtility, never()).sendEmail(request.getEmail(), EmailType.REGISTER);
        });

        verify(emailUtility).sendEmail(request.getEmail(), EmailType.REGISTER);
        User user = userRepository.findByUsername(request.getUsername()).orElseThrow();
        Assertions.assertFalse(user.isEnabled());
    }

    @Test
    void registerDoesNotSendEmailOnRollbackTest() {
        RegistrationRequest request = new RegistrationRequest("rolledBackUser", "rolledBack@test.com", "registerPassword");

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            Assertions.assertEquals(200, authenticationService.register(request).getStatusCode().value());
            status.setRollbackOnly();
        });

        verify(emailUtility, never()).sendEmail(request.getEmail(), EmailType.REGISTER);
        Assertions.assertTrue(userRepository.findByUsername(request.getUsername()).isEmpty());
    }

    @Test
    void registerWhenEmailServiceFailsTest() {
        when(emailUtility.sendEmail(anyString(), eq(EmailType.REGISTER)))
                .thenThrow(new ResourceAccessException("Email service unavailable"));

        RegistrationRequest request = new RegistrationRequest("failedRegisterUser", "failedRegister@test.com", "registerPassword");

        ResponseStatusException exception = Assertions.assertThrows(ResponseStatusException.class,
                () -> authenticationService.register(request));

        Assertions.assertEquals(503, exception.getStatusCode().value());
        Assertions.assertFalse(userRepository.findByUsername(request.getUsername()).orElseThrow().isEnabled());
    }

    @Test
    void registerWithoutEmailServiceTest() {
        ReflectionTestUtils.setField(authenticationService, "emailserviceIntegration", false);

        RegistrationRequest request = new RegistrationRequest("registerWithoutEmail", "registerWithoutEmail@test.com", "registerPassword");

        ResponseEntity<?> response = authenticationService.register(request);

        Assertions.assertEquals(200, response.getStatusCode().value());
        Assertions.assertTrue(userRepository.findByUsername(request.getUsername()).get().isEnabled());
        verify(emailUtility, never()).sendEmail(anyString(), eq(EmailType.REGISTER));
    }

    @Test
    void authenticateTest() {
        AuthenticationRequest request = new AuthenticationRequest("testUser", "password");

        ResponseEntity<?> response =  authenticationService.authenticate(request);

        Assertions.assertEquals(200, response.getStatusCode().value());
        Assertions.assertNotNull(response.getHeaders().getFirst("Set-Cookie"));
        Assertions.assertTrue(response.getHeaders().getFirst("Set-Cookie").contains("refresh_token="));
        Assertions.assertTrue(response.getHeaders().getFirst("Set-Cookie").contains("HttpOnly"));
    }
}
