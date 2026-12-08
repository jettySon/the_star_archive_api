package dev.stararchive.api.harness;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class ArchitectureTest {
    @Test
    void domainAndPortsStayIndependentOfFrameworksAndAdapters() {
        var classes = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("dev.stararchive.api");

        noClasses().that().resideInAnyPackage(
                        "..domain..", "..application..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework..", "jakarta.persistence..", "java.sql..",
                        "javax.sql..", "..adapter..")
                .check(classes);

        noClasses().that().resideInAPackage("..domain..")
                .should().dependOnClassesThat().resideInAPackage("..application..")
                .check(classes);

        noClasses().that().resideOutsideOfPackage("..adapter.astronomy..")
                .should().dependOnClassesThat().resideInAPackage("io.github.cosinekitty.astronomy..")
                .check(classes);

        noClasses().should().dependOnClassesThat().resideInAnyPackage(
                        "com.openai..", "com.anthropic..", "dev.langchain4j..",
                        "org.springframework.ai..", "com.google.genai..")
                .check(classes);
    }
}
