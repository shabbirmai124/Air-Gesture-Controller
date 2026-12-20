import { VisionRuntime } from './vision-runtime.js';

// The same runtime can run on the main thread when workers or OffscreenCanvas are unavailable.
export class MainThreadVision {
  constructor(base) {
    this.closed=false; this.runtime=new VisionRuntime(base,(w,h)=>{
      const canvas=document.createElement('canvas');canvas.width=w;canvas.height=h;return canvas;
    });
  }
  postMessage(data) {
    Promise.resolve().then(async()=>{
      if(this.closed) {data.bitmap?.close();return;}
      if(data.type==='init') {
        const delegate=await this.runtime.init(data.vision,false);
        if(this.closed) {this.runtime.close();return;}
        this.onmessage?.({data:{type:'ready',delegate}});
      } else if(data.type==='frame') this.onmessage?.({data:this.runtime.observe(data.bitmap,data.timestamp)});
    }).catch(err=>{if(!this.closed)this.onmessage?.({data:{type:'error',message:String(err?.message??err)}});});
  }
  terminate() { this.closed=true; this.runtime.close(); }
}
