<#
.SYNOPSIS
    Compute the AWS Cognito SECRET_HASH for an App Client that has a client secret.

.DESCRIPTION
    Cognito requires:
        SECRET_HASH = Base64( HMAC-SHA256( key = ClientSecret, message = Username + ClientId ) )

    Pass values on the command line (recommended), or edit the default values below
    and just run the script.

.EXAMPLE
    .\compute-secret-hash.ps1 -Username "alice@example.com" -ClientId "abc123" -ClientSecret "xxxx"

.EXAMPLE
    # After embedding defaults below, simply:
    .\compute-secret-hash.ps1
#>

#this script is specifically used for testing register (1 fake user)

param(
    # ---- Embed your values here (or pass them as arguments) ----
    [string]$Username     = "REPLACE_WITH_USERNAME",
    [string]$ClientId     = "REPLACE_WITH_APP_CLIENT_ID",
    [string]$ClientSecret = "REPLACE_WITH_APP_CLIENT_SECRET"
)

if ($Username -like "REPLACE_*" -or $ClientId -like "REPLACE_*" -or $ClientSecret -like "REPLACE_*") {
    Write-Error "Set Username, ClientId, and ClientSecret (edit the defaults or pass them as parameters)."
    exit 1
}

# message = username + clientId
$message = "$Username$ClientId"

# HMAC-SHA256 keyed with the client secret
$hmac = [System.Security.Cryptography.HMACSHA256]::new([Text.Encoding]::UTF8.GetBytes($ClientSecret))
$hashBytes = $hmac.ComputeHash([Text.Encoding]::UTF8.GetBytes($message))
$secretHash = [Convert]::ToBase64String($hashBytes)
$hmac.Dispose()

Write-Host "SECRET_HASH: $secretHash"
