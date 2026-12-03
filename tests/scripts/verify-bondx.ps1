$ErrorActionPreference = "Stop"

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$Runner = Join-Path $RepoRoot "run-bondx.ps1"
$TempOut = Join-Path $RepoRoot "output\verify-temp"

New-Item -ItemType Directory -Force -Path $TempOut | Out-Null

Write-Host "1) Verifying --sample sequential vs parallel consistency..."
$seqSample = Join-Path $TempOut "sample-seq.json"
$parSample = Join-Path $TempOut "sample-par.json"

& $Runner --input (Join-Path $RepoRoot "samples\portfolio.json") --output $seqSample
if ($LASTEXITCODE -ne 0) { throw "Sample sequential run failed with exit code $LASTEXITCODE" }

& $Runner --input (Join-Path $RepoRoot "samples\portfolio.json") --output $parSample --parallel true
if ($LASTEXITCODE -ne 0) { throw "Sample parallel run failed with exit code $LASTEXITCODE" }

$seqJson = Get-Content $seqSample -Raw | ConvertFrom-Json
$parJson = Get-Content $parSample -Raw | ConvertFrom-Json

if ($seqJson.totalRecords -ne 8 -or $seqJson.successfulRecords -ne 7 -or $seqJson.failedRecords -ne 1) {
    throw "Unexpected sample counts: total=$($seqJson.totalRecords) success=$($seqJson.successfulRecords) failed=$($seqJson.failedRecords)"
}
if ($seqJson.results[0].pricing.cleanPrice -ne 100 -or $seqJson.results[0].pricing.dirtyPrice -ne 100) {
    throw "Expected par bond clean=dirty=100"
}
if ($seqJson.results[7].status -ne "FAILED" -or $seqJson.results[7].error.code -ne "INVALID_BOND_SPEC") {
    throw "Expected invalid record 7 to fail with INVALID_BOND_SPEC"
}
if (($seqJson.results | ConvertTo-Json -Depth 20 -Compress) -ne ($parJson.results | ConvertTo-Json -Depth 20 -Compress)) {
    throw "Sequential and parallel sample results differ!"
}

Write-Host "2) Verifying tests/fixtures/evaluation-verify.json..."
$evalOut = Join-Path $TempOut "eval-out.json"
& $Runner --input (Join-Path $RepoRoot "tests\fixtures\evaluation-verify.json") --output $evalOut
if ($LASTEXITCODE -ne 0) { throw "Evaluation fixture run failed with exit code $LASTEXITCODE" }

$evalJson = Get-Content $evalOut -Raw | ConvertFrom-Json
if ($evalJson.totalRecords -ne 4 -or $evalJson.successfulRecords -ne 3 -or $evalJson.failedRecords -ne 1) {
    throw "Unexpected eval counts"
}
if ([math]::Abs($evalJson.results[1].pricing.dirtyPrice - 792.093663) -gt 1e-6) {
    throw "Zero-coupon dirty price mismatch: $($evalJson.results[1].pricing.dirtyPrice)"
}
if ($evalJson.results[1].risk.macaulayDuration -ne 4) {
    throw "Zero-coupon Macaulay duration expected 4, got $($evalJson.results[1].risk.macaulayDuration)"
}
if ($evalJson.results[2].elasticity.scenarios[0].estimatedRevenue -ne 50000) {
    throw "Unit-elastic revenue invariance failed"
}
if ($evalJson.results[3].error.code -ne "INVALID_SETTLEMENT_DATE") {
    throw "Expected INVALID_SETTLEMENT_DATE, got $($evalJson.results[3].error.code)"
}

Write-Host "3) Verifying non-zero exit codes on invalid inputs..."
function Invoke-RunnerNegativeCheck {
    param(
        [string]$RunnerPath,
        [string[]]$RunnerArgs,
        [string]$LogDir,
        [string]$Label
    )
    $psExe = (Get-Process -Id $PID).Path
    $quotedArgs = @("-NoProfile", "-ExecutionPolicy", "Bypass", "-File", ('"' + $RunnerPath + '"'))
    foreach ($arg in $RunnerArgs) {
        $quotedArgs += ('"' + $arg + '"')
    }
    $stdoutLog = Join-Path $LogDir "$Label.out"
    $stderrLog = Join-Path $LogDir "$Label.err"
    $proc = Start-Process -FilePath $psExe -ArgumentList $quotedArgs `
        -NoNewWindow -Wait -PassThru `
        -RedirectStandardOutput $stdoutLog `
        -RedirectStandardError $stderrLog
    return $proc.ExitCode
}

$missingExit = Invoke-RunnerNegativeCheck -RunnerPath $Runner -RunnerArgs @("--input", (Join-Path $TempOut "missing.json"), "--output", $evalOut) -LogDir $TempOut -Label "missing"
$unknownExit = Invoke-RunnerNegativeCheck -RunnerPath $Runner -RunnerArgs @("--unknown-flag") -LogDir $TempOut -Label "unknown"

if ($missingExit -eq 0) { throw "Expected non-zero exit code for missing input file" }
if ($unknownExit -eq 0) { throw "Expected non-zero exit code for unknown flag" }

Remove-Item -Recurse -Force $TempOut
Write-Host "ALL BONDX VERIFICATION CHECKS PASSED."
exit 0
