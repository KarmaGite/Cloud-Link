param(
    [string]$TenantId = "cc4b5a2f-45c6-4ec2-b74d-da178d662850",
    [string]$ClientId = "a90f82b2-7d43-43a2-99e7-759849b7b136",
    [string]$SignatureHash = "DX/Z/o61PQGJwnPFpgFKyuA0p48="
)

$ErrorActionPreference = "Stop"

function Test-IsAdministrator {
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent()
    $principal = [Security.Principal.WindowsPrincipal]::new($identity)
    return $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
}

$azCommand = Get-Command az -ErrorAction SilentlyContinue
if (-not $azCommand) {
    $winget = Get-Command winget -ErrorAction SilentlyContinue
    if (-not $winget) {
        throw "Winget and Azure CLI are not installed. Install Azure CLI manually."
    }

    if (-not (Test-IsAdministrator)) {
        Write-Host "Azure CLI is missing. Administrator approval is required for installation."
        $arguments = '-NoProfile -ExecutionPolicy Bypass -Command "winget install --exact --id Microsoft.AzureCLI --accept-package-agreements --accept-source-agreements"'
        $process = Start-Process powershell.exe -Verb RunAs -ArgumentList $arguments -Wait -PassThru
        if ($process.ExitCode -ne 0) {
            throw "Azure CLI installation was not completed."
        }
    } else {
        winget install --exact --id Microsoft.AzureCLI --accept-package-agreements --accept-source-agreements
    }

    $azCommand = Get-Command az -ErrorAction SilentlyContinue
    if (-not $azCommand) {
        $azCommand = Get-Item "C:\Program Files\Microsoft SDKs\Azure\CLI2\wbin\az.cmd" -ErrorAction SilentlyContinue
    }
}

if (-not $azCommand) {
    throw "Azure CLI installation completed, but az could not be found. Restart PowerShell."
}

function Invoke-Az {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Arguments)
    if ($azCommand.Source) {
        & $azCommand.Source @Arguments
    } else {
        & $azCommand @Arguments
    }
    if ($LASTEXITCODE -ne 0) {
        throw "Azure CLI command failed: az $($Arguments -join ' ')"
    }
}

$redirectUri = "msauth://cloud.backup.securelink/$([Uri]::EscapeDataString($SignatureHash))"
$graphScopeId = "5c28f0bf-8a70-41f1-8ab2-9032436ddb65"
$graphAppId = "00000003-0000-0000-c000-000000000000"
$graphContactsScopeId = Invoke-Az ad sp show --id $graphAppId --query "oauth2PermissionScopes[?value=='Contacts.ReadWrite'].id | [0]" --output tsv

Invoke-Az login --tenant $TenantId --allow-no-subscriptions --use-device-code

$loggedInTenant = Invoke-Az account show --query tenantId --output tsv
if ([string]::IsNullOrWhiteSpace($loggedInTenant)) {
    throw "The logged-in tenant could not be determined."
}
if ($loggedInTenant.Trim() -ne $TenantId.Trim()) {
    throw "Wrong tenant: expected $TenantId, logged in to $loggedInTenant"
}

$existingApp = Invoke-Az ad app show --id $ClientId --query "{appId:appId,objectId:id,tenantId:tenant}" --output json 2>$null
if ($LASTEXITCODE -eq 0 -and -not [string]::IsNullOrWhiteSpace($existingApp)) {
    Invoke-Az ad app update --id $ClientId --public-client-redirect-uris $redirectUri
    Invoke-Az ad app permission add --id $ClientId --api $graphAppId --api-permissions "$graphScopeId=Scope"
    if (-not [string]::IsNullOrWhiteSpace($graphContactsScopeId)) {
        Invoke-Az ad app permission add --id $ClientId --api $graphAppId --api-permissions "$graphContactsScopeId=Scope"
    }
} else {
    $existingApp = Invoke-Az ad app create `
        --display-name "Secure Cloud Backup" `
        --sign-in-audience AzureADMyOrg `
        --is-fallback-public-client true `
        --public-client-redirect-uris $redirectUri `
        --query "{appId:appId,objectId:id,tenantId:tenant}" `
        --output json
}

try {
    Invoke-Az ad app permission grant --id $ClientId --api $graphAppId --scope "Files.ReadWrite Contacts.ReadWrite"
} catch {
    Write-Warning "Tenant-wide consent requires a tenant administrator. Sign in as an Application Administrator, Cloud Application Administrator, or Global Administrator and run this script again."
}

Write-Host "Tenant ID: $TenantId"
Write-Host "Client ID: $ClientId"
Write-Host "Redirect URI: $redirectUri"
Write-Host ""
Write-Host "Trage die IDs in gradle.properties und app/src/main/res/raw/msal_config.json ein."
