package com.strangequark.authservice.servicetests;

import com.strangequark.authservice.auth.AuthenticationService;
import com.strangequark.authservice.auth.RegistrationRequest;
import com.strangequark.authservice.user.UserRequest;
import com.strangequark.authservice.user.UserService;
import com.strangequark.authservice.utility.EmailType;
import com.strangequark.authservice.utility.EmailUtility;
import com.strangequark.authservice.utility.FileUtility;
import com.strangequark.authservice.utility.VaultUtility;
import com.strangequark.authservice.utility.VpnUtility;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;

public class DownstreamErrorResponseTest extends BaseServiceTest {
    @Autowired
    private UserService userService;
    @Autowired
    private AuthenticationService authenticationService;
    @MockitoBean
    private FileUtility fileUtility;
    @MockitoBean
    private VaultUtility vaultUtility;
    @MockitoBean
    private VpnUtility vpnUtility;
    @MockitoBean
    private EmailUtility emailUtility;

    @BeforeEach
    void setupUtilities() {
        ReflectionTestUtils.setField(userService, "fileserviceIntegration", true);
        ReflectionTestUtils.setField(userService, "vaultserviceIntegration", true);
        ReflectionTestUtils.setField(userService, "vpnserviceIntegration", true);
        ReflectionTestUtils.setField(authenticationService, "INVITE_ONLY", false);
        ReflectionTestUtils.setField(authenticationService, "emailserviceIntegration", true);
        when(fileUtility.deleteUserFromAllCollections(anyString(), anyString())).thenReturn(ResponseEntity.ok().build());
    }

    @Test
    void dependencyValidationPermissionAndConflictErrorsKeepTheirStatusesTest() {
        for(HttpStatus status : List.of(HttpStatus.BAD_REQUEST, HttpStatus.FORBIDDEN, HttpStatus.CONFLICT)) {
            doThrow(HttpClientErrorException.create(status, "rejected", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8))
                    .when(fileUtility).deleteUserFromAllCollections(anyString(), anyString());
            assertDeletionFailure(status.value());
        }
    }

    @Test
    void dependencyConnectionFailuresAndTemporaryOutagesReturnUnavailableTest() {
        List<RuntimeException> failures = List.of(new ResourceAccessException("unavailable"), serverFailure(HttpStatus.SERVICE_UNAVAILABLE), serverFailure(HttpStatus.GATEWAY_TIMEOUT));
        for(RuntimeException failure : failures) {
            doThrow(failure).when(fileUtility).deleteUserFromAllCollections(anyString(), anyString());
            assertDeletionFailure(503);
        }
    }

    @Test
    void unexpectedDependencyServerErrorReturnsBadGatewayTest() {
        when(fileUtility.deleteUserFromAllCollections(anyString(), anyString())).thenThrow(serverFailure(HttpStatus.INTERNAL_SERVER_ERROR));
        assertDeletionFailure(502);
    }

    @Test
    void rejectedInternalCredentialsReturnInternalErrorTest() {
        when(fileUtility.deleteUserFromAllCollections(anyString(), anyString()))
                .thenThrow(HttpClientErrorException.create(HttpStatus.UNAUTHORIZED, "unauthorized", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8));
        assertDeletionFailure(500);
    }

    @Test
    void registrationEmailCredentialRejectionReturnsInternalErrorTest() {
        for(HttpStatus status : List.of(HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN)) {
            doThrow(HttpClientErrorException.create(status, "rejected", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8))
                    .when(emailUtility).sendEmail(anyString(), eq(EmailType.REGISTER));
            assertRegistrationFailure(500);
        }
    }

    @Test
    void registrationEmailTemporaryOutageReturnsUnavailableTest() {
        when(emailUtility.sendEmail(anyString(), eq(EmailType.REGISTER))).thenThrow(serverFailure(HttpStatus.SERVICE_UNAVAILABLE));
        assertRegistrationFailure(503);
    }

    @Test
    void registrationEmailUnexpectedFailureReturnsBadGatewayTest() {
        when(emailUtility.sendEmail(anyString(), eq(EmailType.REGISTER))).thenThrow(serverFailure(HttpStatus.INTERNAL_SERVER_ERROR));
        assertRegistrationFailure(502);
    }

    @Test
    void localServiceConfigurationFailureReturnsInternalErrorTest() {
        when(emailUtility.sendEmail(anyString(), eq(EmailType.REGISTER))).thenThrow(new IllegalStateException("invalid internal service credentials"));
        assertRegistrationFailure(500);
    }

    private void assertDeletionFailure(int status) {
        UserRequest request = new UserRequest();
        request.setUsername(testUser.getUsername());
        request.setPassword("password");
        Assertions.assertEquals(status, userService.deleteUser(request).getStatusCode().value());
        Assertions.assertTrue(userRepository.findByUsername(testUser.getUsername()).isPresent());
    }

    private void assertRegistrationFailure(int status) {
        String username = "newUser-" + UUID.randomUUID();
        RegistrationRequest request = new RegistrationRequest(username, username + "@test.invalid", "password");
        ResponseStatusException exception = Assertions.assertThrows(ResponseStatusException.class,
                () -> authenticationService.register(request));

        Assertions.assertEquals(status, exception.getStatusCode().value());
        Assertions.assertFalse(userRepository.findByUsername(username).orElseThrow().isEnabled());
    }

    private HttpServerErrorException serverFailure(HttpStatus status) {
        return HttpServerErrorException.create(status, "upstream failure", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8);
    }
}
