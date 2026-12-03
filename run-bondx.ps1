<#
.SYNOPSIS
    One-command Windows PowerShell runner for BondX.

.EXAMPLE
    .\run-bondx.ps1 --sample
    .\run-bondx.ps1 --input samples/portfolio.json --output output/results.json
    .\run-bondx.ps1 --input samples/portfolio.json --output output/results.json --parallel true
#>

$ErrorActionPreference = "Stop"
$RepoRoot = $PSScriptRoot
$CallerCwd = (Get-Location).Path

function Show-Usage {
    param([System.IO.TextWriter]$Writer = [Console]::Out)
    $Writer.WriteLine("BondX Windows Runner")
    $Writer.WriteLine("Usage:")
    $Writer.WriteLine("  run-bondx.ps1 --sample [--parallel true|false]")
    $Writer.WriteLine("  run-bondx.ps1 --input <portfolio.json> --output <results.json> [--parallel true|false]")
    $Writer.WriteLine("  run-bondx.ps1 --help")
}

function Get-JavaMajorVersion {
    param([string]$JavaExe)
    $output = & cmd /c "`"$JavaExe`" -version 2>&1"
    if ($LASTEXITCODE -ne 0) {
        return $null
    }
    $text = ($output | Out-String)
    if ($text -match 'version "(\d+)(?:\.(\d+))?') {
        $major = [int]$Matches[1]
        if ($major -eq 1 -and $Matches[2]) {
            return [int]$Matches[2]
        }
        return $major
    }
    return $null
}

function Resolve-Java21Home {
    $candidates = New-Object System.Collections.Generic.List[string]
    if ($env:JAVA_HOME) {
        $candidates.Add($env:JAVA_HOME)
    }
    $cmdJava = Get-Command java -ErrorAction SilentlyContinue
    if ($cmdJava) {
        $binDir = Split-Path -Parent $cmdJava.Source
        $candidates.Add((Split-Path -Parent $binDir))
    }
    foreach ($base in @("C:\Program Files\Java", "C:\Program Files\Eclipse Adoptium", "C:\Program Files\Microsoft")) {
        if (Test-Path $base) {
            Get-ChildItem -Path $base -Directory -Filter "*21*" -ErrorAction SilentlyContinue |
                ForEach-Object { $candidates.Add($_.FullName) }
        }
    }

    foreach ($homeDir in ($candidates | Select-Object -Unique)) {
        $javaExe = Join-Path $homeDir "bin\java.exe"
        if (Test-Path $javaExe) {
            $major = Get-JavaMajorVersion -JavaExe $javaExe
            if ($major -ge 21) {
                return $homeDir
            }
        }
    }
    return $null
}

function Test-JarStale {
    param([string]$JarPath)
    if (-not (Test-Path $JarPath)) {
        return $true
    }
    $jarTime = (Get-Item $JarPath).LastWriteTimeUtc
    $pomTime = (Get-Item (Join-Path $RepoRoot "pom.xml")).LastWriteTimeUtc
    if ($pomTime -gt $jarTime) {
        return $true
    }
    $srcDir = Join-Path $RepoRoot "src"
    $newerSource = Get-ChildItem -Path $srcDir -Recurse -File |
        Where-Object { $_.LastWriteTimeUtc -gt $jarTime } |
        Select-Object -First 1
    return ($null -ne $newerSource)
}

function Resolve-CallerPath {
    param([string]$PathValue)
    if ([System.IO.Path]::IsPathRooted($PathValue)) {
        return [System.IO.Path]::GetFullPath($PathValue)
    }
    return [System.IO.Path]::GetFullPath([System.IO.Path]::Combine($CallerCwd, $PathValue))
}

# Parse CLI arguments
$inputPath = $null
$outputPath = $null
$parallel = $false
$sampleMode = $false
$helpMode = $false

if ($args.Count -eq 0) {
    [Console]::Error.WriteLine("Error: Missing arguments. Pass --sample or --input/--output.")
    Show-Usage -Writer ([Console]::Error)
    exit 2
}

for ($i = 0; $i -lt $args.Count; $i++) {
    $arg = [string]$args[$i]
    switch -Regex ($arg) {
        '^(-h|--help|-Help)$' { $helpMode = $true }
        '^(--sample|-Sample)$' { $sampleMode = $true }
        '^(--input|-InputPath)$' {
            if ($i + 1 -ge $args.Count) {
                [Console]::Error.WriteLine("Error: Missing value for $arg")
                Show-Usage -Writer ([Console]::Error)
                exit 2
            }
            $inputPath = [string]$args[++$i]
        }
        '^--input=(.+)$' { $inputPath = $Matches[1] }
        '^(--output|-OutputPath)$' {
            if ($i + 1 -ge $args.Count) {
                [Console]::Error.WriteLine("Error: Missing value for $arg")
                Show-Usage -Writer ([Console]::Error)
                exit 2
            }
            $outputPath = [string]$args[++$i]
        }
        '^--output=(.+)$' { $outputPath = $Matches[1] }
        '^(--parallel|-Parallel)$' {
            if ($i + 1 -lt $args.Count -and $args[$i + 1] -match '^(true|false)$') {
                $parallel = [bool]::Parse([string]$args[++$i])
            } else {
                $parallel = $true
            }
        }
        '^--parallel=(true|false)$' { $parallel = [bool]::Parse($Matches[1]) }
        default {
            [Console]::Error.WriteLine("Error: Unknown argument '$arg'")
            Show-Usage -Writer ([Console]::Error)
            exit 2
        }
    }
}

if ($helpMode) {
    Show-Usage -Writer ([Console]::Out)
    exit 0
}

if ($sampleMode) {
    if ($inputPath -or $outputPath) {
        [Console]::Error.WriteLine("Error: --sample cannot be combined with --input or --output")
        Show-Usage -Writer ([Console]::Error)
        exit 2
    }
    $resolvedInput = Join-Path $RepoRoot "samples\portfolio.json"
    $resolvedOutput = Join-Path $RepoRoot "output\results.json"
} else {
    if ([string]::IsNullOrWhiteSpace($inputPath) -or [string]::IsNullOrWhiteSpace($outputPath)) {
        [Console]::Error.WriteLine("Error: Both --input and --output are required (or pass --sample).")
        Show-Usage -Writer ([Console]::Error)
        exit 2
    }
    $resolvedInput = Resolve-CallerPath -PathValue $inputPath
    $resolvedOutput = Resolve-CallerPath -PathValue $outputPath
}

$java21Home = Resolve-Java21Home
if (-not $java21Home) {
    [Console]::Error.WriteLine("Error: Java 21 or newer is required but was not found in JAVA_HOME, PATH, or standard JDK directories.")
    exit 1
}

$env:JAVA_HOME = $java21Home
$env:Path = (Join-Path $java21Home "bin") + ";" + $env:Path

$jarPath = Join-Path $RepoRoot "target\bondx.jar"
if (Test-JarStale -JarPath $jarPath) {
    Write-Host "Building BondX JAR (missing or stale)..."
    Push-Location $RepoRoot
    try {
        & .\mvnw.cmd -B package -DskipTests
        if ($LASTEXITCODE -ne 0) {
            exit $LASTEXITCODE
        }
    } finally {
        Pop-Location
    }
}

$javaArgs = @("-jar", $jarPath, "--input", $resolvedInput, "--output", $resolvedOutput)
if ($parallel) {
    $javaArgs += @("--parallel", "true")
}

$ErrorActionPreference = "Continue"
& (Join-Path $java21Home "bin\java.exe") @javaArgs
exit $LASTEXITCODE
