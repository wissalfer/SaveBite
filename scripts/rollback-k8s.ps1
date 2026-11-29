[CmdletBinding()]
param([ValidateSet('api','frontend','all')][string]$Component = 'all')
$ErrorActionPreference = 'Stop'
if ($Component -in 'api','all') { kubectl -n savebite rollout undo deployment/savebite-api; if ($LASTEXITCODE -ne 0) { throw 'Rollback API échoué.' }; kubectl -n savebite rollout status deployment/savebite-api --timeout=180s }
if ($Component -in 'frontend','all') { kubectl -n savebite rollout undo deployment/savebite-frontend; if ($LASTEXITCODE -ne 0) { throw 'Rollback frontend échoué.' }; kubectl -n savebite rollout status deployment/savebite-frontend --timeout=180s }
Write-Host 'Rollback terminé.'
