# BondX – Project Development Rules

## Project Objective
Build BondX, a deterministic, high-precision, high-throughput bond pricing engine for Yubi Engineering Campus Challenge – Problem 1.

## Mandatory Submission Requirements
The repository MUST contain these top-level items:

- README.md
- SUBMISSION.md
- Dockerfile
- src/
- tests/

Do not rename or remove these directories.

## Technology Stack
- Java 21
- Spring Boot
- Maven with Maven Wrapper
- BigDecimal for financial calculations
- java.time for date calculations
- JUnit 5 for automated tests
- Docker for reproducible execution

## Engineering Rules

1. Follow clean object-oriented design and separation of responsibilities.
2. Never hardcode expected bond prices or evaluation outputs.
3. Use BigDecimal for monetary and financial calculations.
4. Explicitly define precision, rounding and scale policies.
5. Use appropriate financial day-count conventions.
6. Generate cash flows dynamically from bond terms.
7. Make pricing calculations deterministic.
8. Validate all user inputs.
9. Handle invalid dates, leap years, irregular coupon periods and zero-coupon bonds.
10. Avoid unnecessary dependencies and external services.
11. Pin dependency versions.
12. Add automated tests for every important calculation.
13. Never claim a benchmark has passed without actually executing it.
14. Document assumptions and limitations.

## Evaluation Requirements

- Provide one-command execution on sample evaluation data.
- Complete the sample execution within three minutes.
- Include automated unit, edge-case and invariant tests.
- Support unseen inputs and stress workloads.
- Document performance benchmarks and test environment.
- Maintain an AI assistance audit log.

## Development Workflow

Before implementing any major feature:

1. Explain the design.
2. Identify relevant financial formulas.
3. List edge cases.
4. Propose the implementation.
5. Add automated tests.
6. Execute the tests.
7. Review the generated changes.

Do not implement the entire application in one step. Build and verify one module at a time.