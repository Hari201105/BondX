<#
.SYNOPSIS
    Starts both the BondX REST API backend (--server) and Vite React frontend dev server.
#>
[CmdletBinding()]
param(
    [int]$BackendPort = 8080,
    [int]$FrontendPort = 5175
)

$ErrorActionPreference = "Stop"
$RepoRoot = $PSScriptRoot
$FrontendDir = Join-Path $RepoRoot "frontend"
$JarPath = Join-Path $RepoRoot "target\bondx.jar"

function Get-JavaMajorVersion {
    param([string]$JavaExe)
    if (-not (Test-Path $JavaExe)) { return 0 }
    try {
        $prevEap = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        $output = & $JavaExe -version 2>&1 | Out-String
        $ErrorActionPreference = $prevEap
        if ($output -match 'version "(\d+)(?:\.(\d+))?') {
            $major = [int]$Matches[1]
            if ($major -eq 1 -and $Matches[2]) { return [int]$Matches[2] }
            return $major
        }
    } catch { }
    return 0
}

function Resolve-Java21Home {
    $candidates = New-Object System.Collections.Generic.List[string]
    if ($env:JAVA_HOME) { $candidates.Add($env:JAVA_HOME) }
    $cmd = Get-Command java -ErrorAction SilentlyContinue
    if ($cmd) {
        $parent = Split-Path (Split-Path $cmd.Source -Parent) -Parent
        $candidates.Add($parent)
    }
    foreach ($root in @(
        "C:\Program Files\Java",
        "C:\Program Files\Eclipse Adoptium",
        "C:\Program Files\Microsoft",
        "C:\Program Files\Amazon Corretto",
        "C:\Program Files\Zulu"
    )) {
        if (Test-Path $root) {
            Get-ChildItem -Path $root -Directory -ErrorAction SilentlyContinue |
                Sort-Object Name -Descending |
                ForEach-Object { $candidates.Add($_.FullName) }
        }
    }
    foreach ($dir in ($candidates | Select-Object -Unique)) {
        $javaExe = Join-Path $dir "bin\java.exe"
        if ((Get-JavaMajorVersion -JavaExe $javaExe) -ge 21) {
            return $dir
        }
    }
    return $null
}

function Test-JarStale {
    param([string]$PathToJar)
    if (-not (Test-Path $PathToJar)) { return $true }
    $jarTime = (Get-Item $PathToJar).LastWriteTimeUtc
    $watchItems = @(
        (Get-Item (Join-Path $RepoRoot "pom.xml")),
        (Get-ChildItem -Path (Join-Path $RepoRoot "src\main") -Recurse -File -ErrorAction SilentlyContinue)
    ) | ForEach-Object { $_ }
    foreach ($item in $watchItems) {
        if ($item.LastWriteTimeUtc -gt $jarTime) { return $true }
    }
    return $false
}

$java21Home = Resolve-Java21Home
if (-not $java21Home) {
    [Console]::Error.WriteLine("Error: Java 21 or newer is required to run BondX backend.")
    exit 1
}
$env:JAVA_HOME = $java21Home
$env:Path = (Join-Path $java21Home "bin") + ";" + $env:Path
$javaExe = Join-Path $java21Home "bin\java.exe"

if (Test-JarStale -PathToJar $JarPath) {
    Write-Host "Building BondX backend JAR (missing or stale)..."
    Push-Location $RepoRoot
    try {
        & .\mvnw.cmd -B package -DskipTests
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    } finally {
        Pop-Location
    }
}

if (-not (Test-Path (Join-Path $FrontendDir "node_modules"))) {
    Write-Host "Installing frontend dependencies..."
    Push-Location $FrontendDir
    try {
        npm install
        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    } finally {
        Pop-Location
    }
}

$backendOut = [System.IO.Path]::GetTempFileName()
$backendErr = [System.IO.Path]::GetTempFileName()

Write-Host "Starting BondX backend server on http://localhost:$BackendPort ..."
$backendProc = Start-Process -FilePath $javaExe `
    -ArgumentList @("-jar", $JarPath, "--server", "--server.port=$BackendPort") `
    -WorkingDirectory $RepoRoot `
    -NoNewWindow -PassThru `
    -RedirectStandardOutput $backendOut `
    -RedirectStandardError $backendErr

try {
    $healthUrl = "http://localhost:$BackendPort/api/v1/health"
    $ready = $false
    for ($i = 0; $i -lt 60; $i++) {
        if ($backendProc.HasExited) {
            [Console]::Error.WriteLine("Error: BondX backend exited during startup (exit code $($backendProc.ExitCode)).")
            Get-Content $backendOut, $backendErr -ErrorAction SilentlyContinue | ForEach-Object { [Console]::Error.WriteLine($_) }
            exit $(if ($backendProc.ExitCode -ne 0) { $backendProc.ExitCode } else { 1 })
        }
        try {
            $resp = Invoke-WebRequest -UseBasicParsing -Uri $healthUrl -TimeoutSec 2
            if ($resp.StatusCode -eq 200) {
                $ready = $true
                break
            }
        } catch {
            Start-Sleep -Milliseconds 500
        }
    }

    if (-not $ready) {
        [Console]::Error.WriteLine("Error: Timed out waiting for BondX backend at $healthUrl.")
        Get-Content $backendOut, $backendErr -ErrorAction SilentlyContinue | ForEach-Object { [Console]::Error.WriteLine($_) }
        exit 1
    }

    Write-Host "BondX backend is UP at http://localhost:$BackendPort/api/v1"
    Write-Host "Starting Vite frontend on http://localhost:$FrontendPort (strictPort)..."

    $viteBin = Join-Path $FrontendDir "node_modules\vite\bin\vite.js"
    Push-Location $FrontendDir
    try {
        $ErrorActionPreference = "Continue"
        & node $viteBin --port $FrontendPort --strictPort
        exit $LASTEXITCODE
    } finally {
        Pop-Location
    }
} finally {
    if ($backendProc -and -not $backendProc.HasExited) {
        Write-Host "Stopping BondX backend server (PID $($backendProc.Id))..."
        Stop-Process -Id $backendProc.Id -Force
    }
    Remove-Item $backendOut, $backendErr -ErrorAction SilentlyContinue
}
