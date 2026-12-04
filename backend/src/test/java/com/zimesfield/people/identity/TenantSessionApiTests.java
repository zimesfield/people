package com.zimesfield.people.identity;

import com.zimesfield.people.PeopleApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.http.MediaType;

@SpringBootTest(classes = PeopleApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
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
                .jsonPath("$.paths['/api/v1/me/tenants'].get.security[0].bearerAuth").isArray()
                .jsonPath("$.paths['/api/v1/session/tenant'].post.security[0].bearerAuth").isArray();
    }

    @Test
    void openApiUsesTheExpectedMediaTypesForPhase2Creates() {
        var body = client().get().uri("/v3/api-docs").exchange().expectStatus().isOk().expectBody();
        for (String resource : java.util.List.of("people", "employments")) {
            String post = "$.paths['/api/v1/tenants/" + resource + "'].post";
            body.jsonPath(post + ".requestBody.content['application/json'].schema").exists()
                    .jsonPath(post + ".responses['201'].content['application/json'].schema").exists()
                    .jsonPath(post + ".responses['400'].content['application/problem+json'].schema").exists();
        }
    }

    @Test
    void invalidTenantSelectionUsesTheStableValidationProblemContract() {
        client().mutateWith(SecurityMockServerConfigurers.mockJwt())
                .post().uri("/api/v1/session/tenant")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"tenantId\":\"not-a-ulid\"}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentType("application/problem+json")
                .expectBody()
                .jsonPath("$.status").isEqualTo(400)
                .jsonPath("$.errors[0].field").isEqualTo("tenantId")
                .jsonPath("$.errors[0].code").isNotEmpty();
    }

    private WebTestClient client() {
        return WebTestClient.bindToApplicationContext(applicationContext)
                .apply(SecurityMockServerConfigurers.springSecurity())
                .configureClient()
                .build();
    }
}
