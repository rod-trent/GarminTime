# Builds both Connect IQ apps.
# -Device names compile sideload .prg files.
# -Package exports the signed .iq files for the Connect IQ store.
param(
    [string[]]$Device = @("fenix7"),
    [switch]$Package
)

$ErrorActionPreference = "Stop"
$repo = Split-Path -Parent $PSScriptRoot
$javaHome = "C:\Program Files\Android\Android Studio\jbr"
if (-not (Test-Path (Join-Path $javaHome "bin\java.exe"))) {
    throw "Android Studio JBR not found at $javaHome. Install Android Studio, or set JAVA_HOME to a JDK 17+ before running monkeyc."
}
$env:JAVA_HOME = $javaHome
$env:Path = "$(Join-Path $javaHome "bin");$env:Path"

$sdk = (Get-Content (Join-Path $env:APPDATA "Garmin\ConnectIQ\current-sdk.cfg") -Raw).Trim()
$monkeyc = Join-Path $sdk "bin\monkeyc.bat"
if (-not (Test-Path $monkeyc)) {
    throw "Connect IQ SDK not found. Install it with the Connect IQ SDK Manager."
}

$key = Join-Path $repo "connectiq\developer_key.der"
if (-not (Test-Path $key)) {
    Write-Host "Generating developer_key.der"
    & java --source 17 (Join-Path $PSScriptRoot "GenKey.java") $key
}

$Device = @($Device | ForEach-Object { $_ -split ',' } | Where-Object { $_ })

$projects = @(
    @{ Name = "phone-battery"; Path = Join-Path $repo "connectiq\phone-battery" },
    @{ Name = "phone-battery-field"; Path = Join-Path $repo "connectiq\phone-battery-field" }
)

if ($Package) {
    foreach ($project in $projects) {
        $outDir = Join-Path $project.Path "bin"
        New-Item -ItemType Directory -Force -Path $outDir | Out-Null
        $out = Join-Path $outDir "$($project.Name).iq"
        Write-Host "Packaging $($project.Name)"
        & $monkeyc -f (Join-Path $project.Path "monkey.jungle") -o $out -y $key -e -r -w
        if ($LASTEXITCODE -ne 0) { throw "monkeyc failed for $($project.Name)" }
        Write-Host "Wrote $out"
    }
    return
}

foreach ($project in $projects) {
    $outDir = Join-Path $project.Path "bin"
    New-Item -ItemType Directory -Force -Path $outDir | Out-Null
    $manifest = Get-Content (Join-Path $project.Path "manifest.xml") -Raw
    foreach ($id in $Device) {
        if ($manifest -notmatch "id=""$([regex]::Escape($id))""") {
            Write-Host "Skipping $($project.Name) for $id (device is not a target)"
            continue
        }
        $out = Join-Path $outDir "$($project.Name)-$id.prg"
        Write-Host "Building $($project.Name) for $id"
        & $monkeyc -f (Join-Path $project.Path "monkey.jungle") -o $out -y $key -d $id -w
        if ($LASTEXITCODE -ne 0) { throw "monkeyc failed for $($project.Name) ($id)" }
    }
}
