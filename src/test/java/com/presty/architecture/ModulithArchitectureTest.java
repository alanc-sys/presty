package com.presty.architecture;

import com.presty.PrestyApplication;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

class ModulithArchitectureTest {

    private static final JavaClasses PRODUCTION_CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.presty");

    @Test
    void verifiesSpringModulithBoundaries() {
        ApplicationModules modules = ApplicationModules.of(PrestyApplication.class);
        modules.verify();

        new Documenter(modules)
                .writeModulesAsPlantUml()
                .writeIndividualModulesAsPlantUml();
    }

    @Test
    void pureFinancialEnginesMustNotDependOnSpringOrJpa() {
        noClasses()
                .that().resideInAPackage("..domain.engine..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework..",
                        "jakarta.persistence..",
                        "org.hibernate.."
                )
                .allowEmptyShould(true)
                .check(PRODUCTION_CLASSES);
    }

    @Test
    void onlyLedgerModuleMayAccessLedgerPersistence() {
        noClasses()
                .that().resideOutsideOfPackage("com.presty.ledger..")
                .should().dependOnClassesThat().resideInAPackage("com.presty.ledger.persistence..")
                .allowEmptyShould(true)
                .check(PRODUCTION_CLASSES);
    }
}
