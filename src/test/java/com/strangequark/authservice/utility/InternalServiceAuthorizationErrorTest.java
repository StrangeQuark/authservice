package com.strangequark.authservice.utility;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class InternalServiceAuthorizationErrorTest {
    @Mock
    private RestTemplate restTemplate;
    @InjectMocks
    private VaultUtility vaultUtility;
    @InjectMocks
    private VpnUtility vpnUtility;

    @Test
    void vaultRejectingAuthServiceCredentialsIsInternalFailureTest() {
        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class)))
                .thenThrow(clientFailure(HttpStatus.FORBIDDEN));
        Assertions.assertThrows(IllegalStateException.class, () -> vaultUtility.deleteUserFromAllServices("test-user", "test-token"));
    }

    @Test
    void vpnRejectingAuthServiceCredentialsIsInternalFailureTest() {
        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class)))
                .thenThrow(clientFailure(HttpStatus.UNAUTHORIZED));
        Assertions.assertThrows(IllegalStateException.class, () -> vpnUtility.revokeUserDevices(UUID.randomUUID(), "test-token"));
    }

    @Test
    void vaultBusinessConflictPropagatesTest() {
        HttpClientErrorException conflict = clientFailure(HttpStatus.CONFLICT);
        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class))).thenThrow(conflict);
        Assertions.assertSame(conflict, Assertions.assertThrows(HttpClientErrorException.class,
                () -> vaultUtility.deleteUserFromAllServices("test-user", "test-token")));
    }

    @Test
    void vpnTemporaryOutagePropagatesTest() {
        HttpServerErrorException unavailable = HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "unavailable", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8);
        when(restTemplate.exchange(anyString(), eq(HttpMethod.POST), any(), eq(String.class))).thenThrow(unavailable);
        Assertions.assertSame(unavailable, Assertions.assertThrows(HttpServerErrorException.class,
                () -> vpnUtility.revokeUserDevices(UUID.randomUUID(), "test-token")));
    }

    private HttpClientErrorException clientFailure(HttpStatus status) {
        return HttpClientErrorException.create(status, "rejected", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8);
    }
}
