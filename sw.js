const C='quotes-v50';
const CORE=['./','./index.html','./manifest.webmanifest','./icon-192.png','./icon-512.png','./vendor/firebase-app.js','./vendor/firebase-auth.js','./vendor/firebase-firestore.js','./vendor/JsBarcode.all.min.js','./vendor/qrcode.js','./vendor/jsQR.js'];
self.addEventListener('install',e=>{self.skipWaiting();e.waitUntil(caches.open(C).then(c=>c.addAll(CORE).catch(()=>{})))});
self.addEventListener('activate',e=>e.waitUntil(
  caches.keys().then(ks=>Promise.all(ks.filter(k=>k!==C).map(k=>caches.delete(k)))).then(()=>self.clients.claim())));
self.addEventListener('fetch',e=>{
  const req=e.request;
  if(req.method!=='GET')return;
  let u;try{u=new URL(req.url)}catch(err){return}
  if(u.origin!==self.location.origin)return;
  if(u.pathname.indexOf('version.json')>=0)return;   // ملف النسخة للشبكة دايمًا — الكاش بيقفل التحديث
  if(u.pathname.indexOf('migrate')>=0)return;         // صفحة الترحيل ماتتخزنش أبدًا — وماتحلش محل التطبيق في الكاش
  const isDoc=req.mode==='navigate'||(req.headers.get('accept')||'').indexOf('text/html')>=0;
  if(isDoc){
    e.respondWith(fetch(req).then(r=>{const cp=r.clone();caches.open(C).then(c=>c.put('./index.html',cp));return r})
      .catch(()=>caches.match('./index.html').then(h=>h||caches.match('./'))));
    return;
  }
  e.respondWith(caches.match(req,{ignoreSearch:true}).then(hit=>hit||fetch(req).then(r=>{
    if(r&&(r.ok||r.type==='opaque')){const cp=r.clone();caches.open(C).then(c=>c.put(req,cp))}
    return r})));
});
