import { readdirSync, readFileSync, writeFileSync, existsSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const qaDirectory = path.dirname(fileURLToPath(import.meta.url));
const reportsDirectory = path.join(qaDirectory, 'reports');
const outputFile = path.join(reportsDirectory, 'index.html');

// N'intègre que les valeurs utiles au résumé; les chemins machine présents dans certains JSON sont exclus.
function readOptional(relativePath) {
  const file = path.join(reportsDirectory, relativePath);
  return existsSync(file) ? readFileSync(file, 'utf8').replace(/^\uFEFF/, '') : null;
}

function escapeHtml(value) {
  return String(value).replace(/[&<>"']/g, (character) => ({
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;',
  })[character]);
}

function attributes(source) {
  return Object.fromEntries([...source.matchAll(/([\w:-]+)=(?:"([^"]*)"|'([^']*)')/g)]
    .map((match) => [match[1], match[2] ?? match[3]]));
}

function link(relativePath, label) {
  return `<a href="${escapeHtml(relativePath)}">${escapeHtml(label)}</a>`;
}

const backendTestDirectory = path.join(reportsDirectory, 'backend-tests');
const backendReports = (existsSync(backendTestDirectory) ? readdirSync(backendTestDirectory) : [])
  .filter((name) => name.endsWith('.xml'))
  .map((name) => {
    const xml = readOptional(path.join('backend-tests', name));
    const match = xml?.match(/<testsuite\b([^>]*)>/);
    if (!match) return null;
    const result = attributes(match[1]);
    return {
      name: result.name ?? name,
      tests: Number(result.tests ?? 0),
      failures: Number(result.failures ?? 0),
      errors: Number(result.errors ?? 0),
      skipped: Number(result.skipped ?? 0),
      file: `backend-tests/${name}`,
    };
  })
  .filter(Boolean);

const backendTotals = backendReports.reduce((totals, report) => ({
  tests: totals.tests + report.tests,
  failures: totals.failures + report.failures,
  errors: totals.errors + report.errors,
  skipped: totals.skipped + report.skipped,
}), { tests: 0, failures: 0, errors: 0, skipped: 0 });

const jacocoXml = readOptional('jacoco/jacoco.xml');
// Le dernier compteur JaCoCo correspond au total du projet, et non à une méthode isolée.
const lineCounter = [...(jacocoXml ?? '').matchAll(/<counter\b([^>]*type="LINE"[^>]*)\/>/g)].at(-1);
const lineCounts = lineCounter ? attributes(lineCounter[1]) : null;
const lineTotal = lineCounts
  ? Number(lineCounts.covered ?? 0) + Number(lineCounts.missed ?? 0)
  : 0;
const lineCoverage = lineTotal > 0
  ? (100 * Number(lineCounts.covered ?? 0) / lineTotal).toFixed(2)
  : null;

const playwrightText = readOptional('playwright-results.json');
const playwright = playwrightText ? JSON.parse(playwrightText) : null;
const browserTests = [];
for (const suite of playwright?.suites ?? []) {
  for (const spec of suite.specs ?? []) {
    for (const test of spec.tests ?? []) {
      const result = test.results?.at(-1);
      browserTests.push({
        title: spec.title,
        project: test.projectName ?? test.projectId ?? 'Navigateur',
        status: result?.status ?? test.status ?? (spec.ok ? 'passed' : 'failed'),
        duration: result?.duration,
      });
    }
  }
}

const angularTestsText = readOptional('angular-tests.json');
const angularTestsReport = angularTestsText ? JSON.parse(angularTestsText) : null;
const angularTests = [];
for (const suite of angularTestsReport?.testResults ?? []) {
  for (const test of suite.assertionResults ?? []) {
    angularTests.push({
      suite: (test.ancestorTitles ?? []).join(' › ') || 'Angular',
      title: test.title ?? test.fullName ?? 'Test sans nom',
      status: test.status ?? 'inconnu',
      duration: test.duration,
    });
  }
}

const performanceText = readOptional('performance-latest.json');
const performance = performanceText ? JSON.parse(performanceText) : null;
const auditText = readOptional('npm-audit.json');
const audit = auditText ? JSON.parse(auditText) : null;
const auditCounts = audit?.metadata?.vulnerabilities;

const spotbugsXml = readOptional('spotbugs.xml');
const spotbugs = [...(spotbugsXml ?? '').matchAll(/<BugInstance\b([^>]*)>/g)]
  .map((match) => attributes(match[1]));
const spotbugsByPriority = spotbugs.reduce((counts, bug) => {
  const priority = bug.priority ?? 'unknown';
  counts[priority] = (counts[priority] ?? 0) + 1;
  return counts;
}, {});

const backendRows = backendReports.map((report) => `
  <tr>
    <td>${escapeHtml(report.name)}</td>
    <td>${report.tests}</td>
    <td>${report.failures}</td>
    <td>${report.errors}</td>
    <td>${report.skipped}</td>
    <td>${link(report.file, 'XML')}</td>
  </tr>`).join('');

const browserRows = browserTests.map((test) => `
  <tr>
    <td>${escapeHtml(test.title)}</td>
    <td>${escapeHtml(test.project)}</td>
    <td><span class="badge ${test.status === 'passed' ? 'pass' : 'fail'}">${escapeHtml(test.status)}</span></td>
    <td>${Number.isFinite(test.duration) ? `${Math.round(test.duration)} ms` : '—'}</td>
  </tr>`).join('');

const angularTestRows = angularTests.map((test) => `
  <tr>
    <td>${escapeHtml(test.suite)}</td>
    <td>${escapeHtml(test.title)}</td>
    <td><span class="badge ${test.status === 'passed' ? 'pass' : 'fail'}">${escapeHtml(test.status)}</span></td>
    <td>${Number.isFinite(test.duration) ? `${Math.round(test.duration)} ms` : '—'}</td>
  </tr>`).join('');

const bugRows = spotbugs.map((bug) => `
  <tr>
    <td>${escapeHtml(bug.type ?? 'Finding')}</td>
    <td>${escapeHtml(bug.abbrev ?? '—')}</td>
    <td>${escapeHtml(bug.priority ?? '—')}</td>
    <td>${escapeHtml(bug.category ?? '—')}</td>
  </tr>`).join('');

const dependencyCheckReport = existsSync(path.join(reportsDirectory, 'dependency-check', 'dependency-check-report.html'))
  ? 'dependency-check/dependency-check-report.html'
  : existsSync(path.join(qaDirectory, '..', 'backend', 'target', 'dependency-check-report.html'))
    ? '../backend/target/dependency-check-report.html'
    : null;

const generatedAt = new Date().toLocaleString('fr-FR');
const page = `<!doctype html>
<html lang="fr">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>SaveBite — Rapports QA</title>
  <style>
    :root { color-scheme: light; font-family: Segoe UI, Arial, sans-serif; color: #17352b; background: #f3f6f2; }
    body { margin: 0; }
    header { padding: 2rem max(1rem, calc((100% - 1120px) / 2)); color: white; background: #174b37; }
    header p { margin-bottom: 0; color: #d8eadf; }
    main { max-width: 1120px; margin: 1.5rem auto; padding: 0 1rem 2rem; }
    .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(210px, 1fr)); gap: 1rem; }
    section, .card { margin: 1rem 0; padding: 1.1rem; border: 1px solid #dce5dc; border-radius: 12px; background: white; box-shadow: 0 3px 12px #17352b0b; }
    .card h2 { margin: 0 0 .55rem; font-size: 1rem; }
    .metric { font-size: 1.8rem; font-weight: 700; }
    .muted { color: #617267; }
    .pass { color: #17653e; background: #e5f4e9; }
    .fail { color: #9c2f27; background: #fde9e7; }
    .badge { display: inline-block; padding: .2rem .55rem; border-radius: 20px; font-size: .85rem; font-weight: 650; }
    a { color: #176342; }
    .links { display: flex; flex-wrap: wrap; gap: .75rem 1.2rem; }
    table { width: 100%; border-collapse: collapse; text-align: left; }
    th, td { padding: .65rem .5rem; border-bottom: 1px solid #e7ece7; vertical-align: top; }
    th { color: #506258; font-size: .85rem; }
    .table-wrap { overflow-x: auto; }
    footer { padding: 1rem 0; color: #617267; font-size: .9rem; }
    @media (max-width: 600px) { header { padding: 1.5rem 1rem; } }
  </style>
</head>
<body>
  <header>
    <h1>SaveBite — Résultats QA</h1>
    <p>Tableau récapitulatif des rapports présents dans qa/reports · généré le ${escapeHtml(generatedAt)}</p>
  </header>
  <main>
    <div class="grid">
      <article class="card">
        <h2>Backend · tests automatisés</h2>
        <div class="metric">${backendTotals.tests}</div>
        <span class="badge ${backendTotals.failures + backendTotals.errors === 0 ? 'pass' : 'fail'}">
          ${backendTotals.failures + backendTotals.errors === 0 ? 'Réussis' : 'Échecs'} · ${backendTotals.failures} échec(s), ${backendTotals.errors} erreur(s)
        </span>
      </article>
      <article class="card">
        <h2>Couverture Java · JaCoCo</h2>
        <div class="metric">${lineCoverage ? `${lineCoverage} %` : 'N/D'}</div>
        <p class="muted">Lignes couvertes${lineCoverage ? ' · seuil Maven : 70 %' : ''}</p>
      </article>
      <article class="card">
        <h2>Angular · tests unitaires</h2>
        <div class="metric">${angularTestsReport ? `${angularTestsReport.numPassedTests} / ${angularTestsReport.numTotalTests}` : 'N/D'}</div>
        <p class="muted">${angularTestsReport ? `Réussis / total · ${angularTestsReport.numFailedTests} échec(s)` : 'Rapport non généré · lancez npm test'}</p>
      </article>
      <article class="card">
        <h2>Navigateurs · Playwright</h2>
        <div class="metric">${playwright?.stats?.expected ?? 'N/D'} / ${(playwright?.stats?.expected ?? 0) + (playwright?.stats?.unexpected ?? 0)}</div>
        <p class="muted">Réussis / total · ${playwright?.stats?.unexpected ?? 0} échec(s)</p>
      </article>
      <article class="card">
        <h2>Performance</h2>
        <div class="metric">${performance ? `${performance.p95Ms} ms` : 'N/D'}</div>
        <p class="muted">${performance ? `${performance.successfulResponses}/${performance.measuredRequests} réponses · seuil p95 ${performance.maxP95Ms} ms` : 'Rapport non généré'}</p>
      </article>
      <article class="card">
        <h2>npm audit · dépendances</h2>
        <div class="metric">${auditCounts?.total ?? 'N/D'}</div>
        <p class="muted">${auditCounts ? `${auditCounts.critical} critiques · ${auditCounts.high} élevées · ${auditCounts.moderate} modérées · ${auditCounts.low} faibles` : 'Rapport non généré'}</p>
      </article>
      <article class="card">
        <h2>SpotBugs · analyse statique</h2>
        <div class="metric">${spotbugsXml === null ? 'N/D' : spotbugs.length}</div>
        <p class="muted">${spotbugsXml === null ? 'Rapport non généré' : `Findings · priorités ${Object.entries(spotbugsByPriority).map(([priority, count]) => `P${priority}: ${count}`).join(' · ') || 'aucune'}`}</p>
      </article>
    </div>

    <section>
      <h2>Détails des tests backend</h2>
      <p class="muted">${backendTotals.tests} tests · ${backendTotals.skipped} ignoré(s)</p>
      <div class="table-wrap"><table>
        <thead><tr><th>Suite</th><th>Tests</th><th>Échecs</th><th>Erreurs</th><th>Ignorés</th><th>Rapport</th></tr></thead>
        <tbody>${backendRows || '<tr><td colspan="6">Rapports Surefire introuvables. Lancez backend\\mvnw.cmd verify.</td></tr>'}</tbody>
      </table></div>
    </section>

    <section>
      <h2>Détails des tests unitaires Angular</h2>
      <div class="table-wrap"><table>
        <thead><tr><th>Suite</th><th>Test</th><th>Résultat</th><th>Durée</th></tr></thead>
        <tbody>${angularTestRows || '<tr><td colspan="4">Rapport Angular introuvable. Lancez npm test dans frontend.</td></tr>'}</tbody>
      </table></div>
    </section>

    <section>
      <h2>Détails Playwright</h2>
      <div class="table-wrap"><table>
        <thead><tr><th>Scénario</th><th>Navigateur</th><th>Résultat</th><th>Durée</th></tr></thead>
        <tbody>${browserRows || '<tr><td colspan="4">Rapport Playwright introuvable. Lancez npm run test:e2e.</td></tr>'}</tbody>
      </table></div>
    </section>

    <section>
      <h2>Findings SpotBugs</h2>
      <div class="table-wrap"><table>
        <thead><tr><th>Type</th><th>Code</th><th>Priorité</th><th>Catégorie</th></tr></thead>
        <tbody>${bugRows || `<tr><td colspan="4">${spotbugsXml === null ? 'Rapport SpotBugs introuvable.' : 'Aucun finding.'}</td></tr>`}</tbody>
      </table></div>
    </section>

    <section>
      <h2>Rapports détaillés</h2>
      <div class="links">
        ${link('jacoco/index.html', 'JaCoCo HTML')}
        ${angularTestsReport ? link('angular-tests.json', 'Tests Angular JSON') : ''}
        ${link('playwright-results.json', 'Playwright JSON')}
        ${link('performance-latest.json', 'Performance JSON')}
        ${link('npm-audit.json', 'npm audit JSON')}
        ${spotbugsXml === null ? '' : link('spotbugs.xml', 'SpotBugs XML')}
        ${existsSync(path.join(reportsDirectory, 'zap-baseline.html')) ? link('zap-baseline.html', 'ZAP DAST HTML') : ''}
        ${dependencyCheckReport ? link(dependencyCheckReport, 'Dependency-Check HTML') : ''}
        ${link('evidence.md', 'Bilan QA (Markdown)')}
        ${link('../traceability.csv', 'Matrice de traçabilité')}
      </div>
    </section>
    <footer>Cette page agrège les rapports disponibles localement. Elle ne constitue pas une certification ISO.</footer>
  </main>
</body>
</html>
`;

// L'HTML est généré localement à partir des rapports; aucune donnée n'est envoyée à un service externe.
writeFileSync(outputFile, page, 'utf8');
console.log(`Rapport QA HTML créé : ${outputFile}`);
console.log(`Résumé : backend ${backendTotals.tests} tests, Angular ${angularTestsReport?.numPassedTests ?? 0} réussis, Playwright ${playwright?.stats?.expected ?? 0} réussis, couverture ${lineCoverage ?? 'N/D'} %.`);
