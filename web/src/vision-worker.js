import { VisionRuntime } from './vision-runtime.js';

let runtime=null, vision=null;
const makeCanvas=(w,h)=>new OffscreenCanvas(w,h);
self.onmessage=async ({data})=>{
  try {
    if(data.type==='init') {
      vision=data.vision; runtime=new VisionRuntime(self.location.href,makeCanvas);
      const delegate=await runtime.init(vision); self.postMessage({type:'ready',delegate});
    } else if(data.type==='close') { runtime?.close(); self.close(); }
    else if(data.type==='frame') {
      if(!runtime?.task) {data.bitmap.close();throw new Error('Vision is not ready.');}
      try { self.postMessage(runtime.observe(data.bitmap,data.timestamp)); }
      catch(err) {
        if(runtime.delegate!=='GPU') throw err;
        runtime.close(); const delegate=await runtime.init(vision,false);
        self.postMessage({type:'retry',delegate});
      }
    }
  } catch(err) { self.postMessage({type:'error',message:String(err?.message??err)}); }
};
