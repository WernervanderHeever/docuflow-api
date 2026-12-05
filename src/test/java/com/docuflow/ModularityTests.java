package com.docuflow;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

/**
 * Fails the build if a module reaches into another module's {@code internal}
 * package or if modules depend on each other in a cycle. This is what keeps the
 * monolith modular as it grows.
 */
class ModularityTests {

    private final ApplicationModules modules = ApplicationModules.of(DocuFlowApplication.class);

    @Test
    void modulesRespectTheirBoundaries() {
        modules.verify();
    }

    @Test
    void writeModuleDiagrams() {
        // Output: target/spring-modulith-docs (PlantUML component diagrams + module canvases)
        new Documenter(modules).writeModulesAsPlantUml().writeIndividualModulesAsPlantUml().writeModuleCanvases();
    }
}
