package com.strangequark.authservice.utility;

import com.strangequark.authservice.config.JwtService;
import com.strangequark.authservice.serviceaccount.ServiceAccount;
import com.strangequark.authservice.serviceaccount.ServiceAccountRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class AuthUtilityErrorResponseTest {
    @Mock
    private ServiceAccountRepository serviceAccountRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtService jwtService;
    @InjectMocks
    private AuthUtility authUtility;

    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(authUtility, "SERVICE_SECRET_AUTH", "test-secret");
    }

    @Test
    void missingInternalServiceAccountIsConfigurationFailureTest() {
        when(serviceAccountRepository.findByClientId("auth")).thenReturn(Optional.empty());
        Assertions.assertThrows(IllegalStateException.class, () -> authUtility.authenticateServiceAccount());
    }

    @Test
    void emptyGeneratedTokenIsRejectedTest() {
        ServiceAccount account = new ServiceAccount();
        account.setClientId("auth");
        account.setClientPassword("encoded-secret");
        when(serviceAccountRepository.findByClientId("auth")).thenReturn(Optional.of(account));
        when(passwordEncoder.matches("test-secret", "encoded-secret")).thenReturn(true);
        when(jwtService.generateServiceAccountToken(account, false)).thenReturn(null);
        Assertions.assertThrows(IllegalStateException.class, () -> authUtility.authenticateServiceAccount());
    }

    @Test
    void databaseFailurePropagatesInsteadOfReturningNullTest() {
        when(serviceAccountRepository.findByClientId("auth")).thenThrow(new DataAccessResourceFailureException("database unavailable"));
        Assertions.assertThrows(DataAccessResourceFailureException.class, () -> authUtility.authenticateServiceAccount());
    }
}
