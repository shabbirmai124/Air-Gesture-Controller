import { build } from 'esbuild';
import { cp, mkdir, rm, readdir, readFile, writeFile, unlink } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import { loadSettings } from './settings.mjs';
import { pathToFileURL } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const dist = path.join(root, 'dist');
if(path.dirname(dist)!==root || path.basename(dist)!=='dist') throw new Error('Unexpected build directory');
await rm(dist, { recursive: true, force: true });
await mkdir(path.join(dist, 'assets'), { recursive: true });
await Promise.all([
  cp(path.join(root, 'public'), dist, { recursive: true, filter: source=>!source.endsWith('.ico') }),
  cp(path.join(root, 'node_modules/@mediapipe/tasks-vision/wasm'), path.join(dist, 'assets/wasm'), {
    recursive: true, filter: source => !path.basename(source).startsWith('mask_tracker')
  }),
  cp(path.join(root, '../models/hand_landmarker.task'), path.join(dist, 'models/hand_landmarker.task'), { recursive: true }),
]);
const fingerprint=bytes=>createHash('sha256').update(bytes).digest('hex').slice(0,12);
async function bundle(source,format,name,define={}) {
  const result=await build({entryPoints:[path.join(root,source)],bundle:true,format,target:'es2022',write:false,define});
  const bytes=result.outputFiles[0].contents, filename=`${name}.${fingerprint(bytes)}.js`;
  await writeFile(path.join(dist,filename),bytes); return filename;
}
const worker=await bundle('src/vision-worker.js','iife','vision-worker');
const settings=await loadSettings(pathToFileURL(path.join(root,'scripts','build.mjs')));
const app=await bundle('src/app.js','esm','app',{__VISION_WORKER__:JSON.stringify('./'+worker),__APP_SETTINGS__:JSON.stringify(settings)});
const css=await readFile(path.join(dist,'style.css')), style=`style.${fingerprint(css)}.css`;
await writeFile(path.join(dist,style),css); await unlink(path.join(dist,'style.css'));
const html=await readFile(path.join(dist,'index.html'),'utf8');
await writeFile(path.join(dist,'index.html'),html.replace('./app.js','./'+app).replace('./style.css','./'+style));
async function filesIn(dir, prefix='') {
  const items=await readdir(dir,{withFileTypes:true}), files=[];
  for(const item of items) {
    const rel=prefix+item.name;
    if(item.isDirectory()) files.push(...await filesIn(path.join(dir,item.name),rel+'/'));
    else files.push(rel);
  }
  return files.sort();
}
const files=await filesIn(dist), hash=createHash('sha256');
for(const file of files) { hash.update(file); hash.update(await readFile(path.join(dist,file))); }
const version=hash.digest('hex').slice(0,16);
const template=await readFile(path.join(root,'scripts/sw-template.js'),'utf8');
await writeFile(path.join(dist,'sw.js'),template.replace('__VERSION__',version).replace('__FILES__',JSON.stringify(files)));
console.log('Built local web controller in web/dist');
