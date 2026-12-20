import {readFile} from 'node:fs/promises';

export async function loadSettings(root) {
  const defaults=JSON.parse(await readFile(new URL('../../config/defaults.json',root),'utf8'));
  function shape(value,example,key='settings') {
    if(example && typeof example==='object' && !Array.isArray(example)) {
      if(!value || typeof value!=='object') throw new Error(`Invalid ${key}`);
      for(const [k,v] of Object.entries(example)) shape(value[k],v,`${key}.${k}`);
    } else if(typeof example==='number') {
      if(!Number.isFinite(value)) throw new Error(`Invalid ${key}`);
    } else if(key.includes('.bindings.') && value===null) return;
    else if(typeof value!==typeof example) throw new Error(`Invalid ${key}`);
  }
  try {
    const s=JSON.parse(await readFile(new URL('../../config/settings.json',root),'utf8'));
    shape(s,defaults);
    const z=s.zone,g=s.gestures,f=s.filter;
    if(!(0<=z.left&&z.left<z.right&&z.right<=1&&0<=z.top&&z.top<z.bottom&&z.bottom<=1&&
      0<g.pinch_engage&&g.pinch_engage<g.pinch_release&&g.pinch_release<=1&&g.dropout_frames>=1&&
      Object.values(g).every(v=>v>0)&&f.min_cutoff>0&&f.d_cutoff>0&&f.beta>=0&&
      ((s.camera.width===640&&s.camera.height===480)||(s.camera.width===1280&&s.camera.height===720))&&
      Object.values(s.vision).every(v=>v>=0&&v<=1)&&Object.values(s.profiles).every(p=>p.pointer_cutoff>0))) throw new Error('Invalid ranges');
    if(Object.values(s.profiles).some(p=>!p.landmark_filter || p.landmark_filter.min_cutoff<=0 || p.landmark_filter.d_cutoff<=0 || p.landmark_filter.beta<0))
      throw new Error('Invalid profile smoothing');
    return s;
  } catch(error) { console.warn(`Invalid settings, using bundled defaults: ${error.message}`); return defaults; }
}
