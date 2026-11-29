[CmdletBinding()]
param([string]$OutputDirectory = '.\backups')
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$out = [IO.Path]::GetFullPath((Join-Path $root $OutputDirectory))
New-Item -ItemType Directory -Force -Path $out | Out-Null
$name = "savebite-$((Get-Date).ToString('yyyyMMdd-HHmmss')).dump"
kubectl -n savebite exec statefulset/postgres -- sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc -f /tmp/savebite-backup.dump'
if ($LASTEXITCODE -ne 0) { throw 'pg_dump échoué.' }
kubectl -n savebite cp postgres-0:/tmp/savebite-backup.dump (Join-Path $out $name)
if ($LASTEXITCODE -ne 0) { throw 'Copie de la sauvegarde hors du pod échouée.' }
kubectl -n savebite exec statefulset/postgres -- rm -f /tmp/savebite-backup.dump
Write-Host "Sauvegarde créée : $(Join-Path $out $name)"
