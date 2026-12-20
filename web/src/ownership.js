export class HandOwnership {
  constructor(zone,resetFrames=5,lockMs=1500) { this.zone=zone; this.resetFrames=resetFrames; this.lockMs=lockMs; this.last=null; this.missing=0; }
  select(points,t,w,h) {
    const a=w/Math.max(1,h),z=this.zone;
    let valid=points?.length===21, x,y,palm;
    if(valid) {
      [x,y]=points[9]; palm=Math.hypot((points[0][0]-x)*a,points[0][1]-y);
      valid=palm>=.015&&x>=z.left&&x<=z.right&&y>=z.top&&y<=z.bottom;
      if(valid&&this.last) {
        const o=this.last,travel=Math.hypot((x-o.x)*a,y-o.y),allowed=Math.max(o.p*.9,o.p*7*Math.min(.1,Math.max(0,t-o.t)/1000));
        valid=travel<=allowed&&palm/o.p>=.55&&palm/o.p<=1.8;
      }
    }
    if(!valid){if(++this.missing>=this.resetFrames&&(!this.last||!points||t-this.last.t>=this.lockMs))this.last=null;return null;}
    this.missing=0;this.last={t,x,y,p:palm};return points;
  }
}
