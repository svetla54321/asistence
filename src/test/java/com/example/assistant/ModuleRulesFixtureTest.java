package com.example.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.core.Violations;

/**
 * Each negative fixture package under {@code com.example.archfixtures} plants one violation, and the
 * rule meant to catch it must report the offending class; {@code allowededges} uses every allowed
 * edge and must pass. This proves our rules, not only the ArchUnit mechanism. The fixtures live
 * outside {@code com.example.assistant}, so the production scan and Modulith never see them.
 */
class ModuleRulesFixtureTest {

    private static final String FIXTURES = "com.example.archfixtures.";

    @Test
    void reportsRetrievalCallingAssistant() {
        assertReported("retrievalcallsassistant", ModuleRules::modulesRespectDependencyTable, "retrieval.Retriever");
    }

    @Test
    void reportsAccessToOtherModulesInternal() {
        assertReported("internalaccess", ModuleRules::noAccessToOtherModulesInternals, "assistant.Caller");
    }

    @Test
    void reportsSpringAiOutsideLlm() {
        assertReported("springaioutsidellm", ModuleRules::springAiOnlyInsideLlmInternal, "retrieval.SpringAiUser");
    }

    @Test
    void reportsCallIntoApi() {
        assertReported("callintoapi", ModuleRules::modulesRespectDependencyTable, "assistant.Caller");
    }

    @Test
    void reportsLlmCallingRetrieval() {
        assertReported("llmcallsretrieval", ModuleRules::modulesRespectDependencyTable, "llm.Port");
    }

    @Test
    void reportsCycle() {
        assertReported("modulecycle", ModuleRules::modulesAreFreeOfCycles, "retrieval.Searcher");
    }

    @Test
    void modulithReportsInternalAccess() {
        ApplicationModules modules = ApplicationModules.of(FIXTURES + "internalaccess", location -> true);

        assertThatThrownBy(modules::verify)
                .isInstanceOf(Violations.class)
                .hasMessageContaining(FIXTURES + "internalaccess.assistant.Caller");
    }

    /** The opposite direction: a table that is too strict would otherwise surface only in topics B–D. */
    @Test
    void allowsEveryEdgeOfTheDependencyTable() {
        String root = FIXTURES + "allowededges";
        JavaClasses classes = new ClassFileImporter().importPackages(root);
        ModuleRules rules = ModuleRules.forRoot(root);

        assertThat(edgesBetweenModules(classes, rules))
                .as("the fixture must use every allowed edge, so a table change needs a fixture change")
                .isEqualTo(allowedEdges());
        rules.all().forEach(rule -> rule.check(classes));
    }

    @Test
    void fixturesAreNotPartOfTheProductionRoot() {
        JavaClasses production = new ClassFileImporter().importPackages("com.example.assistant");

        assertThat(production.stream().map(c -> c.getPackageName())).noneMatch(p -> p.contains("archfixtures"));
    }

    private static Set<String> edgesBetweenModules(JavaClasses classes, ModuleRules rules) {
        Set<String> edges = new TreeSet<>();
        for (JavaClass javaClass : classes) {
            Optional<String> source = rules.moduleOf(javaClass);
            for (Dependency dependency : javaClass.getDirectDependenciesFromSelf()) {
                Optional<String> target = rules.moduleOf(dependency.getTargetClass());
                if (source.isPresent() && target.isPresent() && !source.equals(target)) {
                    edges.add(source.get() + " -> " + target.get());
                }
            }
        }
        return edges;
    }

    private static Set<String> allowedEdges() {
        Set<String> edges = new TreeSet<>();
        ModuleRules.ALLOWED_DEPENDENCIES.forEach(
                (source, targets) -> targets.forEach(target -> edges.add(source + " -> " + target)));
        return edges;
    }

    private static void assertReported(String fixture, Function<ModuleRules, ArchRule> rule, String offender) {
        String root = FIXTURES + fixture;
        JavaClasses classes = new ClassFileImporter().importPackages(root);
        assertThat(classes).as("fixture %s must import classes", fixture).isNotEmpty();

        ArchRule archRule = rule.apply(ModuleRules.forRoot(root));

        assertThatThrownBy(() -> archRule.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining(root + "." + offender);
    }
}
