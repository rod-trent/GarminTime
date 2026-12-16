# Rewrites the device lists in both Connect IQ manifests from the local SDK device catalog.
$ErrorActionPreference = "Stop"
$repo = Split-Path -Parent $PSScriptRoot
$devicesRoot = Join-Path $env:APPDATA "Garmin\ConnectIQ\Devices"

function Get-DeviceIds([version]$Minimum, [switch]$Complications) {
    $ids = foreach ($dir in Get-ChildItem $devicesRoot -Directory) {
        $path = Join-Path $dir.FullName "compiler.json"
        if (-not (Test-Path $path)) { continue }
        $json = Get-Content $path -Raw | ConvertFrom-Json
        if ($Complications -and $null -eq $json.complicationIcon) { continue }
        $group = [string]$json.deviceGroup
        if ($group -match 'API level (\d+)\.(\d+)') {
            $api = [version]"$($Matches[1]).$($Matches[2])"
            if ($api -ge $Minimum) { [string]$json.deviceId }
        }
    }
    $ids | Sort-Object -Unique
}

function Set-Products([string]$ManifestPath, [version]$Minimum, [switch]$Complications) {
    $ids = Get-DeviceIds $Minimum -Complications:$Complications
    $block = ($ids | ForEach-Object { "            <iq:product id=""$_""/>" }) -join "`r`n"
    $text = Get-Content $ManifestPath -Raw
    $pattern = "(?s)<!-- BEGIN PRODUCTS -->.*?<!-- END PRODUCTS -->"
    if ($text -notmatch $pattern) {
        throw "Product markers not found in $ManifestPath"
    }
    $updated = [regex]::Replace(
        $text,
        $pattern,
        "<!-- BEGIN PRODUCTS -->`r`n$block`r`n            <!-- END PRODUCTS -->"
    )
    Set-Content -Path $ManifestPath -Value $updated.TrimEnd() -NoNewline
    Add-Content -Path $ManifestPath -Value ""
    Write-Host "$ManifestPath : $($ids.Count) devices (API $Minimum+)"
}

Set-Products (Join-Path $repo "connectiq\phone-battery\manifest.xml") ([version]"4.2") -Complications
Set-Products (Join-Path $repo "connectiq\phone-battery-field\manifest.xml") ([version]"5.0")
