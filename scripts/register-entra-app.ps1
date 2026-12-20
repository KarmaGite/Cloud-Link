param(
    [Parameter(Mandatory = $true)]
    [guid]$TenantId,
    [string]$ClientId,
    [string]$SignatureHash = "CLHkWmkdQbkUs86sSD6T6VwNfr4="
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

$redirectUri = "msauth://cloud.securelink.backup/$([Uri]::EscapeDataString($SignatureHash))"
$graphScopeId = "5c28f0bf-8a70-41f1-8ab2-9032436ddb65"
$graphAppId = "00000003-0000-0000-c000-000000000000"

Invoke-Az login --tenant $TenantId.ToString() --allow-no-subscriptions --use-device-code --output none

$loggedInTenant = Invoke-Az account show --query tenantId --output tsv
if ([string]::IsNullOrWhiteSpace($loggedInTenant)) {
    throw "The logged-in tenant could not be determined."
}
if ($loggedInTenant.Trim() -ne $TenantId.ToString()) {
    throw "Wrong tenant: expected $TenantId, logged in to $loggedInTenant"
}

$graphContactsScopeId = Invoke-Az ad sp show --id $graphAppId --query "oauth2PermissionScopes[?value=='Contacts.ReadWrite'].id | [0]" --output tsv
if ([string]::IsNullOrWhiteSpace($graphContactsScopeId)) {
    throw "Microsoft Graph Contacts.ReadWrite permission could not be found."
}

if (-not [string]::IsNullOrWhiteSpace($ClientId)) {
    $existingRedirects = Invoke-Az ad app show --id $ClientId --query "publicClient.redirectUris" --output json
    $parsedRedirects = ConvertFrom-Json -InputObject ($existingRedirects -join "`n")
    $redirectUris = @($parsedRedirects | Where-Object { $_ })
    if ($redirectUri -notin $redirectUris) {
        $redirectUris += $redirectUri
        Invoke-Az ad app update --id $ClientId --public-client-redirect-uris @redirectUris
    }
} else {
    $ClientId = Invoke-Az ad app create `
        --display-name "Cloud Link" `
        --sign-in-audience AzureADMyOrg `
        --is-fallback-public-client true `
        --public-client-redirect-uris $redirectUri `
        --query appId `
        --output tsv
    if ([string]::IsNullOrWhiteSpace($ClientId)) {
        throw "The new application's client ID could not be determined."
    }
    Write-Host "Created application with Client ID: $ClientId"
    Invoke-Az ad sp create --id $ClientId --output none
}

Invoke-Az ad app permission add --id $ClientId --api $graphAppId --api-permissions "$graphScopeId=Scope" "$graphContactsScopeId=Scope"

try {
    Invoke-Az ad app permission grant --id $ClientId --api $graphAppId --scope "Files.ReadWrite Contacts.ReadWrite"
} catch {
    Write-Warning "Could not grant consent. An administrator may need to grant consent in Microsoft Entra."
}

Write-Host "Tenant ID: $TenantId"
Write-Host "Client ID: $ClientId"
Write-Host "Redirect URI: $redirectUri"
Write-Host ""
Write-Host "Configure tenant_id and client_id in the app's managed configuration."
