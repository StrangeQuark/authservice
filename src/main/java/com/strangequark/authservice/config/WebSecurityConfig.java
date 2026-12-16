package com.strangequark.authservice.config;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Spring {@link Configuration} for security settings
 */
@Configuration
@EnableWebSecurity
public class WebSecurityConfig {

    /**
     * {@link JwtAuthenticationFilter} to authenticate our JWT tokens and update the security context
     */
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final AuthRateLimitFilter authRateLimitFilter;

    /**
     * {@link AuthenticationProvider} neccessary for the security filter
     */
    private final AuthenticationProvider authenticationProvider;

    /**
     * Array of strings to allow through CORS policy
     */
    @Value("${cors.allowed-origins}")
    private String[] allowedOrigins;

    /**
     * Constructs a new {@code SecurityConfig} with the given dependencies.
     *
     * @param jwtAuthenticationFilter {@link JwtAuthenticationFilter} for processing JWT during authentication requests
     * @param authenticationProvider {@link AuthenticationProvider} for performing authentication
     */
    public WebSecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter, AuthRateLimitFilter authRateLimitFilter,
                             AuthenticationProvider authenticationProvider) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.authRateLimitFilter = authRateLimitFilter;
        this.authenticationProvider = authenticationProvider;
    }

    /**
     * At application startup, Spring will look for a bean of type {@link SecurityFilterChain}
     * This bean is responsible for configuring all the HTTP security of the application
     * @param httpSecurity
     * @return Stateless {@link HttpSecurity} with {@link #jwtAuthenticationFilter}, {@link #authenticationProvider} and whitelist
     * @throws Exception
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity httpSecurity) throws Exception {
        httpSecurity
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(
                                "/api/auth/register",
                                "/api/auth/authenticate",
                                "/api/auth/health",
                                "/api/auth/access",
                                "/api/auth/access/logout",
                                "/api/auth/user/send-password-reset-email",
                                "/api/auth/service-account/authenticate"
                        ).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/invitation/invite-only").permitAll()
                        .requestMatchers("/api/auth/invitation/**").hasAuthority("INVITATION_MANAGEMENT")
                        .requestMatchers(HttpMethod.POST, "/api/auth/user/enable-user")
                        .hasAnyAuthority("EMAIL_SERVICE", "ADMIN", "SUPER")
                        .requestMatchers("/api/auth/user/get-admin-user").hasAuthority("USER_MANAGEMENT")
                        .requestMatchers("/api/auth/user/update-role").hasAuthority("USER_MANAGEMENT")
                        .requestMatchers("/api/auth/user/add-authorizations-to-user", "/api/auth/user/remove-authorizations")
                        .hasAuthority("USER_MANAGEMENT")
                        .requestMatchers(HttpMethod.GET, "/api/auth/authorization/get-all", "/api/auth/role-authorization/get-all-roles")
                        .hasAnyAuthority("USER_MANAGEMENT", "AUTHORIZATION_MANAGEMENT")
                        .requestMatchers("/api/auth/authorization/**", "/api/auth/role-authorization/**")
                        .hasAuthority("AUTHORIZATION_MANAGEMENT")
                        .anyRequest().hasAuthority("AUTH_API_ACCESS")
                )
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .cors(Customizer.withDefaults())
                .authenticationProvider(authenticationProvider)
                .addFilterBefore(authRateLimitFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return httpSecurity.build();
    }

    /**
     * This bean is responsible for configuring all the CORS security of the application
     * @return {@link WebMvcConfigurer} to specify which methods, headers, and origins to allow reach the API
     */
    @Bean
    public WebMvcConfigurer corsConfigurer() {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                //Allow the reactService through the CORS policy
                registry.addMapping("/**")
                        .allowedOrigins(allowedOrigins)
                        .allowedMethods("GET", "POST", "DELETE")
                        .allowCredentials(true)
                        .allowedHeaders("Authorization", "Content-Type", "traceparent", "tracestate")
                        .exposedHeaders("Authorization", "X-Trace-ID")
                        .maxAge(3600);
            }
        };
    }
}
