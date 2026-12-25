package io.github.bekoenig.trymigrate.database.db2.lint.script;

import io.github.bekoenig.trymigrate.core.lint.script.SqlStatementText;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class UtilityStatementSupport {

    private static final Pattern ADMIN_CMD = Pattern.compile(
            "(?is)^\\s*CALL\\s+SYSPROC\\s*\\.\\s*ADMIN_CMD\\s*\\(\\s*'((?:''|[^'])*)'.*$");

    private UtilityStatementSupport() {
    }

    static boolean isCommand(String statement, String keyword, boolean detectAdminCmd) {
        String normalized = SqlStatementText.normalize(statement);
        String firstKeyword = SqlStatementText.firstStatementKeyword(normalized);
        if (keyword.equalsIgnoreCase(firstKeyword)) {
            return true;
        }
        if (!detectAdminCmd || !"CALL".equalsIgnoreCase(firstKeyword)) {
            return false;
        }
        String withoutComments = SqlStatementText.stripComments(statement);
        Matcher matcher = ADMIN_CMD.matcher(withoutComments);
        if (!matcher.matches()) {
            return false;
        }
        String argument = matcher.group(1).replace("''", "'").toUpperCase(Locale.ROOT);
        return Pattern.compile("(?is)^\\s*" + Pattern.quote(keyword) + "(?:\\s|$).*")
                .matcher(argument)
                .matches();
    }

}
