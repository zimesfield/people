package com.zimesfield.people.architecture;

import com.zimesfield.people.ZimesfieldPeopleApplication;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

class ModuleBoundaryTests {

    @Test
    void modulesRespectDeclaredBoundaries() {
        ApplicationModules.of(ZimesfieldPeopleApplication.class).verify();
    }

    @Test
    void domainTypesDoNotDependOnFrameworkOrReactiveInfrastructure() {
        ArchRule rule = noClasses()
                .that().resideInAPackage("com.zimesfield.people..domain..")
                .should().dependOnClassesThat()
                .resideInAnyPackage("org.springframework..", "reactor..", "io.r2dbc..", "jakarta..");

        rule.check(new ClassFileImporter().importPackages("com.zimesfield.people"));
    }
}
