import { FilesetResolver, HandLandmarker } from '@mediapipe/tasks-vision';

export class VisionRuntime {
  constructor(base, makeCanvas) { this.base=new URL('.',base); this.makeCanvas=makeCanvas; this.task=null; this.last=-1; }
  async init(vision, gpu=true) {
    this.vision=vision;
    const modelURL=new URL('models/hand_landmarker.task',this.base);
    const wasmURL=new URL('assets/wasm',this.base);
    if(modelURL.origin!==this.base.origin || wasmURL.origin!==this.base.origin) throw new Error('Vision assets must use the app origin.');
    const response=await fetch(modelURL);
    if(!response.ok) throw new Error(`Model unavailable (${response.status}).`);
    if(new URL(response.url).origin!==this.base.origin) throw new Error('The model must be served from the app origin.');
    const bytes=new Uint8Array(await response.arrayBuffer());
    if(bytes.length<1000000 || bytes[2]!==0x50 || bytes[3]!==0x4b) throw new Error('The model file is incomplete or is not a binary task bundle.');
    const digest=await crypto.subtle.digest('SHA-256',bytes);
    const hash=Array.from(new Uint8Array(digest),b=>b.toString(16).padStart(2,'0')).join('');
    if(hash!=='fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1') throw new Error('The local hand model checksum does not match. Restore the bundled model.');
    const files=await FilesetResolver.forVisionTasks(wasmURL.href,false);
    const make=delegate=>HandLandmarker.createFromOptions(files,{runningMode:'VIDEO',numHands:1,
      minHandDetectionConfidence:vision.detection,minHandPresenceConfidence:vision.presence,minTrackingConfidence:vision.tracking,
      canvas:this.makeCanvas(1,1),baseOptions:{modelAssetBuffer:bytes,delegate}});
    this.delegate='CPU';
    if(gpu) {
      try { this.task=await make('GPU'); this.delegate='GPU'; } catch { this.task=await make('CPU'); }
    } else this.task=await make('CPU');
    this.canvas=this.makeCanvas(640,480); this.ctx=this.canvas.getContext('2d',{willReadFrequently:true});
    this.sample=this.makeCanvas(32,24); this.sampleCtx=this.sample.getContext('2d',{willReadFrequently:true});
    this.last=-1;
    return this.delegate;
  }
  observe(bitmap,timestamp) {
    const start=performance.now(), w=bitmap.width,h=bitmap.height;
    try {
      if(this.canvas.width!==w || this.canvas.height!==h) { this.canvas.width=w;this.canvas.height=h; }
      this.ctx.setTransform(-1,0,0,1,w,0);this.ctx.drawImage(bitmap,0,0,w,h);this.ctx.setTransform(1,0,0,1,0,0);
    } finally { bitmap.close?.(); }
    const t=Math.max(this.last+1,timestamp);this.last=t;
    const result=this.task.detectForVideo(this.canvas,t), point=p=>[p.x,p.y,p.z], category=result.handedness?.[0]?.[0];
    this.sampleCtx.drawImage(this.canvas,0,0,32,24);
    const data=this.sampleCtx.getImageData(0,0,32,24).data;
    let sum=0,n=0,low=0,high=0;
    for(let i=0;i<data.length;i+=64) {const v=(data[i]+data[i+1]+data[i+2])/3;sum+=v;n++;if(v<35)low++;if(v>220)high++;}
    return {type:'result',timestamp,width:w,height:h,points:result.landmarks?.[0]?.map(point)??null,
      world:result.worldLandmarks?.[0]?.map(point)??null,handedness:category?.categoryName??null,confidence:category?.score??0,
      inferenceMs:performance.now()-start,lighting:sum/n<45?'dark':low/n>.18&&high/n>.18?'backlit':'ok'};
  }
  close() { this.task?.close(); this.task=null; }
}
