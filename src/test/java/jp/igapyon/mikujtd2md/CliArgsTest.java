package jp.igapyon.mikujtd2md;

import java.io.File;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CliArgsTest {
    private static CliArgs parse(String... args) {
        return CliArgs.parse(args);
    }

    @Test void treatsSingleDashAsAPathAndAllowsExplicitDashPrefixedNames() {
        CliArgs result = parse("--out", "-", "--summary-out=-report", "--", "-input.jtd");
        assertEquals(Paths.get("-input.jtd"), result.input);
        assertEquals(Paths.get("-"), result.output);
        assertEquals(Paths.get("-report"), result.summaryPath);
        assertThrows(CliArgs.UsageError.class, () -> parse("x", "--out", "--summary"));
        assertThrows(CliArgs.UsageError.class, () -> parse("x", "--out", "-report"));
    }

    @Test void validatesOnlyTheLastFrontMatterValue() {
        assertFalse(parse("x", "--front-matter", "bad", "--front-matter=exclude").frontMatter);
        assertTrue(parse("x", "--front-matter=exclude", "--front-matter", "include").frontMatter);
        assertThrows(CliArgs.UsageError.class, () -> parse("x", "--front-matter=include", "--front-matter=bad"));
    }

    @Test void neverTurnsADirectoryOperandIntoAnOutputFile() {
        for (String option : new String[] {"--out", "--summary-out"}) {
            for (String value : new String[] {"result/", "result/.", "result/..", "result" + File.separator}) {
                assertThrows(CliArgs.UsageError.class, () -> parse("x", option, value), option + " " + value);
            }
        }
        assertThrows(CliArgs.UsageError.class, () -> parse("x", "--assets-dir", "result/."));
        assertEquals(Paths.get("images"), parse("x", "--assets-dir", "images/").assets);
    }

    @Test void rejectsRepeatedAndAliasedOutputPaths() {
        assertThrows(CliArgs.UsageError.class, () -> parse("x", "--out", "a", "--out", "b"));
        assertThrows(CliArgs.UsageError.class, () -> parse("x", "--out", "./x"));
        assertThrows(CliArgs.UsageError.class, () -> parse("x", "--out", "a", "--summary-out", "sub/../a"));
        assertThrows(CliArgs.UsageError.class, () -> parse("x", "--assets-dir", "a", "--assets-dir", "b"));
    }
}
