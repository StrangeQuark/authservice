package com.strangequark.authservice.servicetests;

import com.strangequark.authservice.access.AccessService;
import com.strangequark.authservice.auth.AuthenticationRequest;
import com.strangequark.authservice.auth.AuthenticationService;
import com.strangequark.authservice.authorization.RoleAuthorizationRequest;
import com.strangequark.authservice.authorization.RoleAuthorizationService;
import com.strangequark.authservice.error.ErrorResponse;
import com.strangequark.authservice.invitation.InvitationRequest;
import com.strangequark.authservice.invitation.InvitationResponse;
import com.strangequark.authservice.invitation.InvitationService;
import com.strangequark.authservice.serviceaccount.ServiceAccountRepository;
import com.strangequark.authservice.serviceaccount.ServiceAccountRequest;
import com.strangequark.authservice.serviceaccount.ServiceAccountService;
import com.strangequark.authservice.user.Role;
import com.strangequark.authservice.user.UserRepository;
import com.strangequark.authservice.user.UserRequest;
import com.strangequark.authservice.user.UserResponse;
import com.strangequark.authservice.user.UserService;
import com.strangequark.authservice.utility.EmailType;
import com.strangequark.authservice.utility.EmailUtility;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;

public class AuthErrorResponseTest extends BaseServiceTest {
    @Autowired
    private UserService userService;
    @Autowired
    private AuthenticationService authenticationService;
    @Autowired
    private ServiceAccountService serviceAccountService;
    @Autowired
    private AccessService accessService;
    @Autowired
    private InvitationService invitationService;
    @Autowired
    private RoleAuthorizationService roleAuthorizationService;
    @MockitoSpyBean
    private UserRepository userRepository;
    @MockitoSpyBean
    private ServiceAccountRepository serviceAccountRepository;
    @MockitoBean
    private EmailUtility emailUtility;

    @BeforeEach
    void setupErrorResponses() {
        ReflectionTestUtils.setField(authenticationService, "INVITE_ONLY", false);
        ReflectionTestUtils.setField(userService, "emailserviceIntegration", true);
        ReflectionTestUtils.setField(invitationService, "emailserviceIntegration", true);
    }

    @Test
    void missingUserLookupsReturnNotFoundTest() {
        List<ResponseEntity<?>> responses = List.of(
                userService.getUserId("missing-user"),
                userService.searchUsers("missing-user"),
                userService.getAdminUser("missing-user")
        );

        for(ResponseEntity<?> response : responses)
            Assertions.assertEquals(404, response.getStatusCode().value());
    }

    @Test
    void invalidLookupInputsReturnBadRequestTest() {
        List<ResponseEntity<?>> responses = List.of(
                userService.getUserId(" "), userService.searchUsers(null),
                userService.getAdminUser(""), userService.getUserDetailsByIds(null)
        );

        for(ResponseEntity<?> response : responses)
            Assertions.assertEquals(400, response.getStatusCode().value());
    }

    @Test
    void lookupDatabaseFailureReturnsGenericInternalErrorTest() {
        when(userRepository.findByUsername("private-user"))
                .thenThrow(new DataAccessResourceFailureException("private database detail"));

        ResponseEntity<?> response = userService.getUserId("private-user");

        Assertions.assertEquals(500, response.getStatusCode().value());
        Assertions.assertEquals("Failed to fetch user id", ((ErrorResponse) response.getBody()).getErrorMessage());
    }

    @Test
    void forbiddenRoleChangeDoesNotModifyUserTest() {
        UserRequest request = new UserRequest();
        request.setUsername(testUser.getUsername());
        request.setNewRole(Role.ADMIN);

        ResponseEntity<?> response = userService.updateRole(request);

        Assertions.assertEquals(403, response.getStatusCode().value());
        Assertions.assertEquals(Role.USER, userRepository.findByUsername(testUser.getUsername()).orElseThrow().getRole());
    }

    @Test
    void duplicateUsernameAndEmailReturnConflictTest() {
        UserRequest username = new UserRequest();
        username.setPassword("password");
        username.setNewUsername(testUser.getUsername());
        UserRequest email = new UserRequest();
        email.setPassword("password");
        email.setNewEmail(testUser.getEmail());

        Assertions.assertEquals(409, userService.updateUsername(username).getStatusCode().value());
        Assertions.assertEquals(409, userService.updateEmail(email).getStatusCode().value());
    }

    @Test
    void incorrectCurrentPasswordReturnsUnauthorizedTest() {
        UserRequest request = new UserRequest();
        request.setPassword("incorrect-password");
        request.setNewPassword("new-password");

        Assertions.assertEquals(401, userService.updatePassword(request).getStatusCode().value());
        Assertions.assertTrue(passwordEncoder.matches("password", userRepository.findByUsername(testUser.getUsername()).orElseThrow().getPassword()));
    }

    @Test
    void invalidLoginCredentialsRemainUnauthorizedTest() {
        Assertions.assertEquals(401, authenticationService.authenticate(new AuthenticationRequest("missing-user", "password")).getStatusCode().value());
        Assertions.assertEquals(401, authenticationService.authenticate(new AuthenticationRequest(testUser.getUsername(), "wrong-password")).getStatusCode().value());
        Assertions.assertEquals(401, serviceAccountService.authenticate(new ServiceAccountRequest("missing-client", "password")).getStatusCode().value());
    }

    @Test
    void missingAuthenticationInputsReturnBadRequestTest() {
        Assertions.assertEquals(400, authenticationService.authenticate(null).getStatusCode().value());
        Assertions.assertEquals(400, authenticationService.register(null).getStatusCode().value());
        Assertions.assertEquals(400, serviceAccountService.authenticate(null).getStatusCode().value());
    }

    @Test
    void loginDatabaseFailureIsNotReportedAsInvalidCredentialsTest() {
        when(userRepository.findByUsername(testUser.getUsername()))
                .thenThrow(new DataAccessResourceFailureException("private database detail"));

        ResponseEntity<?> response = authenticationService.authenticate(new AuthenticationRequest(testUser.getUsername(), "password"));

        Assertions.assertEquals(500, response.getStatusCode().value());
        Assertions.assertFalse(((ErrorResponse) response.getBody()).getErrorMessage().contains("private database detail"));
    }

    @Test
    void serviceAccountDatabaseFailureIsNotReportedAsInvalidCredentialsTest() {
        when(serviceAccountRepository.findByClientId("auth"))
                .thenThrow(new DataAccessResourceFailureException("private database detail"));

        ResponseEntity<?> response = serviceAccountService.authenticate(new ServiceAccountRequest("auth", "password"));

        Assertions.assertEquals(500, response.getStatusCode().value());
        Assertions.assertEquals("Failed to authenticate service account", ((ErrorResponse) response.getBody()).getErrorMessage());
    }

    @Test
    void missingAndMalformedRefreshTokensReturnUnauthorizedTest() {
        refreshRequest(null);
        Assertions.assertEquals(401, accessService.serveAccessToken().getStatusCode().value());
        refreshRequest("not-a-jwt");
        Assertions.assertEquals(401, accessService.serveAccessToken().getStatusCode().value());
    }

    @Test
    void refreshAndLogoutDatabaseFailuresReturnInternalErrorTest() {
        refreshRequest(testUser.getRefreshToken());
        doThrow(new DataAccessResourceFailureException("private database detail"))
                .when(userRepository).findByUsernameForUpdate(testUser.getUsername());

        Assertions.assertEquals(500, accessService.serveAccessToken().getStatusCode().value());
        ResponseEntity<?> logout = accessService.logout();
        Assertions.assertEquals(500, logout.getStatusCode().value());
        Assertions.assertTrue(logout.getHeaders().get(HttpHeaders.SET_COOKIE).stream().anyMatch(cookie -> cookie.contains("refresh_token=") && cookie.contains("Max-Age=0")));
        Assertions.assertEquals("Failed to logout user", ((ErrorResponse) logout.getBody()).getErrorMessage());
    }

    @Test
    void logoutWithInvalidSessionStillClearsCookiesTest() {
        refreshRequest("not-a-jwt");

        ResponseEntity<?> response = accessService.logout();

        Assertions.assertEquals(200, response.getStatusCode().value());
        Assertions.assertTrue(response.getHeaders().get(HttpHeaders.SET_COOKIE).stream().anyMatch(cookie -> cookie.contains("refresh_token=") && cookie.contains("Max-Age=0")));
    }

    @Test
    void roleAuthorizationMissingAndDuplicateMappingsHaveDistinctStatusesTest() {
        RoleAuthorizationRequest request = new RoleAuthorizationRequest();
        request.setRole(Role.USER);
        request.setAuthorization("MISSING_AUTHORIZATION");
        Assertions.assertEquals(404, roleAuthorizationService.addRoleAuthorization(request).getStatusCode().value());
        request.setAuthorization("AUTH_API_ACCESS");
        Assertions.assertEquals(409, roleAuthorizationService.addRoleAuthorization(request).getStatusCode().value());
    }

    @Test
    void missingInvitationAndInvalidInputHaveDistinctStatusesTest() {
        Assertions.assertEquals(404, invitationService.deleteInvitation(UUID.randomUUID()).getStatusCode().value());
        Assertions.assertEquals(400, invitationService.createInvitation(null).getStatusCode().value());
    }

    @Test
    void invitationEmailFailureStillReturnsUsableInvitationTest() {
        when(emailUtility.sendInviteEmail(anyString(), anyString()))
                .thenThrow(new ResourceAccessException("Email unavailable"));
        InvitationRequest request = new InvitationRequest();
        request.setEmail("invited@test.invalid");

        ResponseEntity<?> response = invitationService.createInvitation(request);

        Assertions.assertEquals(200, response.getStatusCode().value());
        InvitationResponse invitation = (InvitationResponse) response.getBody();
        Assertions.assertNotNull(invitation.getToken());
        Assertions.assertTrue(invitationRepository.findById(invitation.getId()).isPresent());
    }

    @Test
    void passwordResetResponseDoesNotRevealWhetherAccountExistsTest() {
        UserRequest missing = new UserRequest();
        missing.setEmail("missing@test.invalid");
        UserRequest existing = new UserRequest();
        existing.setEmail(testUser.getEmail());

        ResponseEntity<?> first = userService.sendPasswordResetEmail(missing);
        ResponseEntity<?> second = userService.sendPasswordResetEmail(existing);

        Assertions.assertEquals(200, first.getStatusCode().value());
        Assertions.assertEquals(200, second.getStatusCode().value());
        Assertions.assertEquals(((UserResponse) first.getBody()).getMessage(), ((UserResponse) second.getBody()).getMessage());
    }

    private void refreshRequest(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if(token != null)
            request.setCookies(new Cookie("refresh_token", token));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }
}
