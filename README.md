# SaveBite

SaveBite rapproche les commerces ayant des invendus alimentaires des clients qui souhaitent les acheter à prix réduit. Le paiement a lieu au commerce lors du retrait. Le commerçant contrôle toujours le prix final : la suggestion de remise est indicative et calculée à partir du prix habituel, du stock restant et du temps avant la fermeture du retrait.

## Fonctionnalités du MVP

- Inscription et connexion par JWT, avec rôles client, commerçant et administrateur.
- Publication et recherche de paniers disponibles par ville et catégorie.
- Fiche commerce et paniers gérés en CRUD, avec pagination de la recherche.
- Réservation atomique d'une unité, code de retrait unique, consultation et annulation avant le début du retrait.
- Confirmation du retrait par le commerçant à l'aide du code client.
- Suggestion indicative de prix, offres du commerçant et tableau de bord.
- Gestion des comptes, suspension/réactivation, indicateurs filtrés par date et journal d'audit administrateur.
- Interface responsive Angular et base de données PostgreSQL.

## Démarrage avec Docker

Prérequis : Docker Desktop démarré.

1. Copier `.env.example` vers `.env`, puis remplacer les valeurs d'exemple par un mot de passe PostgreSQL et un secret JWT aléatoires (32 octets minimum), ainsi qu'un mot de passe administrateur robuste si le compte admin doit être créé.
2. À la racine du projet, lancer `docker compose up --build`.
3. Ouvrir [http://localhost:4200](http://localhost:4200). L'API est disponible sur le même hôte sous `/api`.

Le compte admin est créé au premier démarrage uniquement si `SAVE_BITE_ADMIN_EMAIL` et `SAVE_BITE_ADMIN_PASSWORD` sont renseignés. Les autres comptes s'inscrivent depuis l'interface. Les données PostgreSQL persistent dans le volume `savebite-data`.

## Démarrage local (développement)

Prérequis : Node.js 22, Java 17, Maven 3.9+, PostgreSQL 16.

1. Démarrer PostgreSQL et créer la base `savebite` avec un utilisateur `savebite`.
2. Définir `SPRING_DATASOURCE_PASSWORD` et `JWT_SECRET` dans l'environnement (32 octets aléatoires minimum pour le secret JWT).
3. Depuis `backend`, lancer `.\mvnw.cmd spring-boot:run` (le wrapper télécharge Maven au premier lancement).
4. Depuis `frontend`, lancer `npm ci`, puis `npm start`.
5. Ouvrir [http://localhost:4200](http://localhost:4200). Le serveur Angular relaie `/api` vers `localhost:8080`.

Variables d'environnement backend : `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `JWT_SECRET`, `JWT_EXPIRATION_MS`, `CORS_ALLOWED_ORIGIN`, `SAVE_BITE_ADMIN_EMAIL` et `SAVE_BITE_ADMIN_PASSWORD`. En production, définir des secrets uniques et remplacer `ddl-auto: update` par une stratégie de migrations contrôlée.

## Règles du MVP

- Un compte client ou commerçant peut être créé librement ; les comptes admin sont provisionnés par variables d'environnement.
- Une réservation représente un panier. La base verrouille le panier lors de la réservation afin d'empêcher la vente du dernier panier à deux clients.
- L'annulation est permise avant le début du créneau de retrait et restitue le stock.
- Les créneaux sont transmis en heure locale sans fuseau explicite ; déployer l'API et la base avec un fuseau cohérent.
- La fonction de suggestion est un calcul métier explicable, pas un service IA externe entraîné : aucun prix n'est appliqué automatiquement.

## Structure

- `frontend/` : interface Angular.
- `backend/` : API REST Spring Boot, sécurité Spring Security/JWT et accès PostgreSQL via JPA.
- `docker-compose.yml` : base de données, API et site web.
- `qa/` : scripts de contrôle de reprise et matrice de traçabilité ISO 25010.

## Vérification qualité

La matrice [qa/traceability.csv](./qa/traceability.csv) relie les exigences ISO 25010 aux tests. Les tests backend (`SaveBiteFlowTest` et `SaveBiteCrudAuditTest`) sont des tests API/intégration MockMvc sur H2; `BasketSuggestionTest` couvre l'unité. Les tests du navigateur sont dans `frontend/e2e/compatibility.spec.ts` et s'exécutent dans Chromium et Firefox. Ils couvrent la vitrine, la recherche clavier et le mobile, pas tous les parcours après connexion; il n'y a pas encore de tests unitaires Angular. La charge simule 20 clients; le script de fiabilité redémarre l'API et compare les comptes persistés.

```powershell
# Tests unitaires/API/intégration; rapports Surefire et JaCoCo, seuil minimal 70 %
Set-Location backend
.\mvnw.cmd verify
Set-Location ..

# Build et E2E/compatibilité/accessibilité de base
Set-Location frontend
npm ci
npx playwright install chromium firefox
npm run build
npm run test:e2e

# Charge : 20 clients concurrents, p95 < 500 ms; écrit le JSON de résultat
npm run qa:performance
```

Exécuter ces commandes depuis la racine du dépôt. Les tests backend utilisent H2; les E2E et le test de charge ciblent l'application Docker sur `http://localhost:4200`. Pour tester la reprise, exécuter depuis la racine `node qa/restart-persistence.mjs`; ce contrôle lit le compte admin de `.env`, redémarre le conteneur API et vérifie que la liste des comptes n'a pas changé.

Rapports communs dans `qa/reports/` :

- `backend-tests/` : résultats XML/TXT Surefire.
- `jacoco/index.html` et `jacoco/jacoco.xml` : couverture Java; seuil de build à 70 %.
- `playwright-results.json` : résultats E2E par navigateur.
- `performance-latest.json` : latences et seuil de charge.
- `npm-audit.json` : rapport npm complet (l'audit peut se terminer avec le code 1 si des avis sont présents).
- `spotbugs.xml` : copie du rapport SAST SpotBugs après la commande ci-dessous.
- `evidence.md` et `traceability.csv` : synthèse et traçabilité.

Contrôles sécurité (n'exécuter le DAST que sur l'instance locale autorisée) :

```powershell
New-Item -ItemType Directory -Force -Path qa\reports | Out-Null
Set-Location frontend
npm audit --json | Out-File ..\qa\reports\npm-audit.json -Encoding utf8
npm audit --omit=dev
Set-Location ..\backend
.\mvnw.cmd org.owasp:dependency-check-maven:check -DnvdApiKey=$env:NVD_API_KEY
.\mvnw.cmd com.github.spotbugs:spotbugs-maven-plugin:4.8.6.6:spotbugs
Copy-Item target\spotbugsXml.xml ..\qa\reports\spotbugs.xml -Force
Set-Location ..
docker run --rm -t -v "${PWD}\qa\reports:/zap/wrk:rw" ghcr.io/zaproxy/zaproxy:stable zap-baseline.py -t http://host.docker.internal:4200 -r zap-baseline.html
```

ZAP crée `qa/reports/zap-baseline.html` uniquement si le scan aboutit. Dependency-Check exige une clé NVD dans `NVD_API_KEY`; ne la versionnez pas. Les commandes de scan ne signifient pas que tous les scans passent : consulter [qa/reports/evidence.md](./qa/reports/evidence.md) pour les résultats, avertissements et blocages actuellement constatés. Les rapports automatisés ne constituent ni une certification ISO ni une preuve d'absence de vulnérabilité.
