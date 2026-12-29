<#
.SYNOPSIS
    Compiles and runs Java 21 Advanced Practice Katas (or Reference Solutions).

.EXAMPLE
    .\run-kata.ps1              # Runs all 6 Kata exercise suites
    .\run-kata.ps1 1            # Runs Kata 01 (Sealed Classes & Records)
    .\run-kata.ps1 2 -Solution  # Runs the Reference Solution for Kata 02
    .\run-kata.ps1 all -Solution -Strict  # Verifies all 6 Reference Solutions pass 100%
    .\run-kata.ps1 4 -TracePinning        # Enables -Djdk.tracePinnedThreads=short
#>
param(
    [Parameter(Position = 0)]
    [ValidateSet("all", "1", "01", "2", "02", "3", "03", "4", "04", "5", "05", "6", "06")]
    [string]$Kata = "all",

    [switch]$Solution,
    [switch]$Strict,
    [switch]$TracePinning
)

$ErrorActionPreference = "Stop"
$ProjectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path

function Find-Jdk21 {
    if ($env:JDK21_HOME -and (Test-Path "$env:JDK21_HOME\bin\javac.exe")) {
        return $env:JDK21_HOME
    }
    $candidates = @()
    $candidates += Get-ChildItem -Path "C:\Software" -Directory -Filter "jdk-21*" -ErrorAction SilentlyContinue
    $candidates += Get-ChildItem -Path "C:\Software" -Directory -Filter "jdk-25*" -ErrorAction SilentlyContinue
    $candidates += Get-ChildItem -Path "C:\Program Files\Eclipse Adoptium" -Directory -Filter "jdk-21*" -ErrorAction SilentlyContinue
    $candidates += Get-ChildItem -Path "C:\Program Files\Microsoft" -Directory -Filter "jdk-21*" -ErrorAction SilentlyContinue
    $candidates += Get-ChildItem -Path "C:\Program Files\Java" -Directory -Filter "jdk-21*" -ErrorAction SilentlyContinue

    foreach ($dir in ($candidates | Sort-Object Name -Descending)) {
        if (Test-Path "$($dir.FullName)\bin\javac.exe") {
            $null = & "$($dir.FullName)\bin\javac.exe" --version
            if ($LASTEXITCODE -eq 0) {
                return $dir.FullName
            }
        }
        $nested = Get-ChildItem -Path $dir.FullName -Directory -ErrorAction SilentlyContinue |
            Where-Object { Test-Path "$($_.FullName)\bin\javac.exe" } |
            Select-Object -First 1
        if ($nested) {
            $null = & "$($nested.FullName)\bin\javac.exe" --version
            if ($LASTEXITCODE -eq 0) {
                return $nested.FullName
            }
        }
    }

    if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\javac.exe")) {
        $ver = & "$env:JAVA_HOME\bin\javac.exe" -version 2>&1
        if ($ver -match "javac (2[1-9]|[3-9][0-9])") {
            return $env:JAVA_HOME
        }
    }

    throw "Could not find JDK 21+ in C:\Software\jdk-21* or JDK21_HOME. Install OpenJDK 21 LTS or set `$env:JDK21_HOME."
}

$JdkHome = Find-Jdk21
$Javac = Join-Path $JdkHome "bin\javac.exe"
$Java  = Join-Path $JdkHome "bin\java.exe"

Write-Host "Using JDK: $JdkHome" -ForegroundColor Cyan

$SrcDir = Join-Path $ProjectRoot "src\main\java"
$OutDir = Join-Path $ProjectRoot "target\classes"
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

$JavaFiles = Get-ChildItem -Path $SrcDir -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
$ArgFile = Join-Path $ProjectRoot "target\sources.txt"
# Write UTF-8 without BOM for javac @argfile
[System.IO.File]::WriteAllLines($ArgFile, $JavaFiles, (New-Object System.Text.UTF8Encoding($false)))

& $Javac --release 21 --enable-preview -Xlint:-preview -encoding UTF-8 -d $OutDir "@$ArgFile"
if ($LASTEXITCODE -ne 0) {
    throw "Compilation failed."
}

$KataMap = [ordered]@{
    "1" = @{
        Kata     = "com.leecode.advanced.katas.Kata01_SealedClassesAndRecords"
        Solution = "com.leecode.advanced.solutions.Kata01_SealedClassesAndRecordsSolution"
    }
    "2" = @{
        Kata     = "com.leecode.advanced.katas.Kata02_SwitchPatternMatching"
        Solution = "com.leecode.advanced.solutions.Kata02_SwitchPatternMatchingSolution"
    }
    "3" = @{
        Kata     = "com.leecode.advanced.katas.Kata03_VirtualThreadsBasics"
        Solution = "com.leecode.advanced.solutions.Kata03_VirtualThreadsBasicsSolution"
    }
    "4" = @{
        Kata     = "com.leecode.advanced.katas.Kata04_VirtualThreadPinningAndBackpressure"
        Solution = "com.leecode.advanced.solutions.Kata04_VirtualThreadPinningAndBackpressureSolution"
    }
    "5" = @{
        Kata     = "com.leecode.advanced.katas.Kata05_StructuredConcurrencyAndScopedValues"
        Solution = "com.leecode.advanced.solutions.Kata05_StructuredConcurrencyAndScopedValuesSolution"
    }
    "6" = @{
        Kata     = "com.leecode.advanced.katas.Kata06_ModernApisAndVarHandleLockFree"
        Solution = "com.leecode.advanced.solutions.Kata06_ModernApisAndVarHandleLockFreeSolution"
    }
}

$SelectedKeys = if ($Kata -eq "all") {
    @("1", "2", "3", "4", "5", "6")
} else {
    @(([int]$Kata).ToString())
}

$JvmArgs = @("--enable-preview", "-cp", $OutDir)
if ($TracePinning) {
    $JvmArgs += "-Djdk.tracePinnedThreads=short"
}

$AppArgs = @()
if ($Strict) {
    $AppArgs += "--strict"
}

$OverallExit = 0
foreach ($key in $SelectedKeys) {
    $MainClass = if ($Solution) { $KataMap[$key].Solution } else { $KataMap[$key].Kata }
    & $Java @JvmArgs $MainClass @AppArgs
    if ($LASTEXITCODE -ne 0) {
        $OverallExit = $LASTEXITCODE
    }
}

exit $OverallExit
