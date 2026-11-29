[CmdletBinding()]
param([string]$EnvFile = '.env',[switch]$BuildImages,[string]$Tag = 'local')
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$envPath = Join-Path $root $EnvFile
if (-not (Test-Path -LiteralPath $envPath)) { throw "Fichier $EnvFile introuvable. Copiez .env.example vers .env et renseignez les secrets." }
$values = @{}
Get-Content -LiteralPath $envPath | ForEach-Object { if ($_ -match '^\s*([^#=\s]+)\s*=\s*(.*?)\s*$') { $values[$Matches[1]] = $Matches[2] } }
foreach ($key in 'POSTGRES_PASSWORD','JWT_SECRET') { if (-not $values[$key] -or $values[$key] -match '^replace') { throw "Renseignez une valeur forte pour $key dans $EnvFile." } }
if ($values['JWT_SECRET'].Length -lt 32) { throw 'JWT_SECRET doit contenir au moins 32 caractères.' }
if ($values['SAVE_BITE_ADMIN_EMAIL'] -and (-not $values['SAVE_BITE_ADMIN_PASSWORD'] -or $values['SAVE_BITE_ADMIN_PASSWORD'] -match '^replace')) { throw "Un courriel administrateur est configuré : remplacez aussi SAVE_BITE_ADMIN_PASSWORD dans $EnvFile." }
$context = kubectl config current-context
if ($LASTEXITCODE -ne 0 -or $context -notmatch 'docker-desktop') { throw "Sélectionnez le contexte Docker Desktop de kubectl (actuel : $context)." }
if ($BuildImages) { & (Join-Path $PSScriptRoot 'build-images.ps1') -Tag $Tag; if ($LASTEXITCODE -ne 0) { throw 'Construction des images échouée.' } }
$ns='savebite'
kubectl apply -f (Join-Path $root 'k8s/savebite.yaml')
if ($LASTEXITCODE -ne 0) { throw 'Échec de création des ressources Kubernetes.' }
$grafanaPassword = $values['GRAFANA_PASSWORD']
if (-not $grafanaPassword -or $grafanaPassword -match '^replace') {
  $grafanaPassword = $values['POSTGRES_PASSWORD']
  Write-Warning 'GRAFANA_PASSWORD absent ou factice : le mot de passe PostgreSQL est utilisé pour Grafana.'
}
$secretArgs = @('create','secret','generic','savebite-secrets','-n',$ns,"--from-literal=postgres-password=$($values['POSTGRES_PASSWORD'])","--from-literal=jwt-secret=$($values['JWT_SECRET'])","--from-literal=grafana-password=$grafanaPassword")
if ($values['SAVE_BITE_ADMIN_EMAIL']) { $secretArgs += "--from-literal=admin-email=$($values['SAVE_BITE_ADMIN_EMAIL'])" }
if ($values['SAVE_BITE_ADMIN_PASSWORD']) { $secretArgs += "--from-literal=admin-password=$($values['SAVE_BITE_ADMIN_PASSWORD'])" }
$secretArgs += @('--dry-run=client','-o','yaml')
$secretYaml = & kubectl @secretArgs
if ($LASTEXITCODE -ne 0) { throw 'Échec de génération du Secret Kubernetes.' }
$secretYaml | kubectl apply -f -
if ($LASTEXITCODE -ne 0) { throw 'Échec d’application du Secret Kubernetes.' }
kubectl apply -f (Join-Path $root 'monitoring/prometheus/config.yaml')
if ($LASTEXITCODE -ne 0) { throw 'Échec de configuration Prometheus.' }
$datasourcePath = Join-Path $root 'monitoring/grafana/provisioning/datasources/datasource.yaml'
$datasourceArgs = @('-n',$ns,'create','configmap','grafana-datasources',"--from-file=$datasourcePath",'--dry-run=client','-o','yaml')
$datasourceManifest = & kubectl @datasourceArgs
if ($LASTEXITCODE -ne 0) { throw 'Échec de génération des sources Grafana.' }
$datasourceManifest | kubectl apply -f -
if ($LASTEXITCODE -ne 0) { throw 'Échec de configuration des sources Grafana.' }
$providerPath = Join-Path $root 'monitoring/grafana/provisioning/dashboards/dashboard.yaml'
$providerArgs = @('-n',$ns,'create','configmap','grafana-dashboard-provider',"--from-file=$providerPath",'--dry-run=client','-o','yaml')
$providerManifest = & kubectl @providerArgs
if ($LASTEXITCODE -ne 0) { throw 'Échec de génération du fournisseur de dashboards Grafana.' }
$providerManifest | kubectl apply -f -
if ($LASTEXITCODE -ne 0) { throw 'Échec de configuration du fournisseur de dashboards Grafana.' }
$dashboardPath = Join-Path $root 'monitoring/grafana/dashboard.json'
$dashboardArgs = @('-n',$ns,'create','configmap','grafana-dashboard',"--from-file=savebite.json=$dashboardPath",'--dry-run=client','-o','yaml')
$dashboardManifest = & kubectl @dashboardArgs
if ($LASTEXITCODE -ne 0) { throw 'Échec de génération du dashboard Grafana.' }
$dashboardManifest | kubectl apply -f -
if ($LASTEXITCODE -ne 0) { throw 'Échec du tableau de bord Grafana.' }
kubectl -n $ns set image deployment/savebite-api "api=savebite-api:$Tag"
if ($LASTEXITCODE -ne 0) { throw 'Mise à jour de l’image API échouée.' }
kubectl -n $ns set image deployment/savebite-frontend "frontend=savebite-frontend:$Tag"
if ($LASTEXITCODE -ne 0) { throw 'Mise à jour de l’image frontend échouée.' }
kubectl -n $ns rollout status statefulset/postgres --timeout=180s
if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL n’est pas prêt.' }
kubectl -n $ns rollout status deployment/savebite-api --timeout=240s
if ($LASTEXITCODE -ne 0) { throw 'L’API n’est pas prête.' }
kubectl -n $ns rollout status deployment/savebite-frontend --timeout=180s
if ($LASTEXITCODE -ne 0) { throw 'Le frontend n’est pas prêt.' }
kubectl -n $ns rollout status deployment/prometheus --timeout=300s
if ($LASTEXITCODE -ne 0) { throw 'Prometheus n’est pas prêt.' }
kubectl -n $ns rollout status deployment/grafana --timeout=300s
if ($LASTEXITCODE -ne 0) { throw 'Grafana n’est pas prêt.' }
Write-Host 'Déploiement terminé. Lancer scripts\status-k8s.ps1 pour accéder aux services.'
