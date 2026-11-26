import { mkdir, writeFile } from 'node:fs/promises';
import { dirname, resolve } from 'node:path';
import { performance } from 'node:perf_hooks';
import { fileURLToPath } from 'node:url';

const baseUrl = process.env.BASE_URL ?? 'http://localhost:4200';
const concurrency = Number(process.env.CONCURRENCY ?? 20);
const rounds = Number(process.env.ROUNDS ?? 10);
const maxP95Ms = Number(process.env.MAX_P95_MS ?? 500);
const durations = [];
const statuses = [];
// envoie des requêtes à la liste des paniers avec 20 requêtes simultanées;
//  le seuil est un p95 inférieur à 500 ms.

// Mesure une requête publique de recherche des paniers et conserve son statut HTTP.
async function request() {
  const start = performance.now();
  const response = await fetch(new URL('/api/baskets?page=0&size=12', baseUrl));
  await response.arrayBuffer();
  durations.push(performance.now() - start);
  statuses.push(response.status);
}

// Ajoute 5 requêtes de démarrage; elles restent incluses dans les statistiques du rapport.
for (let warmup = 0; warmup < 5; warmup += 1) await request();
// Exécute 20 requêtes simultanées pendant 10 séries par défaut.
for (let round = 0; round < rounds; round += 1) {
  await Promise.all(Array.from({ length: concurrency }, request));
}

const sorted = [...durations].sort((a, b) => a - b);
// Le percentile est calculé sur les durées triées, avec l'index supérieur correspondant.
const percentile = (value) => sorted[Math.ceil(value * sorted.length) - 1];
const report = {
  baseUrl,
  concurrency,
  rounds,
  measuredRequests: durations.length,
  successfulResponses: statuses.filter((status) => status === 200).length,
  p50Ms: Number(percentile(0.5).toFixed(2)),
  p95Ms: Number(percentile(0.95).toFixed(2)),
  maxMs: Number(sorted.at(-1).toFixed(2)),
  maxP95Ms,
  passed: statuses.every((status) => status === 200) && percentile(0.95) < maxP95Ms,
  measuredAt: new Date().toISOString(),
};

// Le script échoue si une réponse n'est pas HTTP 200 ou si le p95 atteint le seuil.
console.log(JSON.stringify(report, null, 2));
const reportPath = process.env.REPORT_PATH
  ? resolve(process.env.REPORT_PATH)
  : fileURLToPath(new URL('../../qa/reports/performance-latest.json', import.meta.url));
await mkdir(dirname(reportPath), { recursive: true });
await writeFile(reportPath, `${JSON.stringify(report, null, 2)}\n`, 'utf8');
if (!report.passed) process.exitCode = 1;
