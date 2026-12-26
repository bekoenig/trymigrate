package io.github.bekoenig.trymigrate.core.lint.script;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SqlStatementTextTest {

    @Test
    @DisplayName("GIVEN multiline SQL with comments WHEN normalizing THEN remove comments and keep line breaks")
    void normalize_comments() {
        String normalized = SqlStatementText.normalize(
                "-- leading\r\nSELECT 1; /* block\r\nDROP TABLE t */ SELECT 2; # trailing\r\nSELECT 3;");

        assertThat(normalized)
                .doesNotContain("leading", "block", "DROP TABLE", "trailing")
                .contains("SELECT 1;", "SELECT 2;", "SELECT 3;", "\r\n");
        assertThat(SqlStatementText.hasTopLevelKeyword(normalized, "DROP")).isFalse();
    }

    @Test
    @DisplayName("GIVEN nested or unterminated block comments WHEN normalizing THEN mask their contents")
    void normalize_nestedAndUnterminatedBlockComments() {
        String nested = SqlStatementText.normalize(
                "SELECT 1 /* outer /* inner DROP TABLE t */ still DROP TABLE u */;");
        String unterminated = SqlStatementText.normalize("SELECT 1 /* DROP TABLE t");

        assertThat(SqlStatementText.hasTopLevelKeyword(nested, "DROP")).isFalse();
        assertThat(nested).doesNotContain("outer", "inner", "still");
        assertThat(unterminated).doesNotContain("DROP TABLE");
    }

    @Test
    @DisplayName("GIVEN string and comment delimiters inside each other WHEN normalizing THEN keep string contents opaque")
    void normalize_stringAndCommentDelimiters() {
        String normalized = SqlStatementText.normalize(
                "SELECT '-- not comment', '/* not comment */', 'it''s DROP TABLE t'; DROP TABLE legacy;");

        assertThat(SqlStatementText.hasTopLevelKeyword(normalized, "DROP")).isTrue();
        assertThat(normalized)
                .doesNotContain("not comment", "it''s DROP TABLE t")
                .startsWith("SELECT '', '', ''; DROP TABLE legacy;");
    }

    @Test
    @DisplayName("GIVEN hash comments and SQL Server temp tables WHEN normalizing THEN distinguish both")
    void normalize_hashCommentsAndTempTables() {
        assertThat(SqlStatementText.normalize("# header\nSELECT 1;"))
                .isEqualTo(" \nSELECT 1;");
        assertThat(SqlStatementText.normalize("  #header\nSELECT 1;"))
                .doesNotContain("header");
        assertThat(SqlStatementText.normalize("SELECT 1; # trailing\nSELECT 2;"))
                .doesNotContain("trailing");
        assertThat(SqlStatementText.normalize("SELECT 1; #trailing\nSELECT 2;"))
                .contains("#trailing");
        assertThat(SqlStatementText.normalize(
                "CREATE TABLE #temp (id int); SELECT * FROM ##global;"))
                .contains("#temp", "##global");
    }

    @Test
    @DisplayName("GIVEN doubled quote delimiters WHEN normalizing THEN keep identifier and literal contents opaque")
    void normalize_quotedAndDollarDelimiters() {
        String quoted = SqlStatementText.normalize(
                "SELECT 'it''s DROP TABLE t', \"col\"\"DROP\", `tick``DROP`, [bracket]]DROP];");
        String dollar = SqlStatementText.normalize(
                "SELECT $$DROP TABLE t$$, $tag$DROP TABLE u$tag$;");

        assertThat(quoted).doesNotContain("DROP");
        assertThat(quoted).contains("ident", "''");
        assertThat(SqlStatementText.unquoteIdentifier("\"col\"\"DROP\"")).isEqualTo("col\"DROP");
        assertThat(SqlStatementText.unquoteIdentifier("`tick``DROP`")).isEqualTo("tick`DROP");
        assertThat(SqlStatementText.unquoteIdentifier("[bracket]]DROP]")).isEqualTo("bracket]DROP");
        assertThat(dollar).isEqualTo("SELECT '', '';");
    }

    @Test
    @DisplayName("GIVEN dollar quotes without a closing tag WHEN normalizing THEN document that content remains")
    void normalize_unclosedDollarQuoteBoundary() {
        String normalized = SqlStatementText.normalize("SELECT $tag$DROP TABLE t");

        assertThat(normalized).contains("DROP TABLE");
    }

    @Test
    @DisplayName("GIVEN backslash escapes WHEN normalizing THEN apply the dialect-agnostic heuristic")
    void normalize_backslashHeuristic() {
        String mysqlStyle = SqlStatementText.normalize("SELECT 'it\\'s DROP TABLE t';");
        String standardTrailingBackslash = SqlStatementText.normalize("SELECT 'C:\\'; SELECT 2;");

        assertThat(SqlStatementText.hasTopLevelKeyword(mysqlStyle, "DROP")).isFalse();
        assertThat(standardTrailingBackslash).isEqualTo("SELECT ''");
    }

    @Test
    @DisplayName("GIVEN comments and literals WHEN masking THEN preserve quoted identifiers and remove content")
    void maskCommentsAndStrings_preservesIdentifiers() {
        String masked = SqlStatementText.maskCommentsAndStrings(
                "SELECT 'DROP TABLE t', \"keep\"\"me\", `keep``me`, [keep]]me], "
                        + "/* nested /* DROP */ comment */ -- DROP\nFROM t; # DROP");

        assertThat(masked)
                .contains("\"keep\"\"me\"", "`keep``me`", "[keep]]me]", "FROM t;")
                .doesNotContain("DROP");
    }

    @Test
    @DisplayName("GIVEN block comments and strings WHEN stripping comments THEN preserve string contents")
    void stripComments_preservesStringsAndIdentifiers() {
        String stripped = SqlStatementText.stripComments(
                "-- heading\nCALL /* before */ ADMIN_CMD(/* arg */ "
                        + "'REORG -- keep /* keep */'); SELECT \"#keep\";");

        assertThat(stripped)
                .contains("ADMIN_CMD", "'REORG -- keep /* keep */'", "\"#keep\"")
                .doesNotContain("heading", "before", "arg");
    }

    @Test
    @DisplayName("GIVEN leading BOM and mixed comments WHEN stripping THEN return first executable content")
    void stripLeadingCommentsAndWhitespace_handlesBomAndNestedComments() {
        String stripped = SqlStatementText.stripLeadingCommentsAndWhitespace(
                "\uFEFF \t-- heading\r\n#hash\n/* outer /* inner */ end */\n SELECT 1;");

        assertThat(stripped).isEqualTo("SELECT 1;");
    }

    @Test
    @DisplayName("GIVEN only comments and empty statements WHEN checking executable content THEN return false")
    void hasExecutableContent_emptyStatementsWithComments() {
        assertThat(SqlStatementText.hasExecutableContent(null)).isFalse();
        assertThat(SqlStatementText.hasExecutableContent("-- only a comment\n/* block */ # hash"))
                .isFalse();
        assertThat(SqlStatementText.hasExecutableContent("; /* block */ ; -- tail\n;")).isFalse();
        assertThat(SqlStatementText.hasExecutableContent("/* note */ ; SELECT 1;")).isTrue();
    }

    @Test
    @DisplayName("GIVEN nested and quoted delimiters WHEN splitting top level THEN ignore inner delimiters")
    void splitTopLevel_handlesNestedAndDelimitedContent() {
        List<String> parts = SqlStatementText.splitTopLevel(
                "a, 'x,y', \"col,name\", `tick,name`, [bracket,name], f(a, b), arr[1], tail", ',');

        assertThat(parts)
                .map(String::trim)
                .isEqualTo(List.of(
                        "a", "'x,y'", "\"col,name\"", "`tick,name`", "[bracket,name]",
                        "f(a, b)", "arr[1]", "tail"));
        assertThat(SqlStatementText.splitTopLevel(
                "\"app.schema\".\"table,name\", c", ','))
                .map(String::trim)
                .isEqualTo(List.of("\"app.schema\".\"table,name\"", "c"));
    }

    @Test
    @DisplayName("GIVEN outer parentheses around strings WHEN unwrapping THEN inspect depth outside literals")
    void unwrapOuterParentheses_handlesStringsAndOperators() {
        assertThat(SqlStatementText.unwrapOuterParentheses("((a))")).isEqualTo("(a)");
        assertThat(SqlStatementText.unwrapOuterParentheses("(f(a))")).isEqualTo("f(a)");
        assertThat(SqlStatementText.unwrapOuterParentheses("(a) AND (b)")).isEqualTo("(a) AND (b)");
        assertThat(SqlStatementText.unwrapOuterParentheses("( ')' )")).isEqualTo("')'");
    }

    @Test
    @DisplayName("GIVEN quoted or parenthesized keyword text WHEN locating top-level words THEN skip it")
    void indexOfTopLevelWord_skipsNestedAndQuotedText() {
        String sql = "UPDATE t SET (set_col) = 'SET', note = f(set) WHERE id = 1";

        assertThat(SqlStatementText.indexOfTopLevelWord(sql, Set.of("SET"))).isEqualTo(9);
        assertThat(SqlStatementText.indexOfTopLevelWord(sql, Set.of("WHERE"))).isEqualTo(46);
        assertThat(SqlStatementText.indexOfTopLevelWord("UPDATE t SET x = (WHERE)", Set.of("WHERE")))
                .isEqualTo(-1);
    }

    @Test
    @DisplayName("GIVEN comments between words WHEN checking top-level phrases THEN tokenize normalized text")
    void topLevelPhrases_ignoreCommentsAndNestedKeywords() {
        String normalized = SqlStatementText.normalize(
                "UPDATE t SET x = f(WHERE 1 = 1) /* WHERE */;");
        String ddl = SqlStatementText.normalize("ALTER TABLE t /* comment */ ADD /* comment */ COLUMN x int;");

        assertThat(SqlStatementText.hasTopLevelKeyword(normalized, "WHERE")).isFalse();
        assertThat(SqlStatementText.hasPhrase(normalized, "WHERE")).isTrue();
        assertThat(SqlStatementText.hasTopLevelPhrase(ddl, "ADD", "COLUMN")).isTrue();
    }

    @Test
    @DisplayName("GIVEN multiple statements and terminators WHEN stripping THEN remove only trailing semicolons")
    void stripTrailingTerminator_removesRepeatedTerminators() {
        assertThat(SqlStatementText.stripTrailingTerminator("SELECT 1 ; ; \n"))
                .isEqualTo("SELECT 1");
        assertThat(SqlStatementText.stripTrailingTerminator("SELECT ';' ;"))
                .isEqualTo("SELECT ';'");
        assertThat(SqlStatementText.stripTrailingTerminator(null)).isEmpty();
    }

    @Test
    @DisplayName("GIVEN quoted and unquoted identifiers WHEN unquoting THEN unescape doubled delimiters")
    void unquoteIdentifier_handlesDialects() {
        assertThat(SqlStatementText.unquoteIdentifier("\"my\"\"table\"")).isEqualTo("my\"table");
        assertThat(SqlStatementText.unquoteIdentifier("`my``table`")).isEqualTo("my`table");
        assertThat(SqlStatementText.unquoteIdentifier("[my]]table]")).isEqualTo("my]table");
        assertThat(SqlStatementText.unquoteIdentifier("  plain_name  ")).isEqualTo("plain_name");
        assertThat(SqlStatementText.unquoteIdentifier("\"unclosed")).isEqualTo("\"unclosed");
        assertThat(SqlStatementText.unquoteIdentifier(null)).isEmpty();
    }

    @Test
    @DisplayName("GIVEN CTEs and leading comments WHEN finding first keyword THEN return the main statement keyword")
    void firstStatementKeyword_handlesCtesAndBoundaries() {
        String cte = SqlStatementText.normalize(
                "/* leading */ WITH RECURSIVE recent (id, name) AS MATERIALIZED "
                        + "(SELECT id, name FROM customers WHERE name = 'x'), "
                        + "wrapped AS NOT MATERIALIZED (SELECT id FROM recent) "
                        + "UPDATE customers SET status = 'archived' WHERE id IN (SELECT id FROM wrapped);");
        String lower = SqlStatementText.normalize("  with cte as (select 1) delete from customers;");

        assertThat(SqlStatementText.firstStatementKeyword(cte)).isEqualTo("UPDATE");
        assertThat(SqlStatementText.firstStatementKeyword(lower)).isEqualTo("DELETE");
        assertThat(SqlStatementText.firstStatementKeyword("WITH incomplete AS (SELECT 1)"))
                .isNull();
        assertThat(SqlStatementText.firstStatementKeyword("  -- comment\n")).isNull();
    }

}
