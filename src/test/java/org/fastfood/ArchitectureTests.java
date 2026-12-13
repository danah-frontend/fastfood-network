package org.fastfood;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.fastfood.inventory.application.InventoryRepository;
import org.fastfood.inventory.application.InventoryWorkflow;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

class ArchitectureTests {
    private static final JavaClasses PRODUCTION_CODE = new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages("org.fastfood");

    @Test
    void domainDoesNotDependOnFrameworksOrApplicationServices() {
        noClasses().that().resideInAPackage("..domain..")
                .should().dependOnClassesThat().resideInAnyPackage("..application..", "..infrastructure..",
                        "org.springframework..", "jakarta.persistence..", "jakarta.servlet..", "java.sql..",
                        "javax.sql..", "com.clickhouse..")
                .check(PRODUCTION_CODE);
    }

    @Test
    void applicationLayerUsesPortsInsteadOfTechnicalAdapters() {
        noClasses().that().resideInAPackage("..application..")
                .should().dependOnClassesThat().resideInAnyPackage("..infrastructure..", "org.springframework.jdbc..",
                        "org.springframework.web..", "jakarta.persistence..", "java.sql..", "javax.sql..",
                        "com.clickhouse..")
                .check(PRODUCTION_CODE);
    }

    @Test
    void modulesHaveNoDependencyCycles() {
        slices().matching("org.fastfood.(*)..").should().beFreeOfCycles().check(PRODUCTION_CODE);
    }

    @Test
    void purchasingUsesTheReceivingUseCaseAndOrdersDoesNotDependOnAnalytics() {
        noClasses().that().resideInAPackage("org.fastfood.purchasing..")
                .should().dependOnClassesThat(assignableTo(InventoryRepository.class)
                        .or(assignableTo(InventoryWorkflow.class)))
                .check(PRODUCTION_CODE);
        noClasses().that().resideInAPackage("org.fastfood.orders..")
                .should().dependOnClassesThat().resideInAnyPackage("org.fastfood.analytics..", "org.fastfood.outbox..")
                .check(PRODUCTION_CODE);
    }
}
