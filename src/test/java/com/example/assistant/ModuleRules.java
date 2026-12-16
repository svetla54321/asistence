package com.example.assistant;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * The module rules from AGENTS.md "Module boundaries", written once and applied to any root package.
 *
 * <p>{@link ArchitectureTest} applies them to {@code com.example.assistant}; the fixture tests apply
 * them to planted-violation packages to prove that each rule reports what it should. A module is a
 * direct subpackage of the root; classes in the root package itself belong to no module.
 */
final class ModuleRules {

    /** Module → modules it may depend on. Anything not listed is forbidden, including unknown modules. */
    static final Map<String, Set<String>> ALLOWED_DEPENDENCIES = Map.of(
            "api", Set.of("assistant", "ingestion"),
            "assistant", Set.of("retrieval", "llm", "tools"),
            "retrieval", Set.of("llm"),
            "ingestion", Set.of("llm"),
            "llm", Set.of(),
            "tools", Set.of());

    static final Set<String> MODULES = ALLOWED_DEPENDENCIES.keySet();

    private final String root;

    private ModuleRules(String root) {
        this.root = root;
    }

    static ModuleRules forRoot(String root) {
        return new ModuleRules(root);
    }

    /** All rules for this root, in a stable order. */
    List<ArchRule> all() {
        return List.of(
                modulesRespectDependencyTable(),
                noAccessToOtherModulesInternals(),
                springAiOnlyInsideLlmInternal(),
                modulesAreFreeOfCycles());
    }

    /** A module depends only on the modules its row in {@link #ALLOWED_DEPENDENCIES} lists. */
    ArchRule modulesRespectDependencyTable() {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(dependOnlyOnAllowedModules())
                .because("AGENTS.md \"Module boundaries\" is the dependency table");
    }

    /** No class reaches into the {@code internal} package of a module other than its own. */
    ArchRule noAccessToOtherModulesInternals() {
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(notUseOtherModulesInternals())
                .because("a module's internal package is not part of its API");
    }

    /** Only {@code llm.internal} may use Spring AI types. */
    ArchRule springAiOnlyInsideLlmInternal() {
        return noClasses()
                .that()
                .resideInAPackage(root + "..")
                .and()
                .resideOutsideOfPackage(root + ".llm.internal..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage("org.springframework.ai..")
                .because("llm is the only module that talks to model providers");
    }

    /** No dependency cycles between modules. */
    ArchRule modulesAreFreeOfCycles() {
        return slices().matching(root + ".(*)..").should().beFreeOfCycles();
    }

    /** The module a class belongs to, or empty for the root package and anything outside it. */
    Optional<String> moduleOf(JavaClass javaClass) {
        String packageName = javaClass.getPackageName();
        if (!packageName.startsWith(root + ".")) {
            return Optional.empty();
        }
        String rest = packageName.substring(root.length() + 1);
        int dot = rest.indexOf('.');
        return Optional.of(dot < 0 ? rest : rest.substring(0, dot));
    }

    private boolean isInternalOf(JavaClass javaClass, String module) {
        String internal = root + "." + module + ".internal";
        String packageName = javaClass.getPackageName();
        return packageName.equals(internal) || packageName.startsWith(internal + ".");
    }

    private ArchCondition<JavaClass> dependOnlyOnAllowedModules() {
        return new ArchCondition<>("depend only on modules allowed by the module table") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                Optional<String> source = moduleOf(item);
                if (source.isEmpty()) {
                    return;
                }
                Set<String> permitted = ALLOWED_DEPENDENCIES.getOrDefault(source.get(), Set.of());
                for (Dependency dependency : item.getDirectDependenciesFromSelf()) {
                    Optional<String> target = moduleOf(dependency.getTargetClass());
                    if (target.isPresent() && !target.get().equals(source.get()) && !permitted.contains(target.get())) {
                        String allowed = permitted.isEmpty()
                                ? "must not depend on other modules"
                                : "may depend only on " + new TreeSet<>(permitted);
                        events.add(SimpleConditionEvent.violated(
                                dependency,
                                "%s: module '%s' %s".formatted(dependency.getDescription(), source.get(), allowed)));
                    }
                }
            }
        };
    }

    private ArchCondition<JavaClass> notUseOtherModulesInternals() {
        return new ArchCondition<>("not depend on another module's internal package") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                String source = moduleOf(item).orElse("");
                for (Dependency dependency : item.getDirectDependenciesFromSelf()) {
                    JavaClass target = dependency.getTargetClass();
                    Optional<String> targetModule = moduleOf(target);
                    if (targetModule.isPresent()
                            && !targetModule.get().equals(source)
                            && isInternalOf(target, targetModule.get())) {
                        events.add(SimpleConditionEvent.violated(
                                dependency,
                                "%s: internal package of module '%s' used from outside"
                                        .formatted(dependency.getDescription(), targetModule.get())));
                    }
                }
            }
        };
    }
}
