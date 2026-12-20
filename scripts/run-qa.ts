import { runAllQaTests } from '../src/gesture_ctrl/qa/qaSuite';

const results = runAllQaTests();
let failed = 0;

for (const r of results) {
  const mark = r.passed ? 'PASS' : 'FAIL';
  if (!r.passed) failed += 1;
  console.log(`[${mark}] ${r.id} ${r.name} (${r.durationMs.toFixed(2)} ms) — ${r.detail}`);
}

console.log(`\nSummary: ${results.length - failed}/${results.length} passed, ${failed} failed.`);
if (failed > 0) {
  process.exit(1);
}
