const median=a=>{const b=[...a].sort((x,y)=>x-y); return (b[Math.floor((b.length-1)/2)]+b[Math.ceil((b.length-1)/2)])/2;};
export class Calibration {
  prompts=['Rest hand in the box','Hold an open palm','Pinch thumb and index','Swipe right from center','Swipe left from center'];
  constructor() { this.step=0; this.since=null; this.samples=[]; this.results=[]; this.done=false; this.message=''; }
  get prompt() { return this.done?'Calibration complete':`${this.step+1}/5 ${this.prompts[this.step]}`; }
  update(f,now,z) {
    if(this.done) return;
    const inside=f&&f.x>=z.left&&f.x<=z.right&&f.y>=z.top&&f.y<=z.bottom;
    if(!inside || (this.step===1&&!f.open) || (this.step===2&&f.pinch>=.65)) { this.since=null; this.samples=[]; return; }
    if(this.since===null) this.since=now;
    this.samples.push({...f,time:now});
    if(now-this.since<1000) return;
    let speed=null;
    if(this.step===3 || this.step===4) {
      const xs=this.samples.map(s=>s.x), travel=this.step===3?Math.max(...xs)-xs[0]:xs[0]-Math.min(...xs);
      speed=0;
      for(let i=1;i<this.samples.length;i++) speed=Math.max(speed,Math.abs(this.samples[i].x-this.samples[i-1].x)*f.aspect/f.palm/Math.max((this.samples[i].time-this.samples[i-1].time)/1000,.001));
      if(travel*f.aspect<.85*f.palm || speed<1.5) { this.message='Repeat the swipe from center'; this.since=null; this.samples=[]; return; }
    }
    this.results.push({palm:median(this.samples.map(s=>s.palm)),pinch:median(this.samples.map(s=>s.pinch)),wave_speed:speed});
    this.step++; this.since=null; this.samples=[]; this.message='';
    if(this.step===5) {
      const pinch=this.results[2].pinch, engage=Math.max(.12,Math.min(.45,pinch+.08));
      this.values={resting_palm:this.results[0].palm,open_ratio:this.results[1].pinch,pinch_baseline:pinch,
        wave_speed_right:this.results[3].wave_speed,wave_speed_left:this.results[4].wave_speed,
        pinch_engage:engage,pinch_release:Math.min(.65,Math.max(engage+.05,engage*1.35))};
      this.done=true;
    }
  }
}
