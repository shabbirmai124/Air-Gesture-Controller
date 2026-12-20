const settings=__APP_SETTINGS__;
import { GestureEngine } from './engine.js';
import { Calibration } from './calibration.js';
import { Targets } from './targets.js';
import { HandOwnership } from './ownership.js';
import { MainThreadVision } from './vision-client.js';

const $=id=>document.getElementById(id), video=$('video'), hud=$('hud'), ctx=hud.getContext('2d');
const links=[[0,1],[1,2],[2,3],[3,4],[0,5],[5,6],[6,7],[7,8],[5,9],[9,10],[10,11],[11,12],[9,13],[13,14],[14,15],[15,16],[13,17],[0,17],[17,18],[18,19],[19,20]];
const guides={music:'Pinch and release to play or pause. Hold a pinch and move vertically for volume. Swipe to change track. Hold a fist to mute.',
  slides:'Swipe an open palm to change slides. Point with your index finger for the pointer. Hold an open palm to pause.',
  game:'Move your palm left or right to steer. Pinch to jump and flick two fingers upward to boost.'};
let saved={}; try { saved=JSON.parse(localStorage.getItem('air-gesture-calibration')||'{}')||{}; } catch {}
let profile='music', engine=new GestureEngine(settings,profile,saved[profile]), targets=new Targets();
let owner=new HandOwnership(settings.zone,settings.gestures.dropout_frames,settings.gestures.ownership_lock_ms);
let stream=null,worker=null,ready=false,running=false,busy=false,session=0,lastStamp=-1,lastVideo=-1,calibration=null,firstCalibration=false,audioContext=null;
let frames=[],lastResult=0,watchdog=null,reconnect=null,frameHandle=null;
let mainThreadFallback=false;
const notice=t=>{$('notice').textContent=t;};
function createVision() {
  if(typeof Worker!=='undefined' && typeof OffscreenCanvas!=='undefined') {
    try { return new Worker(new URL(__VISION_WORKER__,location.href)); } catch {}
  }
  return new MainThreadVision(location.href);
}
function state() {
  const name=engine.paused?'Paused':engine.awake?'Active':engine.phase==='Armed'?'Arming':'Sleeping';
  $('state').textContent=name; $('state').className='badge '+({Paused:'paused',Active:'active',Arming:'arming',Sleeping:'sleeping'}[name]);
  $('pause').textContent=engine.paused?'Resume':'Pause';
}
function dispatch(events) {
  const allowed={music:['play_pause','next','previous','mute','volume'],slides:['next','previous','pointer'],game:['steer','jump_down','boost']};
  for(let e of events) {
    if(!['jump_up','pointer_off','volume_end','steer_end'].includes(e.type)) {
      const bindings=settings.profiles[profile].bindings||{};
      const type=Object.hasOwn(bindings,e.type)?bindings[e.type]:e.type;
      if(!allowed[profile].includes(type)) continue;
      e={...e,type};
    }
    targets.dispatch(e,profile);
    if($('sounds').checked && e.phase==='start' && !['volume','steer','pointer'].includes(e.type)) cue();
    if(['volume','steer','pointer','volume_end','pointer_off','jump_up','steer_end'].includes(e.type)) continue;
    const list=$('events'); if(list.firstElementChild?.textContent==='No gestures yet.') list.replaceChildren();
    const li=document.createElement('li'); li.textContent=`${new Date().toLocaleTimeString()} · ${e.gesture||e.type} · ${e.phase||'start'}`;
    list.prepend(li); while(list.children.length>6) list.lastChild.remove();
  }
}
function cue() {
  try {
    audioContext??=new AudioContext(); if(audioContext.state==='suspended') audioContext.resume().catch(()=>{});
    const oscillator=audioContext.createOscillator(), gain=audioContext.createGain(), t=audioContext.currentTime;
    oscillator.frequency.value=640; gain.gain.setValueAtTime(.025,t); gain.gain.exponentialRampToValueAtTime(.001,t+.07);
    oscillator.connect(gain);gain.connect(audioContext.destination);oscillator.start(t);oscillator.stop(t+.07);
  } catch {}
}
function choose(p) {
  dispatch(engine.setProfile(p,saved[p])); targets.release(); profile=p;
  document.querySelectorAll('[data-profile]').forEach(b=>b.classList.toggle('selected',b.dataset.profile===p));
  for(const name of ['music','slides','game']) $(`${name}-target`).hidden=name!==p;
  $('target-title').textContent={music:'Music player',slides:'Practice slides',game:'Steering game'}[p];
  $('guide').textContent=guides[p]; state();
  if(running && ready && !saved[p]) startCal(true);
}
document.querySelectorAll('[data-profile]').forEach(b=>b.onclick=()=>choose(b.dataset.profile));
function pause(value=true) { dispatch(engine.pause(value)); targets.release(); state(); }
function stop() {
  session++; running=false; ready=false; busy=false; clearTimeout(watchdog); clearTimeout(reconnect);
  owner=new HandOwnership(settings.zone,settings.gestures.dropout_frames,settings.gestures.ownership_lock_ms);
  if(frameHandle!==null && video.cancelVideoFrameCallback) video.cancelVideoFrameCallback(frameHandle);
  frameHandle=null;
  if(stream) stream.getTracks().forEach(t=>t.stop()); stream=null; video.srcObject=null;
  worker?.terminate(); worker=null; calibration=null; if($('wizard').open) $('wizard').close();
  pause(false); hud.width=1; hud.height=1; $('placeholder').hidden=false;
  $('start').disabled=false; $('stop').disabled=$('pause').disabled=$('calibrate').disabled=true;
  $('resolution').disabled=false; $('fps').textContent=$('latency').textContent=$('ratio').textContent='—';
  $('meter-fill').style.width='0%'; $('delegate').textContent='Vision idle';
}
async function openCamera(id) {
  const res=Number($('resolution').value);
  const width=res===720?1280:640, rate=profile==='game'?60:30;
  const media=await navigator.mediaDevices.getUserMedia({audio:false,video:{facingMode:'user',width:{ideal:width,max:width},height:{ideal:res,max:res},frameRate:{ideal:rate,max:rate}}});
  if(id!==session) { media.getTracks().forEach(t=>t.stop()); return; }
  stream=media; video.srcObject=media; await video.play();
  if(video.videoWidth&&video.videoHeight) $('viewport').style.aspectRatio=`${video.videoWidth}/${video.videoHeight}`;
  media.getVideoTracks()[0].onended=()=>{
    if(id!==session) return;
    pause(true); notice('Camera disconnected. Reconnecting…');
    stream?.getTracks().forEach(t=>t.stop()); stream=null; busy=false;
    reconnect=setTimeout(()=>recover(id),1500);
  };
}
async function recover(id) {
  if(id!==session) return;
  try { await openCamera(id); if(id!==session) return; pause(false); lastVideo=-1; schedule(id); notice('Camera restored. Hold an open palm to wake.'); }
  catch(err) { if(id!==session) return; notice(`Camera unavailable: ${err.message}`); reconnect=setTimeout(()=>recover(id),2000); }
}
async function start() {
  if(running) return;
  if(!navigator.mediaDevices?.getUserMedia) { notice('Camera requires localhost or HTTPS.'); return; }
  const id=++session; running=true; $('start').disabled=true; $('stop').disabled=false; $('resolution').disabled=true;
  mainThreadFallback=false;
  notice('Requesting camera access and loading the local model…');
  try {
    await openCamera(id); if(id!==session) return;
    worker=createVision();
    worker.onmessage=({data})=>{
      if(id!==session) return;
      if(data.type==='ready') {
        ready=true; $('delegate').textContent=`${data.delegate} delegate`; $('placeholder').hidden=true;
        $('pause').disabled=$('calibrate').disabled=false; notice('Hold an open palm in the lower box for one second to wake.');
        if(!saved[profile]) startCal(true); schedule(id);
      } else if(data.type==='result') {
        clearTimeout(watchdog); busy=false; lastResult=performance.now();
        const now=performance.now(); frames.push(now); while(frames.length>60) frames.shift();
        const fps=frames.length>1?(frames.length-1)*1000/(frames.at(-1)-frames[0]):0;
        $('fps').textContent=fps.toFixed(1); $('latency').textContent=Math.round(now-data.timestamp);
        if(data.lighting!=='ok') notice(data.lighting==='dark'?'Lighting is dark. Add front lighting for reliable tracking.':'Strong light contrast detected. Avoid backlighting your hand.');
        else if(!calibration) notice(engine.paused?'Paused. Resume when ready.':engine.awake?'Control active.':'Hold an open palm in the lower box to wake.');
        const points=owner.select(data.points,data.timestamp,data.width,data.height);
        const events=engine.update(points,data.timestamp,data.width,data.height,data.confidence);
        dispatch(events);
        if(calibration) {
          calibration.update(engine.features,data.timestamp,settings.zone);
          $('wizard-prompt').textContent=calibration.prompt; $('wizard-message').textContent=calibration.message;
          if(calibration.done) {
            saved[profile]=calibration.values; try { localStorage.setItem('air-gesture-calibration',JSON.stringify(saved)); } catch {}
            dispatch(engine.setProfile(profile,saved[profile])); calibration=null; $('wizard').close(); pause(false);
          }
        }
        draw(points,data.width,data.height,data.timestamp); state();
      } else if(data.type==='retry') { busy=false; clearTimeout(watchdog); $('delegate').textContent='CPU delegate'; }
      else if(data.type==='error') {
        if(!ready && fallback()) return;
        notice(`Vision error: ${data.message}`); stop();
      }
    };
    function fallback() {
      if(mainThreadFallback || worker instanceof MainThreadVision) return false;
      mainThreadFallback=true;
      const previous=worker, handler=previous.onmessage;
      previous.terminate(); worker=new MainThreadVision(location.href);
      worker.onmessage=handler;
      worker.postMessage({type:'init',vision:settings.vision});
      notice('Loading vision on the main thread.');
      return true;
    }
    worker.onerror=()=>{if(fallback()) return; notice('Vision worker failed. Check the local model and WebAssembly files.');stop();};
    worker.postMessage({type:'init',vision:settings.vision});
    watchdog=setTimeout(()=>{if(!ready && id===session){notice('Model loading timed out. Try starting again.');stop();}},30000);
    const prior=worker.onmessage; worker.onmessage=e=>{if(e.data.type==='ready') clearTimeout(watchdog); prior(e);};
  } catch(err) { if(id===session){notice(`Camera could not start: ${err.message}`);stop();} }
}
async function checkVision() {
  if(running) { notice('Stop the camera before checking the model.'); return; }
  const button=$('vision-test'); button.disabled=true;
  notice('Checking the local model without using the camera…');
  const testWorker=createVision();
  let timer;
  const finish=message=>{clearTimeout(timer);testWorker.terminate();button.disabled=false;notice(message);};
  timer=setTimeout(()=>finish('Local vision check timed out.'),30000);
  testWorker.onerror=()=>finish('Local vision worker could not start.');
  testWorker.onmessage=async ({data})=>{
    if(data.type==='ready') {
      const blank=new OffscreenCanvas(640,480); blank.getContext('2d').fillRect(0,0,640,480);
      const bitmap=await createImageBitmap(blank); testWorker.postMessage({type:'frame',bitmap,timestamp:1},[bitmap]);
    } else if(data.type==='result') finish(`Local vision model is ready (${data.inferenceMs.toFixed(0)} ms on a test frame).`);
    else if(data.type==='error') finish(`Local vision check failed: ${data.message}`);
    else if(data.type==='retry') {
      const blank=new OffscreenCanvas(640,480); blank.getContext('2d').fillRect(0,0,640,480);
      const bitmap=await createImageBitmap(blank); testWorker.postMessage({type:'frame',bitmap,timestamp:2},[bitmap]);
    }
  };
  testWorker.postMessage({type:'init',vision:settings.vision});
}
$('vision-test').onclick=checkVision;
function schedule(id) {
  if(!running || id!==session) return;
  const onFrame=async()=>{
    if(!running || id!==session) return;
    if(video.requestVideoFrameCallback) frameHandle=video.requestVideoFrameCallback(onFrame); else requestAnimationFrame(onFrame);
    if(!ready || busy || !stream || document.hidden || video.readyState<2 || video.currentTime===lastVideo) return;
    lastVideo=video.currentTime; busy=true;
    try {
      const bitmap=await createImageBitmap(video);
      if(id!==session || !worker){bitmap.close();busy=false;return;}
      const timestamp=Math.max(lastStamp+1,Math.floor(performance.now())); lastStamp=timestamp;
      worker.postMessage({type:'frame',bitmap,timestamp},[bitmap]);
      clearTimeout(watchdog); watchdog=setTimeout(()=>{if(id===session){pause(true);notice('Vision stalled. Stop and restart the camera.');stop();}},5000);
    } catch(err) { busy=false; notice(`Frame unavailable: ${err.message}`); }
  };
  if(video.requestVideoFrameCallback) frameHandle=video.requestVideoFrameCallback(onFrame); else requestAnimationFrame(onFrame);
}
function draw(points,w,h,now) {
  if(hud.width!==w || hud.height!==h) {hud.width=w;hud.height=h;}
  ctx.clearRect(0,0,w,h); const z=settings.zone;
  ctx.strokeStyle=engine.awake?'#8ee2a2':engine.phase==='Armed'?'#f2bd67':'#a2aca4'; ctx.lineWidth=2;
  ctx.strokeRect(w*z.left,h*z.top,w*(z.right-z.left),h*(z.bottom-z.top));
  if(points) {
    ctx.strokeStyle='#c5f377';ctx.fillStyle='#eef4e9';ctx.lineWidth=2;
    for(const [a,b] of links){ctx.beginPath();ctx.moveTo(points[a][0]*w,points[a][1]*h);ctx.lineTo(points[b][0]*w,points[b][1]*h);ctx.stroke();}
    for(const p of points){ctx.beginPath();ctx.arc(p[0]*w,p[1]*h,3,0,2*Math.PI);ctx.fill();}
    const hold=!engine.awake?engine.wake:engine.profile==='slides'?engine.clutch:engine.fist;
    if(hold.since!==null) {
      const progress=Math.min(1,(now-hold.since)/hold.duration);
      ctx.strokeStyle='#f2bd67';ctx.lineWidth=4;ctx.beginPath();ctx.arc(points[9][0]*w,points[9][1]*h,22,-Math.PI/2,-Math.PI/2+2*Math.PI*progress);ctx.stroke();
    }
  }
  if(engine.velocityHistory.length>1 && w>=420) {
    const gw=155,gh=48,left=w-gw-12,top=h-gh-12;
    ctx.fillStyle='#1b231e';ctx.fillRect(left,top,gw,gh);
    ctx.strokeStyle='#4c5a50';ctx.beginPath();ctx.moveTo(left,top+gh/2);ctx.lineTo(left+gw,top+gh/2);ctx.stroke();
    for(const [axis,color] of [[0,'#8ee2a2'],[1,'#f2bd67']]) {
      ctx.strokeStyle=color;ctx.beginPath();
      engine.velocityHistory.forEach((v,i)=>{const x=left+2+i*(gw-4)/89,y=top+gh/2-Math.max(-6,Math.min(6,v[axis]))*(gh-8)/12;i?ctx.lineTo(x,y):ctx.moveTo(x,y);});ctx.stroke();
    }
    ctx.fillStyle='#eef4e9';ctx.font='10px system-ui';ctx.fillText('Velocity X/Y',left+3,top+11);
  }
  const ratio=engine.features?.pinch;
  $('ratio').textContent=ratio===undefined?'—':ratio.toFixed(2);
  $('meter-fill').style.width=`${Math.min(1,ratio||0)*100}%`;
}
for(const [id,v] of [['engage-mark',engine.g.pinch_engage],['release-mark',engine.g.pinch_release]]) $(id).style.left=`${v*100}%`;
$('start').onclick=start; $('stop').onclick=()=>{stop();notice('Camera stopped.');};
$('pause').onclick=()=>{pause(!engine.paused);notice(engine.paused?'Paused.':'Hold an open palm to wake.');};
$('calibrate').onclick=()=>startCal(false);
function startCal(first) {
  pause(true);calibration=new Calibration();firstCalibration=first;
  $('wizard-prompt').textContent=calibration.prompt;$('wizard-message').textContent='Keep your hand in the box. Each step takes about one second.';
  if(!$('wizard').open) $('wizard').showModal();
}
function cancelCal(){
  if(firstCalibration) {saved[profile]={skipped:true};try{localStorage.setItem('air-gesture-calibration',JSON.stringify(saved));}catch{}}
  calibration=null;firstCalibration=false;if($('wizard').open)$('wizard').close();pause(false);
}
$('cancel-cal').onclick=cancelCal; $('wizard').addEventListener('cancel',e=>{e.preventDefault();cancelCal();});
document.addEventListener('keydown',e=>{if(e.key==='Escape' && running && !$('wizard').open){pause(true);notice('Emergency pause.');}});
document.addEventListener('visibilitychange',()=>{if(document.hidden&&running){pause(true);notice('Paused while this tab is hidden. Resume when ready.');}});
window.addEventListener('pagehide',()=>{stop();targets.close();});
let prev=performance.now(); function animate(t){if(profile==='game'&&!document.hidden) targets.animate(Math.min(.05,(t-prev)/1000));prev=t;requestAnimationFrame(animate);} requestAnimationFrame(animate);
if('serviceWorker' in navigator && location.protocol!=='file:') navigator.serviceWorker.register('./sw.js').catch(()=>{});
choose('music');
