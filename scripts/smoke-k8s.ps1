[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
$health = Invoke-RestMethod 'http://localhost:18080/actuator/health/readiness'
if ($health.status -ne 'UP') { throw "Readiness API inattendue : $($health.status)" }
$web = Invoke-WebRequest 'http://localhost:14200' -UseBasicParsing
if ($web.StatusCode -ne 200) { throw "Frontend HTTP $($web.StatusCode)" }
$targets = Invoke-RestMethod 'http://localhost:9090/api/v1/targets'
$activeJobs = @($targets.data.activeTargets | Where-Object { $_.health -eq 'up' } | ForEach-Object { $_.labels.job } | Sort-Object -Unique)
foreach ($job in 'savebite-api','postgresql') { if ($activeJobs -notcontains $job) { throw "La cible Prometheus '$job' n’est pas UP." } }
Write-Host 'Smoke tests OK : frontend HTTP 200, API readiness UP, cibles API et PostgreSQL UP.'
