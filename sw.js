const V='ghiras-2.1.0',FONTS='ghiras-fonts',PAGE='./index.html';
self.addEventListener('install',e=>{e.waitUntil(caches.open(V).then(c=>c.addAll(['./',PAGE])).catch(()=>{}).then(()=>self.skipWaiting()))});
self.addEventListener('activate',e=>{e.waitUntil(caches.keys().then(ks=>Promise.all(ks.filter(k=>k.startsWith('ghiras-')&&k!==V&&k!==FONTS).map(k=>caches.delete(k)))).then(()=>self.clients.claim()))});
self.addEventListener('fetch',e=>{const r=e.request;if(r.method!=='GET'||r.cache==='no-store'||r.headers.has('authorization'))return;const u=new URL(r.url);
if(u.hostname==='raw.githubusercontent.com')return;
if(u.hostname==='fonts.googleapis.com'||u.hostname==='fonts.gstatic.com'){e.respondWith(caches.open(FONTS).then(async c=>{const hit=await c.match(r);const net=fetch(r).then(res=>{if(res.ok||res.type==='opaque')c.put(r,res.clone());return res}).catch(()=>hit);return hit||net}));return}
if(u.origin!==location.origin)return;
if(r.mode==='navigate'&&r.destination!=='iframe'){e.respondWith(fetch(r).then(res=>{if(res.ok){const cp=res.clone();caches.open(V).then(c=>c.put(PAGE,cp))}return res}).catch(()=>caches.match(PAGE).then(h=>h||caches.match('./'))));return}
e.respondWith(caches.match(r).then(h=>h||fetch(r).then(res=>{if(res.ok){const cp=res.clone();caches.open(V).then(c=>c.put(r,cp))}return res})))});
self.addEventListener('push',e=>{let d={};try{d=e.data?e.data.json():{}}catch{}e.waitUntil(self.registration.showNotification(d.title||'غراس الخير',{body:d.body||'',tag:d.tag||undefined,renotify:!!d.tag,lang:'ar',dir:'rtl',data:{url:d.url||'#/dashboard'}}))});
self.addEventListener('notificationclick',e=>{e.notification.close();const url=new URL(PAGE,self.location).href+(String(e.notification.data?.url||'').startsWith('#')?e.notification.data.url:'');e.waitUntil(self.clients.matchAll({type:'window',includeUncontrolled:true}).then(ws=>{for(const w of ws)if(w.url.startsWith(new URL(PAGE,self.location).href.split('#')[0])){w.focus();return w.navigate?w.navigate(url).catch(()=>{}):null}return self.clients.openWindow(url)}))});
