package com.marketplace.platform;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Tag;

/**
 * Architecture rules for layer and module discipline (NFR-005, ADR-001).
 */
@Tag("feature-001")
@AnalyzeClasses(packages = "com.marketplace", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule domain_does_not_depend_on_spring = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..");

    @ArchTest
    static final ArchRule domain_does_not_use_jdbc = noClasses()
            .that().resideInAPackage("..domain..")
            .should().accessClassesThat().resideInAPackage("java.sql..");

    @ArchTest
    static final ArchRule modules_are_free_of_cycles = slices()
            .matching("com.marketplace.(*)..")
            .should().beFreeOfCycles();

    @ArchTest
    static final ArchRule inheritance_is_shallow = classes()
            .that().resideInAnyPackage("..domain..", "..application..")
            .should(new ArchCondition<JavaClass>("have at most two superclasses below Object") {
                @Override
                public void check(JavaClass item, ConditionEvents events) {
                    int depth = 0;
                    JavaClass current = item.getRawSuperclass().orElse(null);
                    while (current != null && !current.isEquivalentTo(Object.class)) {
                        depth++;
                        current = current.getRawSuperclass().orElse(null);
                    }
                    if (depth > 2) {
                        events.add(SimpleConditionEvent.violated(item,
                                item.getName() + " has inheritance depth " + depth));
                    }
                }
            });
}
