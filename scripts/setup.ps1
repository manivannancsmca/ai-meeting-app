# Creates .env from .env.example with random secrets. Safe to run again: existing values are kept,
# and settings that a newer version needs are added at the end.
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$envFile = Join-Path $root '.env'

function New-Secret([int]$Bytes) {
    $buffer = New-Object byte[] $Bytes
    $generator = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $generator.GetBytes($buffer)
    $generator.Dispose()
    return ([BitConverter]::ToString($buffer) -replace '-', '').ToLower()
}

$template = [IO.File]::ReadAllText((Join-Path $root '.env.example'))
$template = $template -replace '(?m)^DB_PASSWORD=[^\r\n]*', "DB_PASSWORD=$(New-Secret 16)"
$template = $template -replace '(?m)^JWT_SECRET=[^\r\n]*', "JWT_SECRET=$(New-Secret 32)"
$template = $template -replace '(?m)^GRAFANA_PASSWORD=[^\r\n]*', "GRAFANA_PASSWORD=$(New-Secret 12)"
# No byte order mark: Docker Compose and Spring would read it as part of the first line.
$encoding = New-Object System.Text.UTF8Encoding $false

if (-not (Test-Path $envFile)) {
    [IO.File]::WriteAllText($envFile, $template, $encoding)
    Write-Host 'Created .env with random secrets.'
    exit 0
}

$current = [IO.File]::ReadAllText($envFile)
$missing = @($template -split '\r?\n' | Where-Object {
    $_ -match '^([A-Z_]+)=' -and $current -notmatch "(?m)^$($Matches[1])="
})
if ($missing.Count -eq 0) {
    Write-Host '.env already has all settings, nothing changed.'
    exit 0
}
$newLine = [Environment]::NewLine
$addition = $newLine + '# Added by scripts/setup.ps1, explained in .env.example' + $newLine + ($missing -join $newLine) + $newLine
[IO.File]::AppendAllText($envFile, $addition, $encoding)
Write-Host "Added to .env: $(($missing | ForEach-Object { $_.Split('=')[0] }) -join ', ')"
