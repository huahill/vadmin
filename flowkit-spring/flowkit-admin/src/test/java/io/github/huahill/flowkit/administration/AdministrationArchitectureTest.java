package io.github.huahill.flowkit.administration;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

@AnalyzeClasses(packages = "io.github.huahill.flowkit", importOptions = ImportOption.DoNotIncludeTests.class)
class AdministrationArchitectureTest {
    @ArchTest
    static final ArchRule administrationMustNotDependOnPersistence = noClasses()
            .that().resideInAPackage("io.github.huahill.flowkit.administration..")
            .should().dependOnClassesThat().resideInAnyPackage("io.github.huahill.flowkit.springjpa..",
                    "io.github.huahill.flowkit.springjdbc..", "org.springframework.jdbc..", "jakarta.persistence..")
            .because("shared administration services consume the platform storage contract");
}
