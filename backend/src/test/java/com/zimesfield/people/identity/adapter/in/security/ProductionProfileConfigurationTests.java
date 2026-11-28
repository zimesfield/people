package com.zimesfield.people.identity.adapter.in.security;

import com.zimesfield.people.tenancy.application.BootstrapOwnerService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.context.annotation.Profile;

import static org.assertj.core.api.Assertions.assertThat;

class ProductionProfileConfigurationTests {

    @Test
    void productionProfileRequiresExternalTrustAndDatabaseSettingsAndKeepsMigrationAndBootstrapOff() throws Exception {
        var properties = new YamlPropertySourceLoader()
                .load("prod", new ClassPathResource("application-prod.yaml"))
                .getFirst();

        assertThat(properties.getProperty("zimesfield.security.enabled")).isEqualTo(true);
        assertThat(properties.getProperty("zimesfield.security.issuer-uri")).isEqualTo("${KEYCLOAK_ISSUER_URI}");
        assertThat(properties.getProperty("zimesfield.security.jwks-uri")).isEqualTo("${KEYCLOAK_JWKS_URI}");
        assertThat(properties.getProperty("zimesfield.security.audience")).isEqualTo("${KEYCLOAK_AUDIENCE}");
        assertThat(properties.getProperty("spring.r2dbc.url")).isEqualTo("${PEOPLE_R2DBC_URL}");
        assertThat(properties.getProperty("spring.liquibase.enabled")).isEqualTo(false);
        assertThat(properties.getProperty("zimesfield.bootstrap.operational-enabled")).isEqualTo(false);
        assertThat(BootstrapOwnerService.class.getAnnotation(Profile.class).value()).contains("!prod");
    }
}
