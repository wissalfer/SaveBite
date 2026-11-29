[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
kubectl -n savebite get pods,svc,pvc
if ($LASTEXITCODE -ne 0) { throw 'Impossible de lire l’état Kubernetes.' }
Write-Host 'Dans des terminaux séparés, lancez :'
Write-Host '  kubectl -n savebite port-forward svc/savebite-frontend 14200:80'
Write-Host '  kubectl -n savebite port-forward svc/prometheus 9090:9090'
Write-Host '  kubectl -n savebite port-forward svc/grafana 3000:3000'
Write-Host '  kubectl -n savebite port-forward svc/api 18080:8080'
Write-Host 'Smoke test : Invoke-RestMethod http://localhost:18080/actuator/health/readiness'
