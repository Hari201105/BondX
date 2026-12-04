# BondX Frontend

React + TypeScript dashboard for the **BondX High-Precision Bond Pricing Engine**.

All fixed-income calculations, YTM solving, risk analytics, market valuation, and isoelastic scenario evaluations execute on the Java 21 / Spring Boot (`BigDecimal DECIMAL128`) backend via REST APIs under `/api/v1`. Numeric inputs and responses are parsed and serialized using `lossless-json` so decimal values remain exact strings without IEEE-754 floating-point truncation before reaching the backend.

## Prerequisites

- **Node.js 18+** (tested with Node 22 / npm 11)
- **Java 21+** and packaged BondX backend (`target/bondx.jar`)

## Environment Configuration

Copy `.env.example` to `.env` (already preconfigured for local development):

```env
VITE_API_BASE_URL=http://localhost:8080/api/v1
```

## Run Locally

1. Start the BondX REST API backend from the repository root:

```powershell
java -jar target/bondx.jar --server
```

2. Install frontend dependencies and start the Vite development server:

```powershell
cd frontend
npm install
npm run dev
```

Or run both backend and frontend together from the repository root:

```powershell
.\run-bondx-dev.ps1
```

Open [http://localhost:5175](http://localhost:5175) in your browser.

## Production Build

```powershell
cd frontend
npm run build
```

## Notes on Financial Precision

- Form fields store decimal inputs as strings and serialize JSON numbers through `lossless-json` (`LosslessNumber`) directly to Spring Jackson `BigDecimal`.
- API JSON responses are parsed using `lossless-json`, preserving exact decimal strings returned by the server.
- Charts (`recharts`) convert values to `Number` strictly for visual plotting and never send approximated numbers back to the backend.
