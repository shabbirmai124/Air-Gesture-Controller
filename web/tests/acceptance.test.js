import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {gunzipSync} from 'node:zlib';
import {fileURLToPath} from 'node:url';
import path from 'node:path';
import {GestureEngine} from '../src/engine.js';
import {HandOwnership} from '../src/ownership.js';

const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'../..');
const qa=path.join(root,'tests/qa');
const settings=JSON.parse(readFileSync(path.join(root,'config/settings.json'),'utf8'));
const cases=JSON.parse(readFileSync(path.join(qa,'manifest.json'),'utf8'));
for(const c of cases) test(c.id+' '+c.name,()=>{
  const engine=new GestureEngine(settings,c.profile);
  const owner=new HandOwnership(settings.zone,settings.gestures.dropout_frames,settings.gestures.ownership_lock_ms);
  const frames=gunzipSync(readFileSync(path.join(qa,c.file))).toString().trim().split('\n');
  const events=[];
  for(const line of frames) {
    const f=JSON.parse(line),p=owner.select(f.points,f.timestamp_ms,f.width,f.height);
    events.push(...engine.update(p,f.timestamp_ms,f.width,f.height));
  }
  const counts={}; for(const e of events) counts[e.type]=(counts[e.type]||0)+1;
  if(c.check==='volume') {
    const v=events.filter(e=>e.type==='volume'); assert.ok(v.length>=5);
    assert.ok(v.slice(1).every((e,i)=>e.timestamp_ms-v[i].timestamp_ms>=settings.gestures.axis_interval_ms && e.value>=v[i].value));
    assert.ok(v.slice(1).every((e,i)=>Math.abs(e.value-v[i].value)>=settings.gestures.axis_deadband-1e-9));
    assert.ok(Object.keys(counts).every(k=>['volume','volume_end'].includes(k)));
    assert.equal(counts.volume_end,1);
  } else {
    if(c.check==='dropout') {
      assert.equal(engine.awake,false); assert.ok(counts.steer>=1 && counts.steer_end>=1);
      delete counts.steer; delete counts.steer_end;
    }
    assert.deepEqual(counts,c.expected);
  }
});
