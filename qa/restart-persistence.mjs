import { execFile } from 'node:child_process';
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { promisify } from 'node:util';

// redémarre l’API et vérifie que les comptes sont toujours présents.
const execFileAsync = promisify(execFile);
const baseUrl = process.env.BASE_URL ?? 'http://localhost:4200';
const projectRoot = fileURLToPath(new URL('../', import.meta.url));
let envFile = '';
try {
  // Lit uniquement le fichier local ignoré par Git; aucun secret n'est affiché.
  envFile = await readFile(new URL('../.env', import.meta.url), 'utf8');
} catch (error) {
  if (error.code !== 'ENOENT') throw error;
}
const envValues = Object.fromEntries(envFile.split(/\r?\n/).filter((line) => line && !line.startsWith('#'))
  .map((line) => {
    const separator = line.indexOf('=');
    if (separator < 0) return [line, ''];
    const key = line.slice(0, separator);
    const value = line.slice(separator + 1);
    return [key, value.replace(/^(['"])(.*)\1$/, '$2')];
  }));
const email = process.env.SAVE_BITE_ADMIN_EMAIL || envValues.SAVE_BITE_ADMIN_EMAIL;
const password = process.env.SAVE_BITE_ADMIN_PASSWORD || envValues.SAVE_BITE_ADMIN_PASSWORD;

if (!email || !password) {
  throw new Error('Set SAVE_BITE_ADMIN_EMAIL and SAVE_BITE_ADMIN_PASSWORD to run this check.');
}

async function adminAccounts() {
  // Utilise l'API admin pour obtenir une empreinte triée des comptes avant/après redémarrage.
  const login = await fetch(new URL('/api/auth/login', baseUrl), {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ email, password }),
  });
  if (!login.ok) throw new Error(`Admin login failed with HTTP ${login.status}.`);
  const { token } = await login.json();
  const accounts = await fetch(new URL('/api/admin/users', baseUrl), {
    headers: { authorization: `Bearer ${token}` },
  });
  if (!accounts.ok) throw new Error(`Admin user listing failed with HTTP ${accounts.status}.`);
  return (await accounts.json()).map(({ id, email: accountEmail }) => `${id}:${accountEmail}`).sort();
}

const before = await adminAccounts();
// Redémarre seulement l'API; le conteneur PostgreSQL et son volume restent en place.
await execFileAsync('docker', ['compose', 'restart', 'api'], { cwd: projectRoot });

let ready = false;
// Attend au maximum 60 secondes que l'API accepte de nouveau les requêtes.
for (let attempt = 0; attempt < 30; attempt += 1) {
  try {
    const response = await fetch(new URL('/api/baskets', baseUrl), { signal: AbortSignal.timeout(2000) });
    if (response.ok) {
      ready = true;
      break;
    }
    await new Promise((resolve) => setTimeout(resolve, 2000));
  } catch {
    await new Promise((resolve) => setTimeout(resolve, 2000));
  }
}
if (!ready) throw new Error('API did not recover within 60 seconds after restart.');

const after = await adminAccounts();
// Compare l'ensemble complet des identifiants et e-mails, sans se limiter au nombre de comptes.
if (JSON.stringify(before) !== JSON.stringify(after)) {
  throw new Error('The persisted account set changed after the API restart.');
}
console.log(JSON.stringify({ restarted: true, recovered: true, accountCount: after.length }));
