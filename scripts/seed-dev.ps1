# Seeds the dev database and leaves the PG* variables set for follow-up psql calls.
# Re-run any time to reset stock the drills drained -- seed-dev.sql upserts.
#   .\scripts\seed-dev.ps1

$ErrorActionPreference = "Stop"

$PsqlDir   = "C:\Program Files\pgAdmin 4\runtime"
$SecretId  = "rds!db-25dc5b5b-77cd-4317-808d-7af1cd6ee01d"
$Region    = "ap-northeast-1"
$DbHost    = "order-notification-postgres.cpyki2iiauxb.ap-northeast-1.rds.amazonaws.com"
$SqlFile   = Join-Path $PSScriptRoot "seed-dev.sql"

# psql ships with pgAdmin but is not on PATH.
if (-not (Test-Path (Join-Path $PsqlDir "psql.exe"))) {
    throw "psql.exe not found in $PsqlDir. Install pgAdmin or edit `$PsqlDir in this script."
}
if ($env:PATH -notlike "*$PsqlDir*") { $env:PATH += ";$PsqlDir" }

# Credentials come from Secrets Manager so they are never written to disk.
Write-Host "Fetching credentials from Secrets Manager..." -ForegroundColor Cyan
$secret = aws secretsmanager get-secret-value `
    --secret-id $SecretId --region $Region `
    --query SecretString --output text | ConvertFrom-Json

# Process-scoped, so they persist for plain `psql -c "..."` after this script returns.
$env:PGHOST     = $DbHost
$env:PGUSER     = $secret.username
$env:PGPASSWORD = $secret.password
$env:PGDATABASE = "postgres"

Write-Host "Seeding $SqlFile" -ForegroundColor Cyan
psql -v ON_ERROR_STOP=1 -q -f $SqlFile

# A timeout here is almost always the RDS security group: the laptop IP is dynamic
# and silently falls off the allowlist. Surface the current one rather than the generic error.
if ($LASTEXITCODE -ne 0) {
    $ip = (Invoke-RestMethod https://checkip.amazonaws.com).Trim()
    Write-Host "`npsql failed. If it timed out, allow $ip/32 inbound on 5432 in the RDS security group." -ForegroundColor Yellow
    exit 1
}

Write-Host "`nProducts:" -ForegroundColor Green
psql -c "SELECT name, price, stock FROM products ORDER BY name;"
Write-Host "PG* variables are set -- plain 'psql -c ...' works in this terminal now." -ForegroundColor DarkGray
