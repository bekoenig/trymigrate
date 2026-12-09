package io.github.bekoenig.trymigrate.core.internal.lint;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import schemacrawler.tools.lint.Lint;

import java.io.Serializable;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LintPatternsTest {

    private static Lint<?> mockLint(String linterId, String objectName) {
        Lint<?> lint0 = mock();
        when(lint0.getLinterId()).thenReturn(linterId);
        when(lint0.getObjectName()).thenReturn(objectName);
        return lint0;
    }

    @Test
    @DisplayName("GIVEN a set of lint patterns WHEN matched against a lint THEN return true if any pattern matches")
    void matchesAndNotMatches() {
        // GIVEN
        LintPattern lintPattern0 = new LintPattern("a.b.c.SomeLinter", "SCHEMA.TABLE");
        LintPattern lintPattern1 = new LintPattern("a.b.c.SomeOtherLinter", "SCHEMA.TABLE.COL");
        LintPatterns lintPatterns = new LintPatterns(List.of(lintPattern0, lintPattern1));

        Lint<?> lint = mockLint("a.b.c.SomeLinter", "SCHEMA.TABLE");

        // WHEN
        boolean matches = lintPatterns.matches(lint);
        boolean notMatches = lintPatterns.notMatches(lint);

        // THEN
        assertThat(matches).isTrue();
        assertThat(notMatches).isFalse();
    }

    @Test
    @DisplayName("GIVEN two pattern sets WHEN combining THEN match the union of both")
    void shouldCombinePatterns() {
        // GIVEN
        LintPatterns left = new LintPatterns(List.of(
                new LintPattern("a.b.c.SomeLinter", "SCHEMA.TABLE0")));
        LintPatterns right = new LintPatterns(List.of(
                new LintPattern("a.b.c.SomeOtherLinter", "SCHEMA.TABLE1")));

        // WHEN
        LintPatterns combined = left.plus(right);

        // THEN
        assertThat(combined.matches(mockLint("a.b.c.SomeLinter", "SCHEMA.TABLE0"))).isTrue();
        assertThat(combined.matches(mockLint("a.b.c.SomeOtherLinter", "SCHEMA.TABLE1"))).isTrue();
        assertThat(combined.matches(mockLint("a.b.c.Unknown", "SCHEMA.TABLE2"))).isFalse();
    }

    @Test
    @DisplayName("GIVEN an empty pattern set WHEN combining THEN keep the other set")
    void shouldCombineWithEmpty() {
        // GIVEN
        LintPatterns patterns = new LintPatterns(List.of(
                new LintPattern("a.b.c.SomeLinter", "SCHEMA.TABLE0")));

        // WHEN / THEN
        assertThat(LintPatterns.EMPTY.plus(patterns)).isSameAs(patterns);
        assertThat(patterns.plus(LintPatterns.EMPTY)).isSameAs(patterns);
    }

    @Test
    @DisplayName("GIVEN a set of lint patterns WHEN dropping matching lints from a stream THEN only non-matching lints remain")
    void dropMatching() {
        // GIVEN
        LintPatterns lintPatterns = new LintPatterns(List.of(
                new LintPattern("a.b.c.SomeLinter", "SCHEMA.TABLE0")));

        Lint<?> lint0 = mockLint("a.b.c.SomeLinter", "SCHEMA.TABLE0");
        Lint<?> lint1 = mockLint("a.b.c.SomeOtherLinter", "SCHEMA.TABLE1");

        Stream<Lint<? extends Serializable>> lints = Stream.of(lint0, lint1);

        // WHEN
        Stream<Lint<? extends Serializable>> result = lintPatterns.dropMatching(lints);

        // THEN
        assertThat(result)
                .doesNotContain(lint0)
                .contains(lint1);
    }
}
