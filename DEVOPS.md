# SaveBite — déploiement et opérations

## Architecture

GitHub Actions contrôle chaque pull request et chaque push sur `main`. Il lance les tests backend (avec le seuil JaCoCo à 70 %), SpotBugs, OWASP Dependency-Check, les tests unitaires Angular, le build, les E2E Chromium/Firefox, Gitleaks et Trivy sur les images. Un cluster Kind temporaire valide les ressources et attend que PostgreSQL, l’API et le frontend soient prêts. Après une fusion sur `main`, les images immuables `ghcr.io/<owner>/savebite-api:sha-<commit>` et `.../savebite-frontend:sha-<commit>` sont publiées, avec aussi le tag `latest`.

Configurer le secret GitHub `NVD_API_KEY` pour que OWASP Dependency-Check puisse télécharger régulièrement les données NVD sans être limité. Le `GITHUB_TOKEN` intégré publie les packages grâce aux permissions déclarées dans le workflow. Les scans bloquent sur les findings High/Critical d’image et sur les vulnérabilités npm High. Une action rouge doit être traitée avant fusion.

Le déploiement local utilise Kubernetes fourni par Docker Desktop. Il n’y a pas d’Ingress requis : le frontend appelle le Service `api` par le réseau interne Kubernetes et les outils sont accessibles par port-forward. Le namespace `savebite` contient l’API, le frontend, PostgreSQL persistant, Prometheus, Grafana et l’exporter PostgreSQL. La persistance PostgreSQL utilise un PVC de 2 Gio; le dashboard Grafana est provisionné depuis `monitoring/grafana/dashboard.json`.

## Prérequis et premier déploiement

- Docker Desktop à jour avec Kubernetes activé; `kubectl config current-context` doit indiquer `docker-desktop`.
- PowerShell 7 recommandé, Docker CLI et kubectl disponibles dans le `PATH`.
- Copier `.env.example` en `.env`, puis définir des valeurs privées fortes pour `POSTGRES_PASSWORD`, `JWT_SECRET` (au moins 32 caractères) et `SAVE_BITE_ADMIN_PASSWORD`. Définir aussi un `GRAFANA_PASSWORD` distinct; s’il manque ou garde la valeur factice de l’exemple, le script réutilise `POSTGRES_PASSWORD` et l’indique par un avertissement. Le fichier `.env` est ignoré par Git. N’utilisez jamais les valeurs `replace-*` en démonstration.

À la racine du dépôt :

```powershell
Copy-Item .env.example .env
# Modifier .env avec vos valeurs privées avant de continuer.
./scripts/deploy-k8s.ps1 -BuildImages
./scripts/status-k8s.ps1
```

Le déploiement construit et charge les images dans le moteur Docker Desktop courant. Pour déployer des images déjà construites avec un tag donné : `./scripts/deploy-k8s.ps1 -Tag local`. Après publication, les images GHCR peuvent être tirées et taguées pour le cluster local, ou `k8s/savebite.yaml` peut être modifié pour référencer les tags publiés. Le pipeline GitHub ne contacte jamais votre Docker Desktop.

Ouvrir chacun des services dans un terminal PowerShell séparé :

```powershell
kubectl -n savebite port-forward svc/savebite-frontend 14200:80
kubectl -n savebite port-forward svc/prometheus 9090:9090
kubectl -n savebite port-forward svc/grafana 3000:3000
kubectl -n savebite port-forward svc/api 18080:8080
```

URLs : application http://localhost:14200, Prometheus http://localhost:9090, Grafana http://localhost:3000 (utilisateur `admin`, mot de passe `GRAFANA_PASSWORD` dans `.env`), API http://localhost:18080. Les ports 14200 et 18080 évitent les conflits avec Docker Compose ou d’autres services SaveBite déjà exposés sur 4200 et 8080. Le smoke test santé :

```powershell
Invoke-RestMethod http://localhost:18080/actuator/health/readiness
./scripts/smoke-k8s.ps1
```

## Métriques, dashboard et alertes

Actuator fournit `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` et `/actuator/prometheus`. Prometheus scrape l’API, PostgreSQL et les métriques cAdvisor des nœuds via l’API Kubernetes. Le compte de service Prometheus reçoit uniquement les droits de lecture des nœuds et de leur proxy métriques. Les données de séries temporelles gardent sept jours.

Dans Grafana, ouvrir le dashboard **SaveBite Operations**. Il couvre les requêtes par route, erreurs 5xx, latences p50/p95, heap JVM, connexions et transactions PostgreSQL, disponibilité et CPU/mémoire des conteneurs. Les règles Prometheus `SaveBiteApiUnavailable`, `SaveBiteHighErrorRate` et `SaveBiteHighLatency` sont disponibles dans l’interface Prometheus (Alerts). Leur état est visible dans Prometheus; une notification e-mail/Slack nécessite de configurer un Alertmanager avec un destinataire.

## Sauvegarde, restauration et retour arrière

```powershell
./scripts/backup-postgres.ps1
./scripts/restore-postgres.ps1 -BackupFile .\backups\savebite-AAAAmmjj-HHmmss.dump -WhatIf
./scripts/restore-postgres.ps1 -BackupFile .\backups\savebite-AAAAmmjj-HHmmss.dump -Confirm
./scripts/rollback-k8s.ps1 -Component api
./scripts/rollback-k8s.ps1 -Component frontend
./scripts/rollback-k8s.ps1 -Component all
```

La restauration remplace les données de la base; vérifier le chemin de sauvegarde et les migrations avant de confirmer. `-WhatIf` affiche l’action sans effectuer la restauration. Le rollback utilise l’historique des ReplicaSets Kubernetes (cinq révisions conservées) et concerne les images de l’API ou du frontend, pas le schéma PostgreSQL. Faire une sauvegarde avant toute évolution destructive du schéma. Ne pas supprimer le PVC pour réinitialiser une installation sans avoir sauvegardé les données.

## Preuves de démonstration

1. Pull request avec jobs backend, frontend, secrets, scans d’images et Kind verts; ouvrir les artefacts `backend-reports`, `frontend-reports` et `image-security-reports`.
2. Fusion `main` avec les images taguées par SHA visibles dans les packages GHCR du dépôt.
3. En local, `kubectl -n savebite get pods,svc,pvc` montre tous les pods Ready et le PVC PostgreSQL Bound.
4. L’URL `/actuator/health/readiness` répond `UP`; Prometheus > Status > Targets affiche `savebite-api`, `postgresql` et `containers` en état UP.
5. Grafana affiche des séries après quelques requêtes sur SaveBite; le smoke test API retourne l’état de santé.

Le workflow déclenche bien les scénarios E2E Playwright existants en Chromium et Firefox. Ils simulent encore les routes API et vérifient le frontend, pas un parcours intégré contre les services Kubernetes.
