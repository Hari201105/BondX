# BondX Evaluation Fixtures & Verification Scripts

This root `tests/` directory contains end-to-end verification assets for the BondX packaged JAR and Docker container. Automated JUnit 5 unit, edge-case, invariant, and benchmark tests live under standard Maven `src/test/java`.

## Contents

- `fixtures/evaluation-verify.json`: Independent synthetic evaluation portfolio (par bond, zero-coupon bond, derived-yield market valuation, unit-elastic scenario, and invalid settlement date record).
- `scripts/verify-bondx.ps1`: Windows PowerShell end-to-end verification suite checking sample execution, sequential vs. parallel determinism, `evaluation-verify.json` expected values/error codes, and non-zero exit behavior.
- `scripts/verify-bondx.sh`: POSIX shell verification script for Linux/macOS/CI environments.

## Running Verification

```powershell
# Full JUnit 5 unit, edge-case, JSON, CLI, and integration tests
.\mvnw.cmd clean test

# Reproducible 100 / 1,000 / 10,000 bond benchmark + parallel JSON equality check
.\mvnw.cmd test "-Dtest.excludedGroups=none" "-Dgroups=benchmark"

# Packaged JAR end-to-end verification
.\tests\scripts\verify-bondx.ps1
```
