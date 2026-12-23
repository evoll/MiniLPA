#!/usr/bin/env pwsh
param([Switch]$CheckExists)

$ProjectRootPath = "$PSScriptRoot/../"
$ResourcesPath = "$ProjectRootPath/src/main/resources/"
$EUMPath = "$ResourcesPath/eum-manifest.json"
$CIPath = "$ResourcesPath/ci-manifest.json"
$EuiccInfoUpdateTimePath = "$ProjectRootPath/build/euicc_info_update_time"

if (!$CheckExists -or (!(Test-Path $EUMPath) -or !(Test-Path $CIPath)) -or !(Test-Path $EuiccInfoUpdateTimePath))
{
    $EumSource = Invoke-RestMethod -Uri 'https://euicc-manual.osmocom.org/docs/pki/eum/accredited.json'
    $EumManifest = @(
        foreach ($Supplier in $EumSource.suppliers)
        {
            if ($Supplier.name -and $Supplier.eum)
            {
                foreach ($Identifier in @($Supplier.eum))
                {
                    if ([string]$Identifier -match '^\d{8}$')
                    {
                        [ordered]@{
                            eum = [string]$Identifier
                            country = [string]$Supplier.country
                            manufacturer = [string]$Supplier.name
                            products = @()
                        }
                    }
                }
            }
        }
    )
    if ($EumManifest.Count -eq 0)
    {
        throw 'The EUM source did not contain any valid manufacturer identifiers.'
    }
    $EumJson = ConvertTo-Json -InputObject $EumManifest -Depth 10
    [System.IO.File]::WriteAllText($EUMPath, $EumJson, [System.Text.UTF8Encoding]::new($false))
    Invoke-WebRequest -Uri 'https://euicc-manual.osmocom.org/docs/pki/ci/manifest.json' -OutFile $CIPath
    $Timestamp = ([DateTimeOffset](Get-Date)).ToUnixTimeMilliseconds()
    New-Item $EuiccInfoUpdateTimePath -Force | Out-Null
    $Timestamp | Set-Content -Path "$ProjectRootPath/build/euicc_info_update_time" -NoNewline
}
