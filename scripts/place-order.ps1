# Places an order and waits for the worker to settle it.
#   .\scripts\place-order.ps1                 # order.json
#   .\scripts\place-order.ps1 out-of-stock
#   .\scripts\place-order.ps1 rollback

param(
    [ValidateSet("happy", "out-of-stock", "rollback")]
    [string]$Drill = "happy",
    [string]$BaseUrl = "http://localhost:8080"
)

$ErrorActionPreference = "Stop"

$File = switch ($Drill) {
    "happy"        { "order.json" }
    "out-of-stock" { "order-out-of-stock.json" }
    "rollback"     { "order-rollback.json" }
}
$Path = Join-Path (Split-Path $PSScriptRoot -Parent) $File

Write-Host "POST /orders  <- $File" -ForegroundColor Cyan
try {
    $order = Invoke-RestMethod -Method Post -Uri "$BaseUrl/orders" `
        -ContentType "application/json" -InFile $Path
} catch {
    # A 404 here is almost always missing seed data, not a broken endpoint.
    throw "POST failed: $($_.Exception.Message). If 404, run .\scripts\seed-dev.ps1 first."
}

Write-Host "order $($order.id) total $($order.totalAmount)"

# 202 means accepted, not done -- the status is always PENDING at this point, so
# poll until the worker settles it rather than reporting the response as the outcome.
$deadline = (Get-Date).AddSeconds(30)
do {
    Start-Sleep -Milliseconds 500
    $status = (Invoke-RestMethod "$BaseUrl/orders/$($order.id)/status").status
} while ($status -eq "PENDING" -and (Get-Date) -lt $deadline)

if ($status -eq "PENDING") {
    Write-Host "status: still PENDING after 30s -- the worker never picked it up" -ForegroundColor Red
} else {
    Write-Host "status: $status" -ForegroundColor Green
}
