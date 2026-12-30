package jp.igapyon.mikujtd2md;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Set;

final class CliArgs {
    Path input;
    Path output;
    Path assets;
    Path summaryPath;
    boolean summary;
    boolean verbose;
    boolean frontMatter = true;

    static final class UsageError extends IllegalArgumentException {
        UsageError(String message) { super(message); }
    }

    static CliArgs parse(String[] args) {
        CliArgs result = new CliArgs();
        boolean positionalsOnly = false;
        String mode = "include";
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (!positionalsOnly && arg.equals("--")) {
                positionalsOnly = true;
                continue;
            }
            if (positionalsOnly || !arg.startsWith("-") || arg.equals("-")) {
                if (result.input != null || arg.isEmpty()) throw inputError();
                result.input = Paths.get(arg);
                continue;
            }
            int equals = arg.indexOf('=');
            String option = equals < 0 ? arg : arg.substring(0, equals);
            if (option.equals("--summary") || option.equals("--verbose")) {
                if (equals >= 0) throw new UsageError("Option '" + option + "' does not take an argument");
                if (option.equals("--summary")) result.summary = true;
                else result.verbose = true;
                continue;
            }
            switch (option) {
                case "--out": case "--assets-dir": case "--summary-out": case "--front-matter":
                    break;
                default:
                    throw new UsageError("Unknown option '" + option + "'. To specify a positional argument "
                            + "starting with a '-', place it at the end of the command after '--', as in '-- \"" + option + "\"");
            }
            String value;
            if (equals >= 0) value = arg.substring(equals + 1);
            else {
                if (i + 1 >= args.length) throw new UsageError("Option '" + option + " <value>' argument missing");
                value = args[++i];
                if (value.startsWith("-") && value.length() > 1) {
                    throw new UsageError("Option '" + option + "' argument is ambiguous.\n"
                            + "Did you forget to specify the option argument for '" + option + "'?\n"
                            + "To specify an option argument starting with a dash use '" + option + "=-XYZ'.");
                }
            }
            switch (option) {
                case "--out":
                    if (result.output != null || value.isEmpty()) throw pathError();
                    result.output = filePath(value);
                    break;
                case "--summary-out":
                    if (result.summaryPath != null || value.isEmpty()) throw pathError();
                    result.summaryPath = filePath(value);
                    break;
                case "--assets-dir":
                    if (result.assets != null || value.isEmpty()) throw new UsageError("Specify --assets-dir once.");
                    result.assets = Paths.get(value);
                    if (result.assets.endsWith(".") || result.assets.endsWith("..")) {
                        throw new UsageError("--assets-dir requires a new directory name.");
                    }
                    break;
                case "--front-matter":
                    mode = value;
                    break;
                default: throw new AssertionError(option);
            }
        }
        if (result.input == null) throw inputError();
        if (!mode.equals("include") && !mode.equals("exclude")) {
            throw new UsageError("--front-matter requires include or exclude.");
        }
        result.frontMatter = mode.equals("include");
        Set<Path> paths = new HashSet<>();
        for (Path path : new Path[] {result.input, result.output, result.summaryPath}) {
            if (path != null && !paths.add(path.toAbsolutePath().normalize())) throw pathError();
        }
        return result;
    }

    private static Path filePath(String value) {
        // Paths.get drops a trailing separator and could silently create a file instead.
        Path path = Paths.get(value);
        if (value.endsWith("/") || value.endsWith(File.separator) || path.endsWith(".") || path.endsWith("..")) {
            throw pathError();
        }
        return path;
    }

    private static UsageError inputError() {
        return new UsageError("Specify exactly one input file. Use --out <file> to save Markdown.");
    }

    private static UsageError pathError() {
        return new UsageError("Specify distinct input, Markdown and summary paths, each only once.");
    }
}
