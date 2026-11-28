package com.zimesfield.people;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import com.zimesfield.people.tenancy.application.BootstrapOwnerService;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "management.health.r2dbc.enabled=false",
        "spring.r2dbc.url=r2dbc:postgresql://127.0.0.1:5432/zimesfield_people",
        "spring.r2dbc.username=probe",
        "spring.r2dbc.password=probe"
})
class ZimesfieldPeopleApplicationTests {

    @Autowired
    Environment environment;

    @Autowired
    ApplicationContext applicationContext;

    @Test
    void contextLoads() {
        assertThat(environment.getProperty("spring.liquibase.enabled", Boolean.class)).isFalse();
        assertThat(environment.getProperty("zimesfield.security.enabled", Boolean.class)).isFalse();
        assertThat(environment.getProperty("zimesfield.bootstrap.operational-enabled", Boolean.class)).isFalse();
        assertThat(applicationContext.getBeansOfType(BootstrapOwnerService.class)).isEmpty();
    }
}
