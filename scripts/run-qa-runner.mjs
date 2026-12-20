import { rolldown } from 'rolldown';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const tmpOut = path.join(os.tmpdir(), `air-gesture-qa-${Date.now()}.mjs`);

try {
  const bundle = await rolldown({
    input: 'scripts/run-qa.ts',
    platform: 'node',
  });
  await bundle.write({
    file: tmpOut,
    format: 'esm',
  });
  await import(pathToFileURL(tmpOut).href);
} finally {
  if (fs.existsSync(tmpOut)) {
    fs.unlinkSync(tmpOut);
  }
}
