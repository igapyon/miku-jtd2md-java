package jp.igapyon.mikujtd2md;

import java.io.IOException;
import java.io.InputStream;

public final class Cli {
    private Cli() {}

    public static void main(String[] args) {
        if (System.getProperty("log4j.provider") == null) {
            System.setProperty("log4j.provider", "org.apache.logging.log4j.simple.internal.SimpleProvider");
        }
        try {
            run(args);
        } catch (IOException | RuntimeException error) {
            for (Throwable cleanup : error.getSuppressed()) {
                System.err.println("Cleanup failed: " + cleanup.getMessage());
            }
            System.err.println("Error: " + error.getMessage());
            if (error instanceof CliArgs.UsageError) System.err.println("Run miku-jtd2md --help for usage.");
            System.exit(1);
        }
    }

    private static void run(String[] args) throws IOException {
        if (args.length == 1 && args[0].equals("--help")) {
            try (InputStream help = Cli.class.getResourceAsStream("cli-help.txt")) {
                if (help == null) throw new IOException("CLI help is missing");
                byte[] buffer = new byte[4096];
                int read;
                while ((read = help.read(buffer)) != -1) System.out.write(buffer, 0, read);
            }
            return;
        }
        String version = Cli.class.getPackage().getImplementationVersion();
        if (version == null) version = "0.1.0-SNAPSHOT";
        if (args.length == 1 && args[0].equals("--version")) {
            System.out.println("miku-jtd2md " + version);
            return;
        }

        CliArgs options = CliArgs.parse(args);
        long start = System.nanoTime();
        if (options.verbose) System.err.println("verbose: reading " + options.input);
        JtdConverter.Result result = JtdConverter.convert(options.input, options.assets == null ? null
                : image -> CliOutput.imagePath(image, options.assets, options.output));
        String markdown = options.frontMatter
                ? CliOutput.addFrontMatter(result.getMarkdown(), options.input, version) : result.getMarkdown();
        String report = CliOutput.summary(markdown, result.getWarnings(), result.getNotices());
        CliOutput.writeFiles(options, markdown, report, result.getImages());
        if (options.output == null) System.out.write(CliOutput.utf8(markdown));
        if (options.summary) System.out.write(CliOutput.utf8(report));
        for (String notice : result.getNotices()) System.err.println("Notice: " + notice);
        for (String warning : result.getWarnings()) System.err.println("Warning: " + warning);
        if (options.verbose) {
            System.err.println("verbose: wrote " + (options.output == null ? "stdout" : options.output)
                    + " in " + Math.round((System.nanoTime() - start) / 1e6) + " ms");
        }
    }
}
