const C='cf-v15';
self.addEventListener('install',e=>{self.skipWaiting();e.waitUntil(caches.open(C).then(c=>c.addAll(['./','index.html','config.js','ver.html','manifest.webmanifest','icon-192.png','badge-96.png','favicon.png','icon-maskable.png','apple-touch-icon.png','icon-512.png'].map(u=>new Request(u,{cache:'reload'})))))});
// Borra las copias antiguas para que sin conexión no salga una versión vieja
self.addEventListener('activate',e=>e.waitUntil(caches.keys().then(ks=>Promise.all(ks.filter(k=>k.startsWith('cf-')&&k!==C).map(k=>caches.delete(k)))).then(()=>clients.claim())));
// Primero internet (para recibir actualizaciones); sin conexión, la copia guardada
self.addEventListener('fetch',e=>{const r=e.request;if(r.method!=='GET'||new URL(r.url).origin!==location.origin)return;
e.respondWith(fetch(r,{cache:'no-cache'}).then(res=>{if(res.ok){const copy=res.clone();caches.open(C).then(c=>c.put(r,copy))}return res}).catch(()=>caches.match(r,{ignoreSearch:true})))});
self.addEventListener('notificationclick',e=>{e.notification.close();
const m=e.notification.data&&e.notification.data.mid,id=m&&m!=='x'?m:'';
e.waitUntil(clients.matchAll({type:'window',includeUncontrolled:true}).then(l=>{const c=l.find(x=>!x.url.includes('ver.html'));
if(c){if(id)c.postMessage({cfMatch:id});return c.focus()}return clients.openWindow(id?'./?m='+encodeURIComponent(id):'./')}))});
