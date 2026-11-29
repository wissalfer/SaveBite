[CmdletBinding()]
param([string]$Tag = 'local')
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
docker build -t "savebite-api:$Tag" (Join-Path $root 'backend')
if ($LASTEXITCODE -ne 0) { throw 'Échec de construction de l’image API.' }
docker build -t "savebite-frontend:$Tag" (Join-Path $root 'frontend')
if ($LASTEXITCODE -ne 0) { throw 'Échec de construction de l’image frontend.' }
Write-Host "Images prêtes : savebite-api:$Tag et savebite-frontend:$Tag"
