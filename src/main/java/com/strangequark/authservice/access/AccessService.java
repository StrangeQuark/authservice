package com.strangequark.authservice.access;

import com.strangequark.authservice.auth.AuthenticationResponse;
import com.strangequark.authservice.config.JwtService;
import com.strangequark.authservice.error.ErrorResponse;
import com.strangequark.authservice.user.User;
import com.strangequark.authservice.user.UserRepository;
import com.strangequark.authservice.utility.TelemetryUtility;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import java.util.Map;


/**
 * {@link Service} for serving access tokens
 */
@Service
public class AccessService {
    /**
     * {@link Logger} for writing {@link AccessService} application logs
     */
    private static final Logger LOGGER = LoggerFactory.getLogger(AccessService.class);

    /**
     * {@link UserRepository} for fetching {@link User} from the database
     */
    private final UserRepository userRepository;

    /**
     * {@link JwtService} for generating a JWT token to return with the registration response
     */
    private final JwtService jwtService;

    /**
     * {@link TelemetryUtility} for sending telemetry events to the Kafka
     */
    @Autowired
    TelemetryUtility telemetryUtility;

    /**
     * Constructs a new {@code AccessService} with the given dependencies.
     *
     * @param userRepository {@link UserRepository} for fetching {@link User} from the database
     * @param jwtService     {@link JwtService} for generating a JWT access token
     */
    public AccessService(UserRepository userRepository, JwtService jwtService) {
        this.userRepository = userRepository;
        this.jwtService = jwtService;
    }

    /**
     * Business logic checking refresh token, and returning an access token if successful
     * @return {@link ResponseEntity} with a {@link AuthenticationResponse} if successful, otherwise return with an {@link ErrorResponse}
     */
    @Transactional
    public ResponseEntity<?> serveAccessToken() {
        LOGGER.info("Attempting to serve access token");

        try {
            String refreshToken = getRefreshToken();

            //Get the user, throw an exception if the username is not found
            User user = userRepository.findByUsernameForUpdate(jwtService.extractUsername(refreshToken, true))
                    .orElseThrow(() -> new UsernameNotFoundException("User not found"));

            //Verify the refresh token against the User's refresh token
            if(user.getRefreshToken() == null || !user.getRefreshToken().equals(refreshToken))
                        throw new BadCredentialsException("Refresh token is invalid");

            //Create JWT tokens to authenticate the user
            String newRefreshToken = jwtService.generateToken(user, true);
            String accessToken = jwtService.generateToken(user, false);

            user.setRefreshToken(newRefreshToken);
            userRepository.save(user);
            // Send a telemetry event for user access token
            telemetryUtility.sendTelemetryEvent("user-access", Map.of("userId", user.getId()));

            //Return a 200 response with the jwtToken
            LOGGER.info("Access token successfully served");
            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, jwtService.buildTokenCookie("refresh_token", newRefreshToken, true).toString())
                    .header(HttpHeaders.SET_COOKIE, jwtService.buildTokenCookie("access_token", accessToken, false).toString())
                    .body(new AuthenticationResponse(accessToken));
        } catch(AuthenticationException | JwtException ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to serve access token: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(401).body(new ErrorResponse(ex.getMessage()));
        } catch(Exception ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to serve access token: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(500).body(new ErrorResponse("Failed to serve access token"));
        }
    }

    @Transactional
    public ResponseEntity<?> logout() {
        LOGGER.info("Attempting to logout user");

        try {
            String refreshToken = getRefreshToken();
            User user = userRepository.findByUsernameForUpdate(jwtService.extractUsername(refreshToken, true))
                    .orElseThrow(() -> new UsernameNotFoundException("User not found"));

            if(user.getRefreshToken() != null && user.getRefreshToken().equals(refreshToken)) {
                user.setRefreshToken(null);
                userRepository.save(user);
            }
        } catch(AuthenticationException | JwtException ex) {
            LOGGER.error("Failed to logout user: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
        } catch(Exception ex) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            LOGGER.error("Failed to logout user: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            return ResponseEntity.status(500)
                    .header(HttpHeaders.SET_COOKIE, jwtService.clearTokenCookie("refresh_token").toString())
                    .header(HttpHeaders.SET_COOKIE, jwtService.clearTokenCookie("access_token").toString())
                    .body(new ErrorResponse("Failed to logout user"));
        }

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, jwtService.clearTokenCookie("refresh_token").toString())
                .header(HttpHeaders.SET_COOKIE, jwtService.clearTokenCookie("access_token").toString())
                .body(new AuthenticationResponse());
    }

    private String getRefreshToken() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if(attributes == null)
            throw new IllegalStateException("No request context available");
        HttpServletRequest request = attributes.getRequest();
        String authorizationHeader = request.getHeader("Authorization");

        if(authorizationHeader != null && authorizationHeader.startsWith("Bearer ") && !authorizationHeader.substring(7).isBlank())
            return authorizationHeader.substring(7);

        if(request.getCookies() != null) {
            for(Cookie cookie : request.getCookies()) {
                if(cookie.getName().equals("refresh_token") && !cookie.getValue().isBlank())
                    return cookie.getValue();
            }
        }

        throw new BadCredentialsException("Refresh token was not found");
    }
}
