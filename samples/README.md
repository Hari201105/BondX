# Synthetic Sample Evaluation Data

All files in `samples/` are **synthetic** test inputs generated for demonstrating and validating BondX batch CLI execution. They do not represent live market quotes or empirically calibrated bond demand.

- `portfolio.json`: Mixed valid/invalid synthetic batch covering regular par, zero-coupon, premium, discount, negative-yield, short first-stub, market-valuation (derived yield + spread), isoelastic yield-shock elasticity scenario, and invalid `faceValue` record handling.
