package com.bondx.io;

import com.bondx.io.model.BatchEvaluationRequest;
import com.bondx.io.model.BatchEvaluationResult;
import com.bondx.service.BatchEvaluationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.stereotype.Component;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Spring Boot CLI runner executing batch bond valuation from {@code --input} to {@code --output}.
 *
 * <p>Exits with status {@code 0} on valid batch execution (even if individual bond records fail),
 * {@code 2} on invalid CLI arguments, and {@code 1} on batch-level I/O or JSON parsing errors.
 */
@Component
public class BatchCliRunner implements CommandLineRunner, ExitCodeGenerator {

    private static final Logger log = LoggerFactory.getLogger(BatchCliRunner.class);

    private final PortfolioReader portfolioReader;
    private final ResultWriter resultWriter;
    private final BatchEvaluationService batchEvaluationService;
    private final boolean cliAutoRunEnabled;

    private volatile int exitCode = 0;

    public BatchCliRunner(
            PortfolioReader portfolioReader,
            ResultWriter resultWriter,
            BatchEvaluationService batchEvaluationService,
            @Value("${bondx.cli.enabled:true}") boolean cliAutoRunEnabled
    ) {
        this.portfolioReader = Objects.requireNonNull(portfolioReader, "portfolioReader must not be null");
        this.resultWriter = Objects.requireNonNull(resultWriter, "resultWriter must not be null");
        this.batchEvaluationService = Objects.requireNonNull(
                batchEvaluationService, "batchEvaluationService must not be null");
        this.cliAutoRunEnabled = cliAutoRunEnabled;
    }

    @Override
    public void run(String... args) {
        if (!cliAutoRunEnabled) {
            return;
        }
        this.exitCode = execute(args, System.out, System.err);
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }

    /**
     * Executes CLI arguments and returns the process exit code without terminating the JVM.
     */
    public int execute(String[] args, PrintStream out, PrintStream err) {
        CliOptions options;
        try {
            options = parseArgs(args);
        } catch (IllegalArgumentException ex) {
            err.println("Error: " + ex.getMessage());
            printHelp(err);
            return 2;
        }

        if (options.help()) {
            printHelp(out);
            return 0;
        }

        try {
            BatchEvaluationRequest request = portfolioReader.read(options.inputPath());
            BatchEvaluationResult result = batchEvaluationService.evaluate(request, options.parallel());
            resultWriter.write(options.outputPath(), result);

            out.printf("BondX Batch %s | status=%s | total=%d | success=%d | failed=%d | time=%d ms | output=%s%n",
                    result.batchId() != null ? result.batchId() : "N/A",
                    result.status(),
                    result.totalRecords(),
                    result.successfulRecords(),
                    result.failedRecords(),
                    result.executionTimeMillis(),
                    options.outputPath());
            return 0;
        } catch (BatchIoException ex) {
            log.error("Batch I/O or JSON error: {}", ex.getMessage());
            err.println("Batch failure: " + ex.getMessage());
            return 1;
        } catch (RuntimeException ex) {
            log.error("Unexpected batch execution failure", ex);
            err.println("Unexpected batch failure: " + ex.getMessage());
            return 1;
        }
    }

    static CliOptions parseArgs(String[] args) {
        if (args == null || args.length == 0) {
            throw new IllegalArgumentException("Missing required arguments --input and --output");
        }

        Path input = null;
        Path output = null;
        boolean help = false;
        boolean parallel = false;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--help".equals(arg) || "-h".equals(arg)) {
                help = true;
            } else if ("--input".equals(arg)) {
                input = Path.of(nextValue(args, ++i, "--input"));
            } else if (arg.startsWith("--input=")) {
                input = Path.of(requireNonEmpty(arg.substring("--input=".length()), "--input"));
            } else if ("--output".equals(arg)) {
                output = Path.of(nextValue(args, ++i, "--output"));
            } else if (arg.startsWith("--output=")) {
                output = Path.of(requireNonEmpty(arg.substring("--output=".length()), "--output"));
            } else if ("--parallel".equals(arg)) {
                parallel = Boolean.parseBoolean(nextValue(args, ++i, "--parallel"));
            } else if (arg.startsWith("--parallel=")) {
                parallel = Boolean.parseBoolean(requireNonEmpty(arg.substring("--parallel=".length()), "--parallel"));
            } else {
                throw new IllegalArgumentException("Unknown argument: " + arg);
            }
        }

        if (!help) {
            if (input == null) {
                throw new IllegalArgumentException("Missing required --input <path> argument");
            }
            if (output == null) {
                throw new IllegalArgumentException("Missing required --output <path> argument");
            }
        }
        return new CliOptions(help, input, output, parallel);
    }

    private static String nextValue(String[] args, int index, String flag) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Missing value for " + flag);
        }
        return requireNonEmpty(args[index], flag);
    }

    private static String requireNonEmpty(String value, String flag) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Empty value for " + flag);
        }
        return value;
    }

    private static void printHelp(PrintStream stream) {
        stream.println("BondX High-Precision Bond Pricing Engine CLI");
        stream.println("Usage:");
        stream.println("  java -jar target/bondx.jar --input <portfolio.json> --output <results.json> [--parallel true|false]");
        stream.println("  java -jar target/bondx.jar --help");
        stream.println("Options:");
        stream.println("  --input <path>      Path to input batch JSON file (required)");
        stream.println("  --output <path>     Path to output results JSON file (required)");
        stream.println("  --parallel <bool>   Enable ordered parallel batch evaluation (default: false)");
        stream.println("  -h, --help          Show this help message and exit");
    }

    record CliOptions(boolean help, Path inputPath, Path outputPath, boolean parallel) {
    }
}
