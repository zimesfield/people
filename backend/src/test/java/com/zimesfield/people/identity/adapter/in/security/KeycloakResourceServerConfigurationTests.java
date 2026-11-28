package com.zimesfield.people.identity.adapter.in.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.convert.ConversionService;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KeycloakResourceServerConfigurationTests {

    private final KeycloakResourceServerConfiguration configuration = new KeycloakResourceServerConfiguration();

    @Test
    void jwtTrustRejectsMissingIssuerAndAudienceConfiguration() {
        assertThatThrownBy(() -> configuration.peopleJwtDecoder(
                "https://identity.example/jwks",
                "",
                "people-api",
                "RS256",
                Duration.ofSeconds(30)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("issuer URI");

        assertThatThrownBy(() -> configuration.peopleJwtDecoder(
                "https://identity.example/jwks",
                "https://identity.example/realms/people",
                "",
                "RS256",
                Duration.ofSeconds(30)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("audience");
    }

    @Test
    void jwtTrustRejectsNonHttpsAndSymmetricAlgorithms() {
        assertThatThrownBy(() -> configuration.peopleJwtDecoder(
                "http://identity.example/jwks",
                "https://identity.example/realms/people",
                "people-api",
                "RS256",
                Duration.ofSeconds(30)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("HTTPS");

        assertThatThrownBy(() -> configuration.peopleJwtDecoder(
                "https://identity.example/jwks",
                "https://identity.example/realms/people",
                "people-api",
                "HS256",
                Duration.ofSeconds(30)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("asymmetric allowlist");
    }

    @Test
    void jwtValidatorRequiresExactIssuerAudienceSubjectExpiryAndNotBefore() {
        Instant now = Instant.now();
        var validator = KeycloakResourceServerConfiguration.jwtValidator(
                "https://identity.example/realms/people", "people-api", Duration.ofSeconds(30));

        Jwt valid = jwt("https://identity.example/realms/people", "person-1", List.of("people-api"),
                now.minusSeconds(60), now.plusSeconds(60), now.minusSeconds(1));
        assertThat(validator.validate(valid).hasErrors()).isFalse();

        Jwt missingExpiry = jwt("https://identity.example/realms/people", "person-1", List.of("people-api"),
                now.minusSeconds(60), null, now.minusSeconds(1));
        Jwt missingNotBefore = jwt("https://identity.example/realms/people", "person-1", List.of("people-api"),
                now.minusSeconds(60), now.plusSeconds(60), null);
        Jwt expired = jwt("https://identity.example/realms/people", "person-1", List.of("people-api"),
                now.minusSeconds(120), now.minusSeconds(60), now.minusSeconds(120));
        Jwt notYetValid = jwt("https://identity.example/realms/people", "person-1", List.of("people-api"),
                now.minusSeconds(60), now.plusSeconds(60), now.plusSeconds(120));
        Jwt wrongIssuer = jwt("https://identity.example/realms/other", "person-1", List.of("people-api"),
                now.minusSeconds(60), now.plusSeconds(60), now.minusSeconds(1));
        Jwt wrongAudience = jwt("https://identity.example/realms/people", "person-1", List.of("other-api"),
                now.minusSeconds(60), now.plusSeconds(60), now.minusSeconds(1));
        Jwt missingSubject = jwt("https://identity.example/realms/people", " ", List.of("people-api"),
                now.minusSeconds(60), now.plusSeconds(60), now.minusSeconds(1));

        assertInvalid(validator.validate(missingExpiry));
        assertInvalid(validator.validate(missingNotBefore));
        assertInvalid(validator.validate(expired));
        assertInvalid(validator.validate(notYetValid));
        assertInvalid(validator.validate(wrongIssuer));
        assertInvalid(validator.validate(wrongAudience));
        assertInvalid(validator.validate(missingSubject));
    }

    @Test
    void enabledJwtTrustFailsStartupWhenTrustConfigurationIsMissing() {
        new ApplicationContextRunner()
                .withUserConfiguration(KeycloakResourceServerConfiguration.class, TestConversionConfiguration.class)
                .withPropertyValues("zimesfield.security.enabled=true", "zimesfield.security.clock-skew=PT30S")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasStackTraceContaining("JWKS URI");
                });
    }

    @Test
    void reactiveDecoderAcceptsValidSignatureAndRejectsTamperedSignature() throws Exception {
        var keyPairGenerator = KeyPairGenerator.getInstance("RSA");
        keyPairGenerator.initialize(2048);
        var keyPair = keyPairGenerator.generateKeyPair();
        var rsaKey = new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                .privateKey((RSAPrivateKey) keyPair.getPrivate())
                .keyID("identity-test-key")
                .build();
        var jwkSource = new ImmutableJWKSet<SecurityContext>(new JWKSet(rsaKey));
        var encoder = new NimbusJwtEncoder(jwkSource);
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .issuer("https://identity.example/realms/people")
                .subject("person-1")
                .audience(List.of("people-api"))
                .issuedAt(now.minusSeconds(10))
                .notBefore(now.minusSeconds(10))
                .expiresAt(now.plusSeconds(60))
                .build();
        String token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).keyId("identity-test-key").build(), claims))
                .getTokenValue();

        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder
                .withPublicKey((RSAPublicKey) keyPair.getPublic()).build();
        decoder.setJwtValidator(KeycloakResourceServerConfiguration.jwtValidator(
                "https://identity.example/realms/people", "people-api", Duration.ofSeconds(30)));
        assertThat(decoder.decode(token).block().getSubject()).isEqualTo("person-1");

        String[] segments = token.split("\\.");
        segments[2] = (segments[2].charAt(0) == 'A' ? "B" : "A") + segments[2].substring(1);
        String tampered = String.join(".", segments);
        assertThatThrownBy(() -> decoder.decode(tampered).block()).isInstanceOf(JwtException.class);
    }

    @Configuration(proxyBeanMethods = false)
    static class TestConversionConfiguration {
        @Bean
        static ConversionService conversionService() {
            return ApplicationConversionService.getSharedInstance();
        }
    }

    private static Jwt jwt(
            String issuer,
            String subject,
            List<String> audience,
            Instant issuedAt,
            Instant expiresAt,
            Instant notBefore) {
        Jwt.Builder builder = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .issuer(issuer)
                .audience(audience)
                .issuedAt(issuedAt);
        if (subject != null) {
            builder.subject(subject);
        }
        if (expiresAt != null) {
            builder.expiresAt(expiresAt);
        }
        if (notBefore != null) {
            builder.notBefore(notBefore);
        }
        return builder.build();
    }

    private static void assertInvalid(OAuth2TokenValidatorResult result) {
        assertThat(result.hasErrors()).isTrue();
    }
}
