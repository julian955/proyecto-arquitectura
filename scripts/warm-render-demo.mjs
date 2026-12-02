// One-time health checks before a demo. Does not keep services awake or call Gemini.
const paths = { frontend: '/healthz', auth: '/actuator/health', business: '/actuator/health', ai: '/actuator/health', gateway: '/actuator/health' };
const targets = new Map();
for (const argument of process.argv.slice(2)) {
  const match = argument.match(/^--(frontend|auth|business|ai|gateway)=(https?:\/\/.+)$/);
  if (!match) throw new Error('Usá --frontend=https://... --auth=https://... --business=https://... --ai=https://... --gateway=https://...');
  const url = new URL(match[2]);
  if (url.username || url.password || url.search || url.hash || url.pathname !== '/') throw new Error('Usá solo el origen público de cada servicio, sin credenciales ni rutas.');
  targets.set(match[1], new URL(paths[match[1]], url));
}
if (targets.size !== 5) throw new Error('Se requieren las cinco URLs de los servicios.');
const results = await Promise.all([...targets].map(async ([name, url]) => {
  try {
    const response = await fetch(url, { signal: AbortSignal.timeout(120000) });
    const text = await response.text();
    const ready = response.ok && (name === 'frontend' ? text.trim() === 'ok' : (() => { try { return JSON.parse(text).status === 'UP'; } catch { return false; } })());
    console.log(`${name}: ${ready ? 'listo' : `todavía no está listo (HTTP ${response.status})`}`);
    return ready;
  } catch { console.log(`${name}: no respondió a tiempo; revisá su estado en Render`); return false; }
}));
if (results.some(ready => !ready)) process.exitCode = 1;
