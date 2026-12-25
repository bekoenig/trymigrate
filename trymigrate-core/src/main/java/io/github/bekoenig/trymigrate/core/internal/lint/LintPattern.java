package io.github.bekoenig.trymigrate.core.internal.lint;

import schemacrawler.tools.lint.Lint;

import java.io.Serializable;

public record LintPattern(String linterId, String objectName) {

    public static final String DEFAULT_OBJECT_NAME = ".*";

    public boolean matches(Lint<? extends Serializable> lint) {
        return lint.getLinterId().matches(linterId) && lint.getObjectName().matches(objectName);
    }

    public boolean matches(String linterId) {
        return linterId.matches(this.linterId);
    }

}
