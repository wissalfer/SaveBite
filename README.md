# SaveBite

> Déploiement Kubernetes local, CI/CD, Prometheus, Grafana, sauvegarde et rollback : voir [DEVOPS.md](./DEVOPS.md).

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

## Cahier des charges et scénarios d'acceptation

### Objectif et acteurs

SaveBite lutte contre le gaspillage alimentaire en mettant en relation les commerces qui ont des invendus et les clients qui souhaitent les acheter à prix réduit. Le client réserve un panier puis le récupère au commerce; le paiement s'effectue sur place, au retrait.

- **Client** : crée un compte, recherche les paniers, réserve et récupère ses achats.
- **Commerçant** : gère sa fiche commerce, publie ses paniers, consulte les réservations et confirme les retraits.
- **Administrateur** : gère les comptes, consulte les indicateurs de la plateforme et les événements d'audit.

### Exigences fonctionnelles

| ID | Exigence |
|---|---|
| F-01 | Permettre l'inscription et la connexion des clients et des commerçants. |
| F-02 | Distinguer les rôles client, commerçant et administrateur, et protéger les actions selon le rôle. |
| F-03 | Permettre au commerçant de créer et modifier sa fiche commerce. |
| F-04 | Permettre au commerçant de publier, consulter, modifier et supprimer ses paniers invendus. |
| F-05 | Permettre au client de parcourir les paniers disponibles et de filtrer la recherche par ville et catégorie. |
| F-06 | Permettre au client de réserver un panier disponible et lui fournir un code de retrait. |
| F-07 | Garantir l'intégrité du stock, y compris lorsque plusieurs clients tentent de réserver le dernier panier simultanément. |
| F-08 | Permettre l'annulation avant le début du retrait et restituer le stock. |
| F-09 | Permettre au commerçant de confirmer le retrait avec le code du client. |
| F-10 | Proposer un prix indicatif selon le prix initial, le stock restant et le temps avant la fin du retrait. Le commerçant garde le dernier mot sur le prix. |
| F-11 | Permettre à l'administrateur de gérer, suspendre et réactiver les comptes, de consulter des indicateurs par période et de filtrer le journal d'audit. |

### Exigences non fonctionnelles

- **Technologies** : Angular, Spring Boot, PostgreSQL et Docker.
- **Interface** : application responsive, utilisable sur ordinateur et mobile.
- **Sécurité** : authentification JWT et contrôle d'accès fondé sur les rôles.
- **Fiabilité** : empêcher la réservation au-delà du stock disponible et préserver les données lors du redémarrage de l'API.
- **Performance** : le test de charge vérifie que le p95 de la recherche de paniers reste inférieur à 500 ms avec 20 requêtes simultanées.
- **Maintenabilité** : tests automatisés backend et frontend; seuil minimal de couverture Java JaCoCo fixé à 70 %.

### Scénarios d'acceptation

1. **Inscription et connexion** — Un client ou un commerçant crée un compte puis se connecte. L'application ouvre sa session et lui donne accès aux fonctions de son rôle. Des identifiants invalides ou un compte suspendu doivent être refusés.
2. **Publication d'un panier** — Le commerçant renseigne le titre, la description, la catégorie, la quantité, les prix et les horaires de retrait. Il peut demander une suggestion, la modifier et publier son prix choisi. Le panier publié apparaît dans la vitrine avec le stock disponible. Les dates invalides et les actions d'un utilisateur non commerçant sont refusées.
3. **Recherche et réservation** — Le client recherche un panier, éventuellement par ville ou catégorie, puis le réserve. La réservation est enregistrée, le stock diminue et un code de retrait est fourni. Si deux clients convoitent le dernier panier, un seul obtient la réservation; l'autre reçoit un refus.
4. **Annulation** — Le client annule avant le début du créneau de retrait. La réservation est annulée et le stock est restitué. L'annulation hors des conditions autorisées est refusée.
5. **Retrait** — Le client présente son code au commerce. Le commerçant vérifie le code et confirme le retrait; la réservation passe au statut « retiré ». Un code invalide ou un utilisateur sans rôle commerçant ne permet pas de confirmer le retrait.
6. **Administration** — L'administrateur crée ou modifie un compte, le suspend ou le réactive, puis consulte les indicateurs et l'audit. Un compte suspendu ne peut pas se connecter; un client ou un commerçant ne peut pas accéder aux fonctions d'administration.

### Périmètre et limites

- Le paiement en ligne n'est pas inclus dans le MVP : il se fait directement au commerce lors du retrait.
- La suggestion de remise est une règle métier locale explicable, et non une IA externe entraînée; elle ne modifie jamais automatiquement le prix.
- Les scénarios Playwright authentifiés simulent les réponses de l'API afin de ne pas modifier la base Docker; ils vérifient l'interface, pas l'intégration complète avec PostgreSQL.
- Le test de performance mesure l'endpoint de recherche des paniers, et non un parcours complet de 20 personnes dans l'application.

## Structure

- `frontend/` : interface Angular 22.
- `backend/` : API REST Spring Boot, sécurité Spring Security/JWT et accès PostgreSQL via JPA.
- `docker-compose.yml` : base de données, API et site web.
- `qa/` : scripts de contrôle de reprise et matrice de traçabilité ISO 25010.

## Vérification qualité

La matrice [qa/traceability.csv](./qa/traceability.csv) relie les exigences ISO 25010 aux tests. Les tests backend (`SaveBiteFlowTest` et `SaveBiteCrudAuditTest`) sont des tests API/intégration MockMvc sur H2; `BasketSuggestionTest` couvre l'unité. Les tests Angular de `frontend/src/app/api.service.spec.ts` vérifient la session et l'intercepteur HTTP. Les scénarios Playwright de `frontend/e2e/` s'exécutent dans Chromium et Firefox et vérifient la vitrine, la recherche, le mobile et l'affichage des espaces client, commerçant et administrateur. Pour ne pas modifier la base Docker, les scénarios authentifiés simulent les réponses API : ils vérifient l'interface, pas l'intégration complète avec PostgreSQL.

### Cahier de tests

| ID | Niveau / scénario | Préconditions et étapes principales | Résultat attendu / preuve |
|---|---|---|---|
| CT-01 | Backend — inscription et connexion | Créer un client ou un commerçant, puis se connecter avec ses identifiants. Tenter aussi une connexion avec un compte suspendu. | La connexion valide renvoie une session JWT; les mauvais identifiants et le compte suspendu sont refusés. `SaveBiteCrudAuditTest`. |
| CT-02 | Backend — autorisations par rôle | Se connecter comme client et appeler une route réservée au commerçant ou à l'administrateur. | L'accès est refusé; seuls les rôles autorisés peuvent accéder à leurs routes. `SaveBiteFlowTest`, `SaveBiteCrudAuditTest`. |
| CT-03 | Backend — fiche commerce et CRUD des paniers | Créer et modifier la fiche commerce; publier, modifier et supprimer des paniers; tenter de créer une seconde fiche commerce. | Les opérations valides réussissent, le doublon est refusé et les événements de suppression sont auditables. `SaveBiteCrudAuditTest`. |
| CT-04 | Backend — recherche et pagination | Rechercher par ville et catégorie sur plusieurs pages; vérifier aussi le résultat sur 1 000 offres de test. | Les résultats correspondent aux filtres; les métadonnées et le nombre d'éléments par page sont corrects. `SaveBiteCrudAuditTest`. |
| CT-05 | Unitaire — suggestion de prix | Cas proche du retrait : prix initial 10 TND, stock 8, retrait dans 30 minutes. Cas plus éloigné : 12 TND, stock 2, retrait dans 5 heures. | Le premier cas suggère 50–60 % de remise et 4 TND; le second 20–40 % et 8,40 TND. La suggestion reste indicative. `BasketSuggestionTest`. |
| CT-06 | Backend — réservation et stock concurrent | Publier un panier de quantité 1; faire réserver ce panier par deux clients; annuler ensuite la réservation gagnante et réserver de nouveau. | Une seule réservation réussit; l'autre est refusée; l'annulation restitue le stock. `SaveBiteFlowTest`. |
| CT-07 | Backend — retrait | Réserver un panier, récupérer son code et le soumettre comme commerçant; essayer également avec un rôle non autorisé. | Le code valide fait passer la réservation à `PICKED_UP`; l'accès non autorisé est refusé. `SaveBiteFlowTest`. |
| CT-08 | Backend — administration et audit | Créer, modifier, suspendre, réactiver et supprimer un compte; demander un intervalle de dates invalide; consulter l'audit. | Les changements sont persistés, un compte suspendu ne peut pas se connecter, la période invalide est refusée et l'audit est consultable. `SaveBiteCrudAuditTest`. |
| CT-09 | Frontend — fonctions du service API | Tester la connexion, la sauvegarde/suppression de session et l'ajout du jeton aux requêtes authentifiées. | Les trois tests unitaires Angular passent. `frontend/src/app/api.service.spec.ts`; commande `npm test`. |
| CT-10 | E2E — vitrine, rôles et navigateurs | Ouvrir la vitrine, rechercher au clavier puis vérifier les vues client, commerçant et administrateur dans Chromium et Firefox. | Les vues et actions attendues sont visibles, sans erreur JavaScript. Les scénarios authentifiés simulent l'API. `frontend/e2e/`; commande `npm run test:e2e`. |
| CT-11 | E2E — affichage mobile | Afficher la vitrine avec une largeur de 375 px dans Chromium et Firefox. | La page ne déborde pas horizontalement et les éléments principaux restent visibles. `frontend/e2e/compatibility.spec.ts`. |
| CT-12 | Performance — recherche de paniers | Exécuter le script avec 20 requêtes simultanées sur 10 séries, plus 5 requêtes de démarrage, contre l'application disponible. | Les 205 réponses sont HTTP 200 et le p95 est inférieur à 500 ms. Cela mesure l'endpoint de recherche, pas un parcours complet de 20 utilisateurs. `frontend/qa/performance.mjs`; commande `npm run qa:performance`. |
| CT-13 | Fiabilité — persistance après redémarrage API | Depuis la racine, exécuter le script de reprise avec l'instance Docker et le compte admin configuré dans `.env`. | Le redémarrage de l'API ne supprime pas les comptes enregistrés. `qa/restart-persistence.mjs`. |
| CT-14 | Sécurité — dépendances et analyses statiques/dynamiques | Exécuter `npm audit`, SpotBugs, Dependency-Check et le plan ZAP Baseline sur l'instance locale autorisée. | Générer les rapports disponibles et analyser les findings; un scan non exécuté n'est pas un test réussi. Dependency-Check nécessite `NVD_API_KEY`; le plan ZAP actuel fait une exploration et une analyse passive, sans active scan. |

Les tests backend utilisent H2 en mode compatible PostgreSQL et ne modifient pas la base Docker. Les résultats d'exécution disponibles, dont les rapports Surefire, JaCoCo, Angular, Playwright et performance, sont regroupés sous `qa/reports/`; voir aussi [qa/reports/evidence.md](./qa/reports/evidence.md) pour le dernier état des contrôles.

```powershell
# Tests unitaires/API/intégration; rapports Surefire et JaCoCo, seuil minimal 70 %
Set-Location backend
.\mvnw.cmd verify
Set-Location ..

# Tests unitaires Angular, build et tests E2E dans Chromium et Firefox
Set-Location frontend
npm ci
npx playwright install chromium firefox
npm test
npm run build
npm run test:e2e

# Charge : 20 clients concurrents, p95 < 500 ms; écrit le JSON de résultat
npm run qa:performance
```

Exécuter ces commandes depuis la racine du dépôt. Les tests backend utilisent H2; les E2E et le test de charge ciblent l'application Docker sur `http://localhost:4200`. Pour tester la reprise, exécuter depuis la racine `node qa/restart-persistence.mjs`; ce contrôle lit le compte admin de `.env`, redémarre le conteneur API et vérifie que la liste des comptes n'a pas changé.

Rapports communs dans `qa/reports/` :

- `backend-tests/` : résultats XML/TXT Surefire.
- `jacoco/index.html` et `jacoco/jacoco.xml` : couverture Java; seuil de build à 70 %.
- `angular-tests.json` : résultats détaillés des tests unitaires Angular.
- `playwright-results.json` : résultats E2E par navigateur.
- `dependency-check/` : rapport OWASP Dependency-Check, si le scan a pu être exécuté.
- `performance-latest.json` : latences et seuil de charge.
- `npm-audit.json` : rapport npm complet (l'audit peut se terminer avec le code 1 si des avis sont présents).
- `spotbugs.xml` : copie du rapport SAST SpotBugs après la commande ci-dessous.
- `evidence.md` et `traceability.csv` : synthèse et traçabilité.

Pour consulter les résultats dans une page unique du navigateur, régénérer le tableau de bord HTML après les tests puis l'ouvrir :

```powershell
node qa\render-report.mjs
Start-Process .\qa\reports\index.html
```

Le tableau de bord agrège les résultats présents et propose des liens vers les rapports détaillés, dont le HTML JaCoCo. Il reste local au poste; relancer le générateur après chaque nouvelle exécution des tests.

Contrôles sécurité (n'exécuter le DAST que sur l'instance locale autorisée) :

```powershell
New-Item -ItemType Directory -Force -Path qa\reports | Out-Null
Set-Location frontend
npm audit --json | Out-File ..\qa\reports\npm-audit.json -Encoding utf8
npm audit --omit=dev
Set-Location ..\backend
if (-not $env:NVD_API_KEY) { throw "Configurez NVD_API_KEY localement avant Dependency-Check; ne versionnez pas la clé." }
.\mvnw.cmd org.owasp:dependency-check-maven:13.0.0:check "-DnvdApiKey=$env:NVD_API_KEY"
.\mvnw.cmd com.github.spotbugs:spotbugs-maven-plugin:4.8.6.6:spotbugs
Copy-Item target\spotbugsXml.xml ..\qa\reports\spotbugs.xml -Force
Set-Location ..

# DAST ZAP 2.17.0 Baseline passif; fermer ZAP Desktop avant d'utiliser son profil en ligne de commande
java -jar "$env:ProgramFiles\ZAP\Zed Attack Proxy\zap-2.17.0.jar" -cmd -silent -dir "$env:USERPROFILE\ZAP" -host 127.0.0.1 -port 8091 -autorun "$PWD\qa\zap-baseline.yaml"
```

ZAP crée `qa/reports/zap-baseline.html` uniquement si le scan aboutit. Dependency-Check exige une clé NVD dans `NVD_API_KEY`; configurez-la uniquement dans l'environnement local et ne la versionnez pas. Le filtre `backend/spotbugs-exclude.xml` ne vise que les accesseurs des associations JPA dont les entités ne sont pas sérialisées directement; toute nouvelle exclusion doit être justifiée. Les commandes de scan ne signifient pas que tous les scans passent : consulter [qa/reports/evidence.md](./qa/reports/evidence.md) pour les résultats, avertissements et blocages actuellement constatés. Les rapports automatisés ne constituent ni une certification ISO ni une preuve d'absence de vulnérabilité.

### Rapport de sécurité — état au 25 novembre 2026

| Catégorie | Outil | Résultat observé | Statut / rapport |
|---|---|---|---|
| **SAST** — analyse statique du code Java | SpotBugs | 0 finding après application du filtre ciblé sur les accesseurs d'associations JPA. Ces exclusions sont documentées dans `backend/spotbugs-exclude.xml`; elles ne prouvent pas à elles seules l'absence de vulnérabilités. | Exécuté. [Rapport SpotBugs](./qa/reports/spotbugs.xml). |
| **SCA** — analyse des dépendances JavaScript | `npm audit` | 0 vulnérabilité dans l'audit complet et 0 vulnérabilité avec `npm audit --omit=dev`. | Exécuté. [Rapport npm audit](./qa/reports/npm-audit.json). |
| **SCA** — analyse des dépendances Java | OWASP Dependency-Check 13.0.0 | Scan non exécuté : la variable locale `NVD_API_KEY` n'était pas configurée. Aucun rapport n'a été généré. | Non exécuté; aucune conclusion possible sur les dépendances Java. |
| **DAST** — scan dynamique de l'application locale | OWASP ZAP 2.17.0 Baseline | Scan passif terminé sur `http://localhost:4200`; l'araignée a trouvé 13 URL. Résultat : 0 alerte High, 1 Medium (en-tête CSP absent), 2 Low (version Nginx divulguée dans `Server`, en-tête `X-Content-Type-Options` absent) et 2 Informational (commentaires suspects et détection d'application web). Aucun active scan n'a été lancé. | Exécuté; findings à examiner, sans preuve d'exploitabilité. [Rapport ZAP HTML](./qa/reports/zap-baseline.html). |

Ce bilan distingue les contrôles réellement exécutés de ceux qui restent à lancer. Un scan absent ne signifie ni « zéro vulnérabilité » ni « scan réussi ». La synthèse des preuves et des limites est également disponible dans [qa/reports/evidence.md](./qa/reports/evidence.md); relancer les contrôles après toute modification importante du code ou des dépendances.
