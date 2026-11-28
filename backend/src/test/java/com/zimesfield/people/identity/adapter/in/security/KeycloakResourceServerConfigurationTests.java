package com.zimesfield.people.identity.adapter.in.security;

import org.junit.jupiter.api.Test;

import java.time.Duration;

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
}
