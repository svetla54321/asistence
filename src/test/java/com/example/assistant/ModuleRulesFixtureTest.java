package com.example.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.core.Violations;

/**
 * Negative tests: each fixture package under {@code com.example.archfixtures} plants one violation,
 * and the rule meant to catch it must report the offending class. This proves our rules, not only
 * the ArchUnit mechanism. The fixtures live outside {@code com.example.assistant}, so the production
 * scan and Modulith never see them.
 */
class ModuleRulesFixtureTest {

    private static final String FIXTURES = "com.example.archfixtures.";

    @Test
    void reportsRetrievalCallingAssistant() {
        assertReported("retrievalcallsassistant", ModuleRules::modulesRespectDependencyTable, "Retriever");
    }

    @Test
    void reportsAccessToOtherModulesInternal() {
        assertReported("internalaccess", ModuleRules::noAccessToOtherModulesInternals, "Caller");
    }

    @Test
    void reportsSpringAiOutsideLlm() {
        assertReported("springaioutsidellm", ModuleRules::springAiOnlyInsideLlmInternal, "SpringAiUser");
    }

    @Test
    void reportsCallIntoApi() {
        assertReported("callintoapi", ModuleRules::modulesRespectDependencyTable, "Caller");
    }

    @Test
    void reportsLlmCallingRetrieval() {
        assertReported("llmcallsretrieval", ModuleRules::modulesRespectDependencyTable, "Port");
    }

    @Test
    void reportsCycle() {
        assertReported("modulecycle", ModuleRules::modulesAreFreeOfCycles, "Searcher");
    }

    @Test
    void modulithReportsInternalAccess() {
        ApplicationModules modules = ApplicationModules.of(FIXTURES + "internalaccess", location -> true);

        assertThatThrownBy(modules::verify).isInstanceOf(Violations.class).hasMessageContaining("Caller");
    }

    @Test
    void fixturesAreNotPartOfTheProductionRoot() {
        JavaClasses production = new ClassFileImporter().importPackages("com.example.assistant");

        assertThat(production.stream().map(c -> c.getPackageName())).noneMatch(p -> p.contains("archfixtures"));
    }

    private static void assertReported(String fixture, Function<ModuleRules, ArchRule> rule, String offender) {
        String root = FIXTURES + fixture;
        JavaClasses classes = new ClassFileImporter().importPackages(root);
        assertThat(classes).as("fixture %s must import classes", fixture).isNotEmpty();

        ArchRule archRule = rule.apply(ModuleRules.forRoot(root));

        assertThatThrownBy(() -> archRule.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(offender);
    }
}
