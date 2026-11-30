package com.strangequark.authservice.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.strangequark.authservice.error.ErrorResponse;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.AuthenticationServiceException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * A filter to be run every time a request is made to the "users" table.
 */

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    /**
     * {@link Logger} for writing {@link JwtAuthenticationFilter} application logs
     */
    private static final Logger LOGGER = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    /**
     * {@link JwtService for performing operations on JWT tokens}
     */
    private final JwtService jwtService;

    /**
     * {@link UserDetailsService for performing operations on a user}
     */
    private final UserDetailsService userDetailsService;

    /**
     * Constructs a new {@code JwtAuthenticationFilter} with the given dependencies.
     *
     * @param jwtService {@link JwtService} for performing operations on the JWT in the request
     * @param userDetailsService {@link UserDetailsService} for loading user details
     */
    public JwtAuthenticationFilter(JwtService jwtService, UserDetailsService userDetailsService) {
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
    }

    /**
     * Check the request path, if whitelisted, don't perform filter
     * @param request The request being sent to the server - Cannot be null
     * @return Boolean whether the path matches or not, if true, skip filter
     */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return path.matches("^/api/auth/register$") ||
                path.matches("^/api/auth/authenticate$") ||
                path.matches("^/api/auth/health$") ||
                path.matches("^/api/auth/access$") ||
                path.matches("^/api/auth/access/logout$") ||
                path.matches("^/api/auth/service-account/authenticate$");
    }

    /**
     * Perform the following operations in sequential order:
     *      -Check if the authorization header is null or does not start with "Bearer ", if true then go to the
     *      next filter and return
     *      -Set the value of jwtToken to the authorizationHeader, exlcuding the "Bearer " substring
     * @param request The request being sent to the server - Cannot be null
     * @param response The response being sent back to the user - Cannot be null
     * @param filterChain List of all the filters to be executed when a request is made - Cannot be null
     * @throws ServletException
     * @throws IOException
     */
    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain) throws ServletException, IOException {

        try {
            LOGGER.debug("Attempting to do an internal filter");

            final String authorizationHeader = request.getHeader("Authorization");
            final String username;
            final boolean isRefreshToken;
            String jwtToken = "";

            //Check if the authorizationHeader is null or does not start with "Bearer "
            if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
                //Check the cookies
                Cookie[] cookies = request.getCookies();
                if (cookies != null) {
                    for (Cookie cookie : cookies) {
                        if ("access_token".equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                            LOGGER.debug("Token successfully retrieved from cookie");
                            jwtToken = cookie.getValue();
                        }
                    }
                }

                if(jwtToken.isEmpty()) {
                    filterChain.doFilter(request, response);
                    LOGGER.error("Invalid authorization header and missing cookie");
                    return;
                }
            }

            //Check the path, set refresh or access token
            isRefreshToken = request.getRequestURI().equals("/api/auth/access");

            //Insert the authorization header, excluding the "Bearer " substring, if not already set by cookie
            if(jwtToken.isEmpty())
                jwtToken = authorizationHeader.substring(7);

            //Extract the username from the JWT token
            username = jwtService.extractUsername(jwtToken, isRefreshToken);
            LOGGER.debug("Username successfully extracted from JWT token");

            //SecurityContextHolder.getContext().getAuthentication() == null -> User is not yet authenticated (Connected)
            if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                LOGGER.debug("Username and SecurityContextHolder are valid");

                //Load the UserDetails of the user
                UserDetails userDetails = this.userDetailsService.loadUserByUsername(username);

                LOGGER.debug("Checking that JWT token is valid");
                //Check if the JWT token is valid for the user
                if (jwtService.isTokenValid(jwtToken, userDetails, isRefreshToken)) {
                    LOGGER.debug("JWT token confirmed valid");

                    List<GrantedAuthority> authorities = new ArrayList<>(userDetails.getAuthorities());
                    List<String> authorizationNames = jwtService.extractClaim(
                            jwtToken,
                            claims -> claims.get("authorizations", List.class),
                            isRefreshToken
                    );

                    if(authorizationNames != null) {
                        for(String authorizationName : authorizationNames)
                            authorities.add(new SimpleGrantedAuthority(authorizationName));
                    }

                    //Create a new authentication token from the UserDetails
                    UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(
                            userDetails,
                            null,
                            authorities
                    );

                    //Enforce the authentication token with the details from our request
                    authenticationToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                    //Update the security context holder
                    SecurityContextHolder.getContext().setAuthentication(authenticationToken);

                    LOGGER.debug("Security context holder updated");
                }
            }

            LOGGER.debug("doFilterInternal complete, passing request to next filter");
            //Pass the request to the next filter
            filterChain.doFilter(request, response);
        } catch (ExpiredJwtException expiredJwtException) {
            LOGGER.error("JWT is expired when trying to doFilterInteral, sending failure response");
            LOGGER.debug("Stack trace: ", expiredJwtException);
            SecurityContextHolder.clearContext();

            //Create JSON for response body
            ObjectWriter objectWriter = new ObjectMapper().registerModule(new JavaTimeModule()).writer().withDefaultPrettyPrinter();
            String responseBody = objectWriter.writeValueAsString(new ErrorResponse("Your JWT refresh token has expired"));

            //Unauthorized status code
            response.setStatus(401);

            //Return error response with message
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write(responseBody);
            response.getWriter().flush();
        } catch(AuthenticationServiceException ex) {
            LOGGER.error("Failed to authenticate request: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            SecurityContextHolder.clearContext();
            ObjectWriter objectWriter = new ObjectMapper().registerModule(new JavaTimeModule()).writer().withDefaultPrettyPrinter();
            String responseBody = objectWriter.writeValueAsString(new ErrorResponse("Authentication service is unavailable"));
            response.setStatus(500);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write(responseBody);
            response.getWriter().flush();
        } catch(JwtException | AuthenticationException ex) {
            LOGGER.error("Failed to authenticate request: " + ex.getMessage());
            LOGGER.debug("Stack trace: ", ex);
            SecurityContextHolder.clearContext();
            ObjectWriter objectWriter = new ObjectMapper().registerModule(new JavaTimeModule()).writer().withDefaultPrettyPrinter();
            String responseBody = objectWriter.writeValueAsString(new ErrorResponse("Invalid authentication credentials"));
            response.setStatus(401);
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write(responseBody);
            response.getWriter().flush();
        }
    }
}
