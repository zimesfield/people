package com.zimesfield.people.identity;

import com.zimesfield.people.ZimesfieldPeopleApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(classes = ZimesfieldPeopleApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.liquibase.enabled=false",
        "management.health.r2dbc.enabled=false",
        "spring.r2dbc.url=r2dbc:postgresql://127.0.0.1:5432/zimesfield_people",
        "spring.r2dbc.username=probe",
        "spring.r2dbc.password=probe"
})
class TenantSessionApiTests {

    @Autowired
    ApplicationContext applicationContext;

    @Test
    void unauthenticatedApiRequestsReceiveUnauthorized() {
        client().get().uri("/api/v1/me/tenants")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentType("application/problem+json")
                .expectBody()
                .jsonPath("$.status").isEqualTo(401)
                .jsonPath("$.title").isEqualTo("Authentication required");
    }

    @Test
    void openApiDocumentIsGeneratedForTheTenantSessionRoutes() {
        client().get().uri("/v3/api-docs")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.paths['/api/v1/me/tenants']").exists()
                .jsonPath("$.paths['/api/v1/session/tenant']").exists();
    }

    private WebTestClient client() {
        return WebTestClient.bindToApplicationContext(applicationContext)
                .apply(SecurityMockServerConfigurers.springSecurity())
                .configureClient()
                .build();
    }
}
