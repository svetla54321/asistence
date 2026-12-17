package com.example.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModule;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

/**
 * Spring Modulith checks access to other modules' internals and cycles, and documents the modules.
 * The dependency direction is checked by {@link ModuleRules}, not here.
 */
class ModularityTest {

    private static final ApplicationModules MODULES = ApplicationModules.of(AssistantApplication.class);

    private static final Path DOCS_FOLDER = Path.of("target", "spring-modulith-docs");

    @Test
    void modulithVerifies() {
        MODULES.verify();
    }

    @Test
    void detectsOnlyKnownModulesIncludingLlm() {
        var names = MODULES.stream().map(ApplicationModule::getIdentifier).map(Object::toString);

        assertThat(names).isSubsetOf(ModuleRules.MODULES).contains("llm");
    }

    @Test
    void writesModuleDocumentation() throws IOException {
        new Documenter(MODULES, Documenter.Options.defaults().withOutputFolder(DOCS_FOLDER.toString()))
                .writeDocumentation();

        assertThat(DOCS_FOLDER).isDirectory();
        try (Stream<Path> files = Files.list(DOCS_FOLDER)) {
            assertThat(files).isNotEmpty();
        }
    }
}
