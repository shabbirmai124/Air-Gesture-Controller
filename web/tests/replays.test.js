import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { gunzipSync } from 'node:zlib';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import { GestureEngine } from '../src/engine.js';
import { HandOwnership } from '../src/ownership.js';

const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'../..');
const settings=JSON.parse(readFileSync(path.join(root,'config/settings.json'),'utf8'));
const fixtures=path.join(root,'tests/fixtures');
const cases=JSON.parse(readFileSync(path.join(fixtures,'manifest.json'),'utf8'));

test('steady wake tolerates tracking jitter but rejects moving palms',()=>{
  const first=JSON.parse(gunzipSync(readFileSync(path.join(fixtures,cases[0].file))).toString().split('\n')[0]);
  const run=moving=>{
    const engine=new GestureEngine(settings);
    for(let i=0;i<70;i++) {
      const dx=moving?.14*Math.sin(i*.33):.008*Math.sin(i*2.31);
      const dy=moving?0:.008*Math.cos(i*1.73);
      const points=first.points.map(([x,y,z])=>[x+dx,y+dy,z]);
      engine.update(points,i*33,640,480);
    }
    return engine.awake;
  };
  assert.equal(run(false),true); assert.equal(run(true),false);
});

test('QA-12 invalid tracking and duplicate timestamps recover',()=>{
  const engine=new GestureEngine(settings);
  for(let i=0;i<8;i++) assert.deepEqual(engine.update(null,1,640,480),[]);
  assert.equal(engine.awake,false);
  assert.equal(engine.phase,'Idle');
});
for(const c of cases) test(c.id+' '+c.name,()=>{
  const engine=new GestureEngine(settings,c.profile), owner=new HandOwnership(settings.zone,settings.gestures.dropout_frames);
  const lines=gunzipSync(readFileSync(path.join(fixtures,c.file))).toString().trim().split('\n');
  const events=[];
  for(const line of lines) {
    const f=JSON.parse(line), points=owner.select(f.points,f.timestamp_ms,f.width,f.height);
    events.push(...engine.update(points,f.timestamp_ms,f.width,f.height));
  }
  const counts={}; for(const e of events) counts[e.type]=(counts[e.type]||0)+1;
  for(const [kind,n] of Object.entries(c.expected)) assert.equal(counts[kind]||0,n,JSON.stringify(counts));
  const allowed=new Set(Object.keys(c.expected));
  if(c.check==='volume') {
    allowed.add('volume');allowed.add('volume_end');
    const v=events.filter(e=>e.type==='volume'); assert.ok(v.length>=5);
    assert.ok(v.every(e=>e.value>=0&&e.value<=1));
    assert.ok(v.slice(1).every((e,i)=>e.timestamp_ms-v[i].timestamp_ms>=60));
    assert.equal(counts.volume_end,1);
  }
  if(c.check==='dropout') {allowed.add('steer');allowed.add('steer_end');assert.equal(engine.awake,false);}
  if(c.check==='hover') assert.equal(counts.play_pause||0,0);
  assert.ok(Object.keys(counts).every(k=>allowed.has(k)),JSON.stringify(counts));
});
for(const c of cases.filter(c=>c.profiles)) test(c.id+' all profiles',()=>{
  const lines=gunzipSync(readFileSync(path.join(fixtures,c.file))).toString().trim().split('\n');
  for(const profile of c.profiles) {
    const engine=new GestureEngine(settings,profile),owner=new HandOwnership(settings.zone,settings.gestures.dropout_frames);
    for(const line of lines) {
      const f=JSON.parse(line),points=owner.select(f.points,f.timestamp_ms,f.width,f.height);
      const events=engine.update(points,f.timestamp_ms,f.width,f.height);
      if(c.id==='QA-04') assert.equal(events.length,0);
      else if(f.timestamp_ms>=50*33 && f.timestamp_ms<230*33) assert.ok(events.every(e=>e.phase==='end'));
    }
  }
});
