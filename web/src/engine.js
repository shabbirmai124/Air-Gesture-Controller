// Deterministic processing. Coordinates are mirrored image coordinates; times are milliseconds.
const distance = (a, b) => Math.hypot(a[0]-b[0], a[1]-b[1]);
const clamp = n => Math.max(0, Math.min(1, n));
const alpha = (cutoff, dt) => 1 / (1 + 1/(2*Math.PI*cutoff*dt));

export class OneEuro {
  constructor({min_cutoff=1, beta=.007, d_cutoff=1}={}) {
    this.min = min_cutoff; this.beta = beta; this.d = d_cutoff; this.reset();
  }
  reset() { this.time = null; this.raw = this.value = this.derivative = 0; }
  update(value, time) {
    if (this.time === null || time <= this.time || time-this.time > 500) {
      this.time=time; this.raw=this.value=value; this.derivative=0; return value;
    }
    const dt=(time-this.time)/1000, a=alpha(this.d,dt);
    this.derivative += a*((value-this.raw)/dt-this.derivative);
    this.value += alpha(this.min+this.beta*Math.abs(this.derivative),dt)*(value-this.value);
    this.raw=value; this.time=time; return this.value;
  }
}

function angle(a,b,c) {
  const u=[a[0]-b[0],a[1]-b[1]], v=[c[0]-b[0],c[1]-b[1]];
  const n=Math.hypot(...u)*Math.hypot(...v);
  return n<1e-8 ? 0 : Math.acos(Math.max(-1,Math.min(1,(u[0]*v[0]+u[1]*v[1])/n)));
}
export function features(points, width, height) {
  const aspect=width/Math.max(1,height), p=points.map(v=>[v[0]*aspect,v[1]]);
  const palm=distance(p[0],p[9]);
  if (palm<.015) return null;
  const extended=[[5,6,8],[9,10,12],[13,14,16],[17,18,20]].map(([m,j,t])=>
    angle(p[m],p[j],p[t])>2.35 && distance(p[t],p[0])>1.08*distance(p[j],p[0]));
  const thumb=distance(p[4],p[5])/palm>.45;
  const pinch=distance(p[4],p[8])/palm;
  return {palm, pinch, extended, fingers:[thumb,...extended], aspect,
    open:extended.every(Boolean)&&thumb&&pinch>.5, fist:!extended.some(Boolean),
    point:extended[0]&&!extended.slice(1).some(Boolean),
    two:extended[0]&&extended[1]&&!extended.slice(2).some(Boolean),
    x:points[9][0],y:points[9][1],tip_x:points[8][0],tip_y:points[8][1]};
}

class Hold {
  constructor(duration) { this.duration=duration; this.reset(); }
  reset() { this.since=null; this.fired=false; }
  update(condition, now) {
    if (!condition) { this.reset(); return false; }
    if (this.since===null) this.since=now;
    if (!this.fired && now-this.since>=this.duration) { this.fired=true; return true; }
    return false;
  }
  get phase() { return this.fired?'Triggered':this.since!==null?'Armed':'Idle'; }
}

class PoseStability {
  constructor() { this.reset(); }
  reset() { this.samples=[]; }
  update(t,x,y,palm) {
    const last=this.samples.at(-1);
    if(last && (t<=last.t || t-last.t>500)) this.reset();
    this.samples.push({t,x,y});
    while(this.samples.length>2 && t-this.samples[1].t>=220) this.samples.shift();
    if(this.samples.length<3 || t-this.samples[0].t<120) return false;
    const n=this.samples.length, mean=k=>this.samples.reduce((s,p)=>s+p[k],0)/n;
    const mt=mean('t'), mx=mean('x'), my=mean('y');
    let variance=0,vx=0,vy=0,spread=0;
    for(const p of this.samples) {
      const dt=p.t-mt;
      variance+=dt*dt; vx+=dt*(p.x-mx); vy+=dt*(p.y-my);
      spread=Math.max(spread,Math.hypot(p.x-mx,p.y-my));
    }
    return variance>0 && Math.hypot(vx,vy)/variance*1000/palm<.65 && spread/palm<.30;
  }
}

class Swipe {
  constructor(g,z) { this.g=g; this.z=z; this.reset(); }
  reset() { this.samples=[]; this.lock=0; this.needsCenter=false; this.settled=null; }
  update(f,now,eligible) {
    if (!eligible) { this.samples=[]; this.settled=null; return null; }
    const x=f.x*f.aspect,y=f.y,p=f.palm;
    if (this.needsCenter) {
      const prev=this.samples.at(-1);
      const speed=prev?Math.hypot(x-prev.x,y-prev.y)/p/Math.max((now-prev.t)/1000,.001):999;
      const center=(this.z.left+this.z.right)/2;
      if (now>=this.lock && Math.abs(f.x-center)<=(this.z.right-this.z.left)*.2 && speed<.65) {
        if (this.settled===null) this.settled=now;
        if (now-this.settled>=120) { this.needsCenter=false; this.samples=[]; }
      } else this.settled=null;
      this.samples.push({t:now,x,y,p}); this.samples=this.samples.slice(-2); return null;
    }
    this.samples.push({t:now,x,y,p});
    while (this.samples.length && now-this.samples[0].t>this.g.swipe_window_ms) this.samples.shift();
    if (this.samples.length<3) return null;
    const first=this.samples[0];
    if (now-first.t<100 || Math.abs(first.x/f.aspect-(this.z.left+this.z.right)/2)>(this.z.right-this.z.left)*.25) return null;
    let peak=0;
    for (let i=1;i<this.samples.length;i++) {
      const a=this.samples[i-1],b=this.samples[i];
      peak=Math.max(peak,Math.hypot(b.x-a.x,b.y-a.y)/b.p/Math.max((b.t-a.t)/1000,.001));
    }
    if (peak<this.g.swipe_speed) return null;
    const dx=x-first.x,dy=y-first.y,d=this.g.swipe_dominance;
    let dir=null;
    if (Math.abs(dx)/p>=this.g.swipe_distance && Math.abs(dx)>=d*Math.abs(dy)) dir=dx>0?'right':'left';
    else if (f.two && -dy/p>=this.g.swipe_distance && -dy>=d*Math.abs(dx)) dir='up';
    if (dir) { this.lock=now+this.g.swipe_lock_ms; this.needsCenter=true; this.samples=[]; }
    return dir;
  }
}

export class GestureEngine {
  constructor(settings,profile='music',calibration=null) {
    this.settings=settings; this.z=settings.zone; this.profile=profile; this.paused=false;
    this.g={...settings.gestures};
    if (calibration && calibration.pinch_engage>=.05 && calibration.pinch_release>calibration.pinch_engage && calibration.pinch_release<=1)
      Object.assign(this.g,{pinch_engage:calibration.pinch_engage,pinch_release:calibration.pinch_release});
    this.missing=0; this.reset();
  }
  reset() {
    const filter={...this.settings.filter,...this.settings.profiles[this.profile].landmark_filter};
    this.axes=Array.from({length:21},()=>Array.from({length:3},()=>new OneEuro(filter)));
    this.pinchFilter=new OneEuro({min_cutoff:3,beta:.1,d_cutoff:1});
    this.wake=new Hold(this.g.wake_hold_ms); this.fist=new Hold(this.g.fist_hold_ms);
    this.clutch=new Hold(this.g.wake_hold_ms); this.swipe=new Swipe(this.g,this.z);
    this.awake=false; this.latched=false; this.pinch=false; this.pinchSince=null;
    this.volume=false; this.jump=false; this.lastAxis=null; this.lastAxisTime=-Infinity;
    this.axisKind=null; this.poseStability=new PoseStability(); this.openReleasedSince=null;
    this.previousFeature=null; this.velocityFilters=[0,1].map(()=>new OneEuro()); this.velocityHistory=[]; this.vector=null;
    this.axisFilters=[0,1].map(()=>new OneEuro({min_cutoff:this.settings.profiles[this.profile].pointer_cutoff}));
    this.cooldown=0; this.activity=null; this.lastPosition=null; this.phase='Idle'; this.features=null;
  }
  release() {
    const e=[];
    if(this.jump) e.push({type:'jump_up'});
    if(this.volume) e.push({type:'volume_end'});
    if(this.lastAxis!==null && this.profile==='game') e.push({type:'steer_end'});
    if(this.lastAxis!==null && this.profile==='slides') e.push({type:'pointer_off'});
    this.jump=this.volume=false; this.lastAxis=null; this.axisKind=null; return e;
  }
  pause(value=true) { const e=this.release(); this.reset(); this.paused=value; return e; }
  setProfile(profile,calibration=null) {
    if (!this.settings.profiles[profile]) throw new Error('Unknown profile');
    const e=this.release(); this.profile=profile; this.g={...this.settings.gestures};
    if(calibration && calibration.pinch_engage>=.05 && calibration.pinch_release>calibration.pinch_engage && calibration.pinch_release<=1)
      Object.assign(this.g,{pinch_engage:calibration.pinch_engage,pinch_release:calibration.pinch_release});
    this.reset(); return e;
  }
  axis(value,now,type) {
    value=Array.isArray(value)?value.map((v,i)=>this.axisFilters[i].update(v,now)):this.axisFilters[0].update(value,now);
    if(this.lastAxis!==null) {
      const delta=Array.isArray(value)?Math.max(...value.map((v,i)=>Math.abs(v-this.lastAxis[i]))):Math.abs(value-this.lastAxis);
      if(delta<this.g.axis_deadband) return [];
    }
    if(now-this.lastAxisTime<this.g.axis_interval_ms) return [];
    const phase=this.axisKind===type?'update':'start';
    this.lastAxis=value; this.lastAxisTime=now; this.axisKind=type; return [{type,value,phase}];
  }
  update(points,now,width=640,height=480,confidence=1) {
    const events=this.step(points,now,width,height);
    const names={play_pause:'pinch_tap',next:'wave_right',previous:'wave_left',mute:'fist_hold',volume:'pinch_slide',volume_end:'pinch_slide',pointer:'index_point',pointer_off:'index_point',steer:'steer',jump_down:'pinch',jump_up:'pinch',boost:'up_flick'};
    return events.map(e=>({...e,timestamp_ms:now,profile:this.profile,gesture:names[e.type]||e.type,
      phase:e.phase||(['jump_up','pointer_off','volume_end','steer_end'].includes(e.type)?'end':'start'),confidence}));
  }
  step(points,now,width,height) {
    const invalid=!points || points.length!==21 || points.some(p=>p.length<3 || p.slice(0,3).some(v=>!Number.isFinite(v))) ||
      Math.hypot((points?.[0]?.[0]-points?.[9]?.[0])*width/Math.max(1,height),points?.[0]?.[1]-points?.[9]?.[1])<.015;
    if(invalid) {
      this.missing++; const e=this.release(); this.pinch=false; this.pinchSince=null; this.volume=false;
      this.fist.reset(); this.wake.reset(); this.clutch.reset(); this.swipe.reset(); this.poseStability.reset(); this.features=null; this.phase='Idle';
      this.pinchFilter.reset();
      this.previousFeature=null; this.velocityFilters.forEach(f=>f.reset()); this.velocityHistory=[]; this.vector=null;
      if(this.missing===this.g.dropout_frames) this.reset();
      return e;
    }
    this.missing=0;
    const p=points.map((v,i)=>v.slice(0,3).map((n,j)=>this.axes[i][j].update(n,now)));
    const f=features(p,width,height),raw=features(points,width,height); this.features=f;
    if(f&&raw) f.pinch=this.pinchFilter.update(raw.pinch,now);
    if(!f) return this.step(null,now,width,height);
    const z=this.z, inside=f.x>=z.left && f.x<=z.right && f.y>=z.top && f.y<=z.bottom;
    let vx=0,vy=0;
    if(this.previousFeature && now>this.previousFeature.t) {
      const p=this.previousFeature,dt=(now-p.t)/1000;
      vx=this.velocityFilters[0].update((f.x-p.x)*f.aspect/f.palm/dt,now);
      vy=this.velocityFilters[1].update((f.y-p.y)/f.palm/dt,now);
    }
    this.previousFeature={t:now,x:f.x,y:f.y};
    this.vector={timestamp_ms:now,palm:f.palm,inside_zone:inside,pinch:f.pinch,fingers:f.fingers,velocity_x:vx,velocity_y:vy,dropout_reset:false};
    this.velocityHistory.push([vx,vy]); if(this.velocityHistory.length>90)this.velocityHistory.shift();
    if(!inside || this.paused) {
      const e=this.release(); this.awake=false; this.pinch=false; this.volume=false; this.pinchSince=null;
      this.wake.reset(); this.fist.reset(); this.clutch.reset(); this.swipe.reset(); this.poseStability.reset(); this.phase='Idle'; return e;
    }
    if(f.open) this.openReleasedSince=null;
    else if(this.openReleasedSince===null) this.openReleasedSince=now;
    else if(now-this.openReleasedSince>=150) this.latched=false;
    const steady=this.poseStability.update(now,f.x*f.aspect,f.y,f.palm);
    if(!this.awake) {
      if(!this.latched && this.wake.update(f.open&&steady,now)) {
        this.awake=true; this.latched=true; this.activity=now; this.wake.reset();
      }
      this.phase=this.wake.phase; return [];
    }
    const pos=[f.x*f.aspect,f.y];
    if(this.lastPosition && distance(pos,this.lastPosition)/f.palm>.12) this.activity=now;
    this.lastPosition=pos;
    if(this.activity!==null && now-this.activity>this.g.sleep_ms) {
      const e=this.release(); this.reset(); this.latched=true; return e;
    }
    const e=[];
    if(this.profile==='slides' && !this.latched && this.clutch.update(f.open&&steady,now)) {
      e.push(...this.release()); this.awake=false; this.latched=true; this.clutch.reset(); this.phase='Cooldown'; return e;
    }
    const was=this.pinch;
    this.pinch=was?f.pinch<this.g.pinch_release&&!f.fist:f.pinch<=this.g.pinch_engage&&!f.fist&&!raw.fist;
    if(this.pinch && !was) {
      this.pinchSince=now; this.volume=false; this.swipe.reset();
      if(this.profile==='game') { this.jump=true; e.push({type:'jump_down'}); }
    }
    if(this.pinch && this.pinchSince!==null) {
      const held=now-this.pinchSince; this.phase=held<this.g.pinch_hold_ms?'Armed':'Triggered';
      if(this.profile==='music' && held>=this.g.volume_hold_ms) {
        this.volume=true; e.push(...this.axis(clamp((z.bottom-f.y)/(z.bottom-z.top)),now,'volume'));
      }
    } else if(was) {
      const held=now-(this.pinchSince??now);
      if(this.profile==='music' && !this.volume && !f.fist && held>=this.g.pinch_hold_ms && now>=this.cooldown) {
        e.push({type:'play_pause'}); this.cooldown=now+this.g.toggle_cooldown_ms;
      }
      if(this.jump) { e.push({type:'jump_up'}); this.jump=false; }
      if(this.volume) e.push({type:'volume_end'});
      this.pinchSince=null; this.volume=false; this.lastAxis=null; this.axisKind=null; this.phase='Idle';
    }
    if(this.profile==='music' && this.fist.update(f.fist&&!this.pinch,now) && now>=this.cooldown) {
      e.push({type:'mute'}); this.cooldown=now+this.g.toggle_cooldown_ms;
    }
    if(!this.pinch) {
      const dir=this.swipe.update(f,now,(f.open&&['music','slides'].includes(this.profile))||(f.two&&this.profile==='game'));
      if(dir) {
        if(['left','right'].includes(dir) && ['music','slides'].includes(this.profile)) e.push({type:dir==='right'?'next':'previous'});
        else if(dir==='up' && this.profile==='game') e.push({type:'boost'});
        this.cooldown=now+this.g.swipe_lock_ms;
      }
      if(this.profile==='slides' && f.point) {
        e.push(...this.axis([clamp((f.tip_x-z.left)/(z.right-z.left)),clamp((f.tip_y-z.top)/(z.bottom-z.top))],now,'pointer'));
      } else if(this.profile==='slides' && this.lastAxis!==null) { e.push({type:'pointer_off'}); this.lastAxis=null; this.axisKind=null; this.axisFilters.forEach(f=>f.reset()); }
      if(this.profile==='game') {
        let v=Math.max(-1,Math.min(1,2*(f.x-z.left)/(z.right-z.left)-1)); if(Math.abs(v)<.08) v=0;
        e.push(...this.axis(v,now,'steer'));
      }
      this.phase=now<this.cooldown?'Cooldown':this.profile==='music'?this.fist.phase:'Idle';
    }
    if(e.length) this.activity=now;
    return e;
  }
}
