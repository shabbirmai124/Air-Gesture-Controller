import crypto from 'node:crypto';
import fs from 'node:fs';

const MODEL_PATH = 'public/models/hand_landmarker.task';
const EXPECTED_MIN_BYTES = 7_000_000;
const EXPECTED_SHA256 = 'fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1';

if (!fs.existsSync(MODEL_PATH)) {
  console.error(`FAIL: Missing model bundle at ${MODEL_PATH}`);
  process.exit(1);
}

const data = fs.readFileSync(MODEL_PATH);
if (data.byteLength < EXPECTED_MIN_BYTES) {
  console.error(`FAIL: Model bundle appears truncated (${data.byteLength} bytes)`);
  process.exit(1);
}

const head = data.subarray(0, 32).toString('utf8').toLowerCase();
if (head.includes('<!doctype') || head.includes('<html')) {
  console.error('FAIL: Model bundle contains HTML instead of binary weights');
  process.exit(1);
}

const hash = crypto.createHash('sha256').update(data).digest('hex');
if (hash !== EXPECTED_SHA256) {
  console.error(`FAIL: SHA-256 mismatch. Expected ${EXPECTED_SHA256}, got ${hash}`);
  process.exit(1);
}

console.log(`PASS: ${MODEL_PATH} verified (${data.byteLength} bytes, sha256=${hash})`);
