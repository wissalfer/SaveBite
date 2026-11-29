[CmdletBinding(SupportsShouldProcess=$true, ConfirmImpact='High')]
param([Parameter(Mandatory=$true)][string]$BackupFile)
$ErrorActionPreference = 'Stop'
$file = (Resolve-Path -LiteralPath $BackupFile).Path
if ([IO.Path]::GetExtension($file) -ne '.dump') { throw 'Le fichier doit être un pg_dump au format custom (.dump).' }
if ($PSCmdlet.ShouldProcess('base PostgreSQL SaveBite', "Remplacer les données depuis $file")) {
  kubectl -n savebite cp $file postgres-0:/tmp/savebite-restore.dump
  if ($LASTEXITCODE -ne 0) { throw 'Copie de la sauvegarde vers le pod échouée.' }
  kubectl -n savebite exec statefulset/postgres -- pg_restore -U savebite -d savebite --clean --if-exists --no-owner /tmp/savebite-restore.dump
  if ($LASTEXITCODE -ne 0) { throw 'Restauration échouée; examiner les erreurs pg_restore.' }
  kubectl -n savebite exec statefulset/postgres -- rm -f /tmp/savebite-restore.dump
  Write-Host 'Restauration terminée.'
}
