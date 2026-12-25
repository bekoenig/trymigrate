package io.github.bekoenig.trymigrate.core.internal.lint;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import schemacrawler.tools.lint.Lint;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LintPatternTest {

    @CsvSource({
            "a.b.c.SomeLinter, SCHEMA.TABLE, true",
            "a.b.c.SomeLinter, .*, true",
            "a.b.c.*, SCHEMA.TABLE, true",
            "a.b.c.SomeLinter, SCHEMA.*, true",
            "a.b.c.SomeLinter, SCHEMA.TABLE2, false",
            "a.b.c.SomeLinter2, SCHEMA.TABLE, false",
            "a.b.c.SomeLinter, '', false",
            "a.b.c.SomeLinter, SCHEMA2.*, false",
    })
    @ParameterizedTest
    @DisplayName("GIVEN a lint pattern WHEN matched against a lint THEN return expected result based on linter ID and object name")
    void matches(String linterId, String objectName, boolean expectedMatch) {
        // GIVEN
        LintPattern lintPattern = new LintPattern(linterId, objectName);

        Lint<?> lint = mock(Lint.class);
        when(lint.getLinterId()).thenReturn("a.b.c.SomeLinter");
        when(lint.getObjectName()).thenReturn("SCHEMA.TABLE");

        // WHEN
        boolean matches = lintPattern.matches(lint);

        // THEN
        assertThat(matches).isEqualTo(expectedMatch);
    }

    @CsvSource({
            "a.b.c.*, a.b.c.SomeLinter, true",
            "a.b.c.SomeLinter, a.b.c.SomeLinter, true",
            "a.b.c.SomeLinter, a.b.c.SomeOtherLinter, false",
    })
    @ParameterizedTest
    @DisplayName("GIVEN a lint pattern WHEN matched against a linter ID THEN return expected result")
    void matchesLinterId(String patternLinterId, String linterId, boolean expectedMatch) {
        // GIVEN
        LintPattern lintPattern = new LintPattern(patternLinterId, "SCHEMA.TABLE");

        // WHEN
        boolean matches = lintPattern.matches(linterId);

        // THEN
        assertThat(matches).isEqualTo(expectedMatch);
    }
}