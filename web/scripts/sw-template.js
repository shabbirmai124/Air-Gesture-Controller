const CACHE='air-gesture-__VERSION__';
const FILES=__FILES__;
self.addEventListener('install',event=>{
  event.waitUntil(caches.open(CACHE).then(cache=>cache.addAll(FILES.map(f=>new URL(f,self.registration.scope).href))).then(()=>self.skipWaiting()));
});
self.addEventListener('activate',event=>{
  event.waitUntil(caches.keys().then(keys=>Promise.all(keys.filter(k=>k.startsWith('air-gesture-')&&k!==CACHE).map(k=>caches.delete(k)))).then(()=>self.clients.claim()));
});
self.addEventListener('fetch',event=>{
  const request=event.request;
  if(request.method!=='GET'||!request.url.startsWith(self.registration.scope)) return;
  if(request.mode==='navigate') {
    event.respondWith(fetch(request).catch(()=>caches.open(CACHE).then(c=>c.match(new URL('index.html',self.registration.scope).href))));
  } else {
    event.respondWith(caches.open(CACHE).then(c=>c.match(request).then(hit=>hit||fetch(request))));
  }
});
