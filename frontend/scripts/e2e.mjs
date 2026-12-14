import { spawnSync } from 'node:child_process';
import { createServer } from 'node:net';

const port = await new Promise((resolve, reject) => {
  const server = createServer();
  server.once('error', reject);
  server.listen(0, '127.0.0.1', () => {
    const address = server.address();
    const chosen = typeof address === 'object' && address ? address.port : 0;
    server.close(() => resolve(chosen));
  });
});

if (!port) {
  throw new Error('Could not allocate a port for the browser gate');
}

const result = spawnSync('npx', ['playwright', 'test'], {
  stdio: 'inherit',
  env: { ...process.env, PLAYWRIGHT_PORT: String(port) },
});

process.exit(result.status ?? 1);
