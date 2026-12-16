package com.example.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * Applies {@link ModuleRules} to the production code. A rule that checks nothing must fail, so this
 * class also proves that classes were imported and that every module expected to be empty really is.
 */
class ArchitectureTest {

    private static final String ROOT = "com.example.assistant";

    /**
     * Modules that have no classes yet in phase 1. A module that gains a class must leave this list,
     * otherwise {@link #emptyModuleListMatchesReality()} fails.
     */
    private static final Set<String> EMPTY_IN_PHASE_1 = Set.of("api", "assistant", "retrieval", "ingestion", "tools");

    private static final JavaClasses PRODUCTION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ROOT);

    private static final ModuleRules RULES = ModuleRules.forRoot(ROOT);

    @Test
    void importsProductionClasses() {
        assertThat(realClasses()).isNotEmpty();
        assertThat(PRODUCTION.contain(AssistantApplication.class)).isTrue();
        assertThat(PRODUCTION.stream().map(JavaClass::getSimpleName))
                .as("test classes are excluded from the production scan")
                .doesNotContain(ArchitectureTest.class.getSimpleName(), ModuleRules.class.getSimpleName());
    }

    @Test
    void modulesRespectDependencyTable() {
        RULES.modulesRespectDependencyTable().check(PRODUCTION);
    }

    @Test
    void noAccessToOtherModulesInternals() {
        RULES.noAccessToOtherModulesInternals().check(PRODUCTION);
    }

    @Test
    void springAiOnlyInsideLlmInternal() {
        RULES.springAiOnlyInsideLlmInternal().check(PRODUCTION);
    }

    @Test
    void modulesAreFreeOfCycles() {
        RULES.modulesAreFreeOfCycles().check(PRODUCTION);
    }

    @Test
    void emptyModuleListMatchesReality() {
        Set<String> modulesWithClasses = realClasses().stream()
                .map(RULES::moduleOf)
                .flatMap(Optional::stream)
                .collect(Collectors.toCollection(TreeSet::new));
        Set<String> modulesWithoutClasses = new TreeSet<>(ModuleRules.MODULES);
        modulesWithoutClasses.removeAll(modulesWithClasses);

        assertThat(ModuleRules.MODULES).containsAll(modulesWithClasses);
        assertThat(modulesWithoutClasses)
                .as("modules without classes must be exactly the 'empty in phase 1' list")
                .containsExactlyInAnyOrderElementsOf(EMPTY_IN_PHASE_1);
    }

    /** Production classes without {@code package-info}, which every module has. */
    private static Set<JavaClass> realClasses() {
        return PRODUCTION.stream()
                .filter(javaClass -> !javaClass.getSimpleName().equals("package-info"))
                .collect(Collectors.toSet());
    }
}
