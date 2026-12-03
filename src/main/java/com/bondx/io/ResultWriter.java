package com.bondx.io;

import com.bondx.io.model.BatchEvaluationResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Writes {@link BatchEvaluationResult} payloads to JSON files, safely creating output directories.
 */
@Component
public class ResultWriter {

    private final ObjectMapper objectMapper;

    public ResultWriter(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    /**
     * Serializes {@code result} as formatted JSON to {@code outputPath}.
     */
    public void write(Path outputPath, BatchEvaluationResult result) {
        if (outputPath == null) {
            throw new BatchIoException("Output file path must not be null");
        }
        Objects.requireNonNull(result, "result must not be null");

        try {
            Path parent = outputPath.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            objectMapper.writeValue(outputPath.toFile(), result);
        } catch (IOException ex) {
            throw new BatchIoException("Failed to write batch output file " + outputPath + ": " + ex.getMessage(), ex);
        }
    }
}
