package com.zimesfield.people.architecture;

import com.zimesfield.people.ZimesfieldPeopleApplication;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModuleBoundaryTests {

    @Test
    void modulesRespectDeclaredBoundaries() {
        ApplicationModules.of(ZimesfieldPeopleApplication.class).verify();
    }
}
