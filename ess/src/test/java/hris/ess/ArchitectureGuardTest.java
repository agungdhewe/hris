package hris.ess;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RestController;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Guard arsitektur ESS sesuai GEMINI.md §1 & §2.4.
 */
@AnalyzeClasses(packages = "hris.ess", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureGuardTest {

    @ArchTest
    static final ArchRule controllersMustNotAccessDataLayerDirectly = noClasses()
            .that().areAnnotatedWith(Controller.class)
            .or().areAnnotatedWith(RestController.class)
            .or().resideInAPackage("..controller..")
            .should().dependOnClassesThat().resideInAnyPackage("..repository..")
            .orShould().dependOnClassesThat().areAssignableTo(EntityManager.class)
            .orShould().dependOnClassesThat().areAssignableTo(JdbcTemplate.class)
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule essMustNotDependOnHrmsOrOpenApi = noClasses()
            .that().resideInAPackage("hris.ess..")
            .should().dependOnClassesThat().resideInAnyPackage("hris.hrms..", "hris.openapi..")
            .allowEmptyShould(true);
}
