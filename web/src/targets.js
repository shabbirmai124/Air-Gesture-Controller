// In-page targets. Each target receives named gesture events only.
const slides=[
  ['Welcome','Use an open-palm swipe to move through this practice deck.'],
  ['Gesture control','Point with your index finger to move the presentation pointer.'],
  ['Ready to present','Hold an open palm to pause or wake slide control.']
];
export class Targets {
  constructor(doc=document) {
    this.doc=doc; this.audio=doc.querySelector('#audio'); this.slide=0; this.urls=[]; this.tracks=[]; this.track=0;
    this.steer=0; this.jump=false; this.boost=0; this.resetGame(); this.renderSlide();
    doc.querySelector('#audio-file').addEventListener('change',e=>{
      const files=[...e.target.files]; if(!files.length) return;
      this.urls.forEach(url=>URL.revokeObjectURL(url));
      this.tracks=files; this.urls=files.map(f=>URL.createObjectURL(f)); this.track=0; this.loadTrack(false);
    });
    for(const name of ['play','pause','ended']) this.audio.addEventListener(name,()=>this.status());
    doc.querySelector('#prev-slide').onclick=()=>this.moveSlide(-1);
    doc.querySelector('#next-slide').onclick=()=>this.moveSlide(1);
    doc.querySelector('#reset-game').onclick=()=>this.resetGame();
  }
  status() { this.doc.querySelector('#track-status').textContent=this.audio.paused?'Paused':'Playing'; }
  loadTrack(play) {
    if(!this.urls.length) return;
    this.audio.src=this.urls[this.track];
    this.doc.querySelector('#track-name').textContent=this.tracks[this.track].name;
    this.doc.querySelector('#track-status').textContent=`Track ${this.track+1} / ${this.urls.length}`;
    if(play) this.play();
  }
  play() { this.audio.play().catch(()=>{this.doc.querySelector('#track-status').textContent='Press Play to enable audio';}); }
  renderSlide() {
    this.doc.querySelector('#slide-count').textContent=`SLIDE ${this.slide+1} / ${slides.length}`;
    this.doc.querySelector('#slide-title').textContent=slides[this.slide][0];
    this.doc.querySelector('#slide-text').textContent=slides[this.slide][1];
  }
  moveSlide(d) { this.slide=(this.slide+d+slides.length)%slides.length; this.renderSlide(); }
  resetGame() { this.game={x:.5,y:0,vy:0}; this.steer=0; this.jump=false; this.boost=0; }
  release() {
    this.jump=false; this.steer=0; this.boost=0;
    this.doc.querySelector('#pointer').style.display='none';
  }
  dispatch(e,profile) {
    if(profile==='music') {
      if(e.type==='play_pause' && this.urls.length) { if(this.audio.paused) this.play(); else this.audio.pause(); }
      if(e.type==='mute') this.audio.muted=!this.audio.muted;
      if(e.type==='volume') this.audio.volume=Math.max(0,Math.min(1,e.value));
      if((e.type==='next'||e.type==='previous') && this.urls.length) {
        const play=!this.audio.paused;
        this.track=(this.track+(e.type==='next'?1:-1)+this.urls.length)%this.urls.length; this.loadTrack(play);
      }
    }
    if(profile==='slides') {
      if(e.type==='next') this.moveSlide(1);
      if(e.type==='previous') this.moveSlide(-1);
      const p=this.doc.querySelector('#pointer');
      if(e.type==='pointer') { p.style.display='block'; p.style.left=`${e.value[0]*100}%`; p.style.top=`${e.value[1]*100}%`; }
      if(e.type==='pointer_off') p.style.display='none';
    }
    if(profile==='game') {
      if(e.type==='steer') this.steer=e.value;
      if(e.type==='steer_end') this.steer=0;
      if(e.type==='jump_down') { this.jump=true; if(this.game.y===0) this.game.vy=1.9; }
      if(e.type==='jump_up') this.jump=false;
      if(e.type==='boost') this.boost=.6;
    }
  }
  animate(dt) {
    const c=this.doc.querySelector('#game'), x=c.getContext('2d'), g=this.game;
    g.x=Math.max(.06,Math.min(.94,g.x+this.steer*dt*.65));
    g.vy-=dt*(this.boost>0?2.6:4.7); g.y=Math.max(0,Math.min(.75,g.y+g.vy*dt));
    if(g.y===0 && g.vy<0) g.vy=0;
    this.boost=Math.max(0,this.boost-dt);
    x.fillStyle='#111815';x.fillRect(0,0,c.width,c.height);
    x.strokeStyle='#34443a';x.lineWidth=2;
    for(let i=0;i<c.width;i+=30){x.beginPath();x.moveTo(i,0);x.lineTo(i,c.height);x.stroke();}
    x.fillStyle='#34443a';x.fillRect(0,c.height-32,c.width,32);
    x.fillStyle='#c5f377';x.beginPath();x.arc(g.x*c.width,c.height-48-g.y*(c.height-60),15,0,Math.PI*2);x.fill();
  }
  close() { this.release(); this.urls.forEach(url=>URL.revokeObjectURL(url)); }
}
