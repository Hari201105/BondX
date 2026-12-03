package com.bondx.io;

import com.bondx.io.model.BatchEvaluationRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Reads and validates batch evaluation JSON files into {@link BatchEvaluationRequest}.
 */
@Component
public class PortfolioReader {

    private final ObjectMapper objectMapper;

    public PortfolioReader(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    /**
     * Reads a batch evaluation JSON file from {@code inputPath}.
     *
     * @throws BatchIoException if the file does not exist, cannot be read, contains invalid JSON,
     *                          or omits required top-level batch fields
     */
    public BatchEvaluationRequest read(Path inputPath) {
        if (inputPath == null) {
            throw new BatchIoException("Input file path must not be null");
        }
        if (!Files.exists(inputPath)) {
            throw new BatchIoException("Input file does not exist: " + inputPath);
        }
        if (!Files.isRegularFile(inputPath) || !Files.isReadable(inputPath)) {
            throw new BatchIoException("Input path is not a readable file: " + inputPath);
        }

        try {
            BatchEvaluationRequest request = objectMapper.readValue(inputPath.toFile(), BatchEvaluationRequest.class);
            if (request == null) {
                throw new BatchIoException("Input JSON produced a null batch request: " + inputPath);
            }
            if (request.schemaVersion() != null
                    && !BatchEvaluationRequest.CURRENT_SCHEMA_VERSION.equals(request.schemaVersion())) {
                throw new BatchIoException(
                        "Unsupported batch schemaVersion '" + request.schemaVersion()
                                + "'; expected '" + BatchEvaluationRequest.CURRENT_SCHEMA_VERSION + "'");
            }
            if (request.bonds() == null) {
                throw new BatchIoException("Batch input JSON must include a 'bonds' array");
            }
            return request;
        } catch (JsonProcessingException ex) {
            throw new BatchIoException("Invalid batch JSON in " + inputPath + ": " + ex.getOriginalMessage(), ex);
        } catch (IOException ex) {
            throw new BatchIoException("Failed to read batch input file " + inputPath + ": " + ex.getMessage(), ex);
        }
    }
}
