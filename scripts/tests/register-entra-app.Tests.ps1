$ErrorActionPreference = "Stop"
$scriptPath = Join-Path $PSScriptRoot "..\register-entra-app.ps1"
$tenantId = "11111111-1111-1111-1111-111111111111"
$clientId = "22222222-2222-2222-2222-222222222222"
$contactScopeId = "33333333-3333-3333-3333-333333333333"
$redirectUri = "msauth://cloud.securelink.backup/CLHkWmkdQbkUs86sSD6T6VwNfr4%3D"

function global:az {
    $global:azCalls.Add(($args -join " "))
    $global:LASTEXITCODE = 0
    switch -Wildcard ($args -join " ") {
        "account show *" { return $global:azTenant }
        "ad sp show *" { return $global:azContactScope }
        "ad app show *" {
            if ($global:azFailAppLookup) {
                $global:LASTEXITCODE = 1
                return
            }
            return $global:azRedirects
        }
        "ad app create *" { return $global:azClient }
    }
}

function Reset-Mock {
    $global:azCalls = [System.Collections.Generic.List[string]]::new()
    $global:azTenant = $tenantId
    $global:azClient = $clientId
    $global:azContactScope = $contactScopeId
    $global:azRedirects = '["https://example.test/existing"]'
    $global:azFailAppLookup = $false
}

function Assert-Call([string]$pattern) {
    if (-not ($global:azCalls | Where-Object { $_ -like $pattern })) {
        throw "Expected Azure CLI call not found: $pattern"
    }
}

Reset-Mock
& $scriptPath -TenantId $tenantId
Assert-Call "login --tenant $tenantId *"
Assert-Call "ad app create * --public-client-redirect-uris $redirectUri *"
Assert-Call "ad sp create --id $clientId *"
Assert-Call "ad app permission add --id $clientId * $contactScopeId=Scope"
Assert-Call "ad app permission grant --id $clientId *"
if (($global:azCalls.IndexOf(($global:azCalls | Where-Object { $_ -like "ad sp show *" }))) -lt
    ($global:azCalls.IndexOf(($global:azCalls | Where-Object { $_ -like "login *" })))) {
    throw "Graph permissions must be queried after login."
}

Reset-Mock
& $scriptPath -TenantId $tenantId -ClientId $clientId
Assert-Call "ad app update --id $clientId --public-client-redirect-uris https://example.test/existing $redirectUri"
Assert-Call "ad app permission add --id $clientId * $contactScopeId=Scope"
if ($global:azCalls | Where-Object { $_ -like "ad app create *" }) {
    throw "An existing registration must not create another app."
}

Reset-Mock
$global:azRedirects = "[`"$redirectUri`"]"
& $scriptPath -TenantId $tenantId -ClientId $clientId
if ($global:azCalls | Where-Object { $_ -like "ad app update *" }) {
    throw "An existing redirect URI must not be added again."
}

Reset-Mock
$global:azContactScope = ""
try {
    & $scriptPath -TenantId $tenantId
    throw "A missing Graph permission must fail."
} catch {
    if ($_.Exception.Message -notlike "Microsoft Graph Contacts.ReadWrite permission could not be found*") { throw }
}
if ($global:azCalls | Where-Object { $_ -like "ad app create *" }) {
    throw "An app must not be created without its required Graph permission."
}

Reset-Mock
$global:azFailAppLookup = $true
try {
    & $scriptPath -TenantId $tenantId -ClientId $clientId
    throw "A failed app lookup must fail."
} catch {
    if ($_.Exception.Message -notlike "Azure CLI command failed:*") { throw }
}
if ($global:azCalls | Where-Object { $_ -like "ad app create *" }) {
    throw "A failed lookup must not create an app."
}

Reset-Mock
$global:azTenant = "44444444-4444-4444-4444-444444444444"
try {
    & $scriptPath -TenantId $tenantId
    throw "A different signed-in tenant must fail."
} catch {
    if ($_.Exception.Message -notlike "Wrong tenant:*") { throw }
}
if ($global:azCalls | Where-Object { $_ -like "ad app create *" }) {
    throw "The wrong tenant must not be modified."
}

Write-Host "Registration script tests passed."
