package com.zimesfield.people.identity.adapter.in.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;

import java.net.URI;
import java.time.Duration;
import java.util.Arrays;
import java.util.Set;

@Configuration
@ConditionalOnProperty(prefix = "zimesfield.security", name = "enabled", havingValue = "true")
public class KeycloakResourceServerConfiguration {

    @Bean
    ReactiveJwtDecoder peopleJwtDecoder(
            @Value("${zimesfield.security.jwks-uri}") String jwksUri,
            @Value("${zimesfield.security.issuer-uri}") String issuerUri,
            @Value("${zimesfield.security.audience}") String audience,
            @Value("${zimesfield.security.allowed-algorithms:RS256}") String allowedAlgorithms,
            @Value("${zimesfield.security.clock-skew:PT30S}") Duration clockSkew) {
        requireHttpsUri(jwksUri, "JWKS URI");
        requireHttpsUri(issuerUri, "issuer URI");
        if (audience.isBlank()) {
            throw new IllegalStateException("A non-empty JWT audience is required when JWT trust is enabled");
        }
        if (clockSkew.isNegative() || clockSkew.compareTo(Duration.ofMinutes(2)) > 0) {
            throw new IllegalStateException("JWT clock skew must be between zero and two minutes");
        }

        Set<SignatureAlgorithm> algorithms = Arrays.stream(allowedAlgorithms.split(","))
                .map(String::trim)
                .map(KeycloakResourceServerConfiguration::parseAlgorithm)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        if (algorithms.isEmpty()) {
            throw new IllegalStateException("At least one JWT signature algorithm must be configured");
        }

        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withJwkSetUri(jwksUri)
                .jwsAlgorithms(configured -> {
                    configured.clear();
                    configured.addAll(algorithms);
                })
                .build();
        decoder.setJwtValidator(jwtValidator(issuerUri, audience, clockSkew));
        return decoder;
    }

    static OAuth2TokenValidator<Jwt> jwtValidator(String issuerUri, String audience, Duration clockSkew) {
        OAuth2TokenValidator<Jwt> audienceValidator = jwt -> jwt.getAudience().contains(audience)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid token audience", null));
        OAuth2TokenValidator<Jwt> subjectValidator = jwt -> jwt.getSubject() != null && !jwt.getSubject().isBlank()
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Missing token subject", null));
        OAuth2TokenValidator<Jwt> requiredTimesValidator = jwt -> jwt.getExpiresAt() != null && jwt.getNotBefore() != null
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error(
                        "invalid_token", "Required exp and nbf claims are missing", null));
        JwtTimestampValidator timestampValidator = new JwtTimestampValidator(clockSkew);
        return new DelegatingOAuth2TokenValidator<>(
                new JwtIssuerValidator(issuerUri), timestampValidator, requiredTimesValidator,
                audienceValidator, subjectValidator);
    }

    private static void requireHttpsUri(String value, String description) {
        try {
            URI uri = URI.create(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
                throw new IllegalStateException(description + " must be an absolute HTTPS URI without user info");
            }
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(description + " is invalid", exception);
        }
    }

    private static SignatureAlgorithm parseAlgorithm(String algorithmName) {
        if (!Set.of("RS256", "RS384", "RS512", "PS256", "PS384", "PS512", "ES256", "ES384", "ES512")
                .contains(algorithmName)) {
            throw new IllegalStateException("JWT algorithm is not in the asymmetric allowlist: " + algorithmName);
        }
        try {
            return SignatureAlgorithm.valueOf(algorithmName);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("JWT algorithm is unsupported: " + algorithmName, exception);
        }
    }

    @Bean
    SecurityWebFilterChain keycloakSecurityFilterChain(ServerHttpSecurity http) {
        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .pathMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .anyExchange().authenticated())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(new ProblemDetailsSecurityHandlers())
                        .accessDeniedHandler(new ProblemDetailsSecurityHandlers()))
                .oauth2ResourceServer(resourceServer -> resourceServer.jwt(jwt -> { }))
                .build();
    }
}
