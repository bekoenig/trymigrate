package io.github.bekoenig.trymigrate.core.internal.lint;

import schemacrawler.tools.lint.Lint;

import java.io.Serializable;
import java.util.List;
import java.util.stream.Stream;

public class LintPatterns {

    public static final LintPatterns EMPTY = new LintPatterns(List.of());

    private final List<LintPattern> lintPatterns;

    public LintPatterns(List<LintPattern> lintPatterns) {
        this.lintPatterns = lintPatterns;
    }

    public List<LintPattern> patterns() {
        return lintPatterns;
    }

    public boolean matches(Lint<? extends Serializable> lint) {
        return lintPatterns.stream().anyMatch(lintPattern -> lintPattern.matches(lint));
    }

    public boolean notMatches(Lint<? extends Serializable> lint) {
        return !matches(lint);
    }

    public Stream<Lint<? extends Serializable>> dropMatching(Stream<Lint<? extends Serializable>> lints) {
        return lints.filter(this::notMatches);
    }

    public boolean matches(String linterId) {
        return lintPatterns.stream().anyMatch(lintPattern -> lintPattern.matches(linterId));
    }

    public boolean notMatches(String linterId) {
        return !matches(linterId);
    }

}
