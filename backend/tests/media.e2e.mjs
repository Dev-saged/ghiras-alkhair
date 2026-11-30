// الصور: الرجوع للأجزاء دون R2، النقل إلى R2، التنزيل منها على جهاز جديد، وصلاحيات الـWorker
import {chromium} from 'playwright';
import {startStack} from './stack.mjs';
const st=await startStack();await st.reset();st.r2.on=false;
const br=await chromium.launch(process.env.CHROMIUM_PATH?{executablePath:process.env.CHROMIUM_PATH}:{});
let pass=0,fail=0;const t=async(name,fn)=>{try{const r=await fn();if(r===false)throw new Error('false');pass++;console.log('ok  ',name)}catch(e){fail++;console.log('FAIL',name,'—',e.message)}};
async function device(){
  const ctx=await br.newContext();await ctx.route('**/*',r=>r.request().url().startsWith(st.base)?r.continue():r.abort());
  const pg=await ctx.newPage();pg.errs=[];pg.on('pageerror',e=>pg.errs.push(String(e)));
  await pg.goto(st.base+'/index.html');await pg.waitForFunction(()=>typeof Cloud==='object');
  await pg.evaluate(c=>Cloud.cfg.set(cloudCfg(c)),st.cfg);return pg;
}
const PW='Str0ng-pass!X',chunks=async()=>(await st.fsList('mediaChunks')).length;
const img=(w,h,c)=>`(async()=>{const cv=document.createElement('canvas');cv.width=${w};cv.height=${h};const x=cv.getContext('2d');x.fillStyle='${c}';x.fillRect(0,0,${w},${h});for(let i=0;i<400;i++){x.fillStyle='hsl('+i+',70%,50%)';x.fillRect(Math.random()*${w},Math.random()*${h},30,30)}return new Promise(r=>cv.toBlob(r,'image/jpeg',.95))})()`;
const hashOf=`async id=>{const b=await repo.getMedia(id);if(!b)return null;const d=await crypto.subtle.digest('SHA-256',await b.arrayBuffer());return [...new Uint8Array(d)].map(x=>x.toString(16).padStart(2,'0')).join('')}`;
const A=await device();
await A.evaluate(async pw=>{await repo.setup({org:'غراس',displayName:'مدير',username:'admin',password:pw});await repo.login('admin',pw);await Cloud.bootstrap('boot-secret-123',pw)},PW);
const oid=await A.evaluate(async()=>(await repo.save('orphans',{nameAr:'طفل',code:'2001',dob:'2015-03-04',gender:'male',lossType:'father'},{reason:'t'})).id);
await A.evaluate(`(async()=>{await repo.putMedia('${oid}','portrait',await ${img(900,1200,'#2a7')},{w:900,h:1200})})()`);
await t('without R2: falls back to Firestore chunks',async()=>{await A.evaluate(async()=>{await Cloud.sync();await Cloud.sync()});return (await chunks())>0&&A.evaluate(()=>Cloud.r2===false)});
const hA=await A.evaluate(`(${hashOf})('${oid}:portrait')`);
st.r2.on=true;
await t('migrate moves images to R2 and deletes chunks',async()=>{const r=await A.evaluate(()=>Cloud.migrateMedia());const idx=await st.fsGet(`orgs/ghras/mediaIdx/${encodeURIComponent(oid+':portrait')}`);const v=JSON.parse(idx.fields.d.stringValue);
  if(r.done!==1||(await chunks())!==0||!v.r2||v.n!==-1||!st.r2.store.has(`ghras/${oid}:portrait`))throw new Error(JSON.stringify({r,ch:await chunks(),v}))});
const C=await device();
await t('new device downloads image from R2 identical',async()=>{await C.evaluate(async pw=>{await Cloud.cloudLogin('admin',pw);await Cloud.sync()},PW);
  for(let i=0;i<30;i++){const h=await C.evaluate(`(${hashOf})('${oid}:portrait')`);if(h)return h===hA;await new Promise(r=>setTimeout(r,500))}return false});
await A.evaluate(`(async()=>{await repo.putMedia('${oid}','birthCert',await ${img(1200,800,'#a52')},{w:1200,h:800})})()`);
await t('with R2: new upload creates no chunks',async()=>{await A.evaluate(async()=>{await Cloud.sync();await Cloud.sync()});return (await chunks())===0&&st.r2.store.has(`ghras/${oid}:birthCert`)});
await t('pre-1.8 readers skip R2 docs (n=-1) instead of saving empty image',async()=>{const idx=await st.fsGet(`orgs/ghras/mediaIdx/${encodeURIComponent(oid+':birthCert')}`);return JSON.parse(idx.fields.d.stringValue).n===-1});
// صلاحيات الـWorker مباشرة
const put=(ses,id,o)=>fetch(st.base+'/wk/v1/media/put',{method:'POST',headers:{'Content-Type':'application/octet-stream','X-Org':'ghras','X-Session':ses,'X-Media':id,'X-Oid':o},body:new Uint8Array([1,2,3])});
const get=(ses,id)=>fetch(st.base+'/wk/v1/media/get',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({org:'ghras',session:ses,id})});
const sOrph=await st.session({uid:'u-orphan-0001',role:'orphan',oid:'orphan-aaaa-1'}),sView=await st.session({uid:'u-viewer-0001',role:'viewer'});
await t('orphan uploads only to own file',async()=>(await put(sOrph,'orphan-aaaa-1:portrait','orphan-aaaa-1')).status===200&&(await put(sOrph,'orphan-bbbb-2:portrait','orphan-bbbb-2')).status===403);
await t('orphan cannot read another orphan image',async()=>(await get(sOrph,`${oid}:portrait`)).status===403&&(await get(sOrph,'orphan-aaaa-1:portrait')).status===200);
await t('viewer reads but cannot write',async()=>(await get(sView,`${oid}:portrait`)).status===200&&(await put(sView,'x-viewer:portrait','')).status===403);
await t('bad session rejected',async()=>(await get('nope.nope.nope',`${oid}:portrait`)).status===401);
await t('no page errors',async()=>{const e=[...A.errs,...C.errs];if(e.length)throw new Error(e.slice(0,3).join(' | '))});
await br.close();st.close();
console.log(`\n${pass} passed, ${fail} failed`);process.exit(fail?1:0);
