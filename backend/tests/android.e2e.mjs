// الويب ↔ الأندرويد عبر نفس الـWorker والمحاكيات: الويب يكتب، الأندرويد يقرأ ويكتب، الويب يقرأ ما كتبه الأندرويد
import {chromium} from 'playwright';
import {spawn} from 'node:child_process';
import {writeFileSync,readFileSync,mkdtempSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {fileURLToPath} from 'node:url';
import {startStack} from './stack.mjs';
const st=await startStack();await st.reset();
let pass=0,fail=0;const t=async(name,fn)=>{try{const r=await fn();if(r===false)throw new Error('false');pass++;console.log('ok  ',name)}catch(e){fail++;console.log('FAIL',name,'—',e.message)}};
const br=await chromium.launch(process.env.CHROMIUM_PATH?{executablePath:process.env.CHROMIUM_PATH}:{});
const ctx=await br.newContext();await ctx.route('**/*',r=>r.request().url().startsWith(st.base)?r.continue():r.abort());
const W=await ctx.newPage();await W.goto(st.base+'/index.html');await W.waitForFunction(()=>typeof Cloud==='object');await W.evaluate(c=>Cloud.cfg.set(cloudCfg(c)),st.cfg);
const PW='Str0ng-pass!X',NID='401234567';
const seed=await W.evaluate(async([pw,nid])=>{
  await repo.setup({org:'غراس',displayName:'مدير',username:'admin',password:pw});await repo.login('admin',pw);await Cloud.bootstrap('boot-secret-123',pw);
  const o=await repo.save('orphans',{nameAr:'محمد أحمد',code:'4001',dob:'2015-03-04',gender:'m',lossType:'father',nid},{reason:'t'});
  const d=await repo.save('donors',{name:'كفيل',kind:'individual',active:1},{reason:'t'});await Finance.refresh();
  const m=monthKey();await Finance.record({orphanId:o.id,month:m,amount:100,currency:'USD',status:'received',receivedDate:m+'-05',donorId:d.id,fee:0});
  const ty=(await repo.list('aidTypes')).find(t=>t.key!=='cash'&&!t.cash&&t.kind!=='cash')||(await repo.list('aidTypes'))[0];const a=await Finance.addAid({orphanId:o.id,typeId:ty.id,date:localDate(),qty:1});
  await Cloud.sync();await Cloud.sync();return{orphanId:o.id,webAidId:a.id};
},[PW,NID]);
const dir=mkdtempSync(tmpdir()+'/interop-'),cfgPath=dir+'/interop.json';
writeFileSync(cfgPath,JSON.stringify({cfg:st.cfg,user:'admin',pw:PW,orphanName:'محمد أحمد',nid:NID,...seed}));
const android=fileURLToPath(new URL('../../android/',import.meta.url));
// تشغيل غير متزامن: الخادم المحلي في هذه العملية نفسها يجب أن يبقى يستجيب
const gradle=()=>new Promise(res=>{const p=spawn('./gradlew',['-q','testDebugUnitTest','--tests','org.ghiras.app.InteropTest','--rerun-tasks'],{cwd:android,env:{...process.env,INTEROP_CFG:cfgPath}});let out='';p.stdout.on('data',d=>out+=d);p.stderr.on('data',d=>out+=d);p.on('close',code=>res({code,out}))});
await t('android: login, pull web data, decrypt PII, add aid, push',async()=>{
  const r=await gradle();
  if(r.code!==0)throw new Error('gradle failed\n'+r.out.split('\n').filter(l=>/FAIL|Exception|assert|expected|InteropTest/.test(l)).slice(0,12).join('\n'));
});
const out=(()=>{try{return JSON.parse(readFileSync(cfgPath.replace('.json','.out.json'),'utf8'))}catch{return{}}})();
await t('web receives the android aid with exact fields',async()=>{const a=await W.evaluate(async id=>{await Cloud.sync();return await repo.get('aid',id,{pii:'none'})},out.aidId);if(!a)throw new Error('missing');return a.qty===2&&a.note==='من تطبيق الأندرويد'&&!!a.typeName&&a._created===a._hlc});
await t('android audit row bound to uid',async()=>{const d=(await st.fsList('audit')).map(x=>({u:x.fields.u?.stringValue,d:JSON.parse(x.fields.d.stringValue)})).find(x=>x.d.dev==='android');return !!d&&d.u===out.uid&&d.d.entityId===out.aidId});
await t('orphan doc carries android kid field',async()=>{const d=await st.fsGet(`orgs/ghras/orphans/${seed.orphanId}`);return Object.keys(d.fields).some(k=>k.startsWith('r_a_')&&k.includes(out.aidId.replace(/[^A-Za-z0-9]/g,'_')))});
await t('web receives android orphan + decrypts its nid + guardian',async()=>{const r=await W.evaluate(async id=>{await Cloud.sync();const o=await repo.get('orphans',id,{pii:'auto'});const g=await repo.get('guardians',id,{pii:'auto'}).catch(()=>null);return{n:o?.nameAr,nid:o?.nid,g:g?.nameAr,gn:g?.nid}},out.newOrphan);if(r.n!=='سارة من التطبيق'||r.nid!=='401234575'||r.g!=='أم سارة'||r.gn!=='401234583')throw new Error(JSON.stringify(r))});
await t('web receives android donor (flat doc)',async()=>{const d=await W.evaluate(async id=>{await Cloud.sync();return (await repo.get('donors',id))?.name},out.donor);return d==='كفيل من التطبيق'});
await t('android deletion removes the web aid on web',async()=>{const a=await W.evaluate(async id=>{await Cloud.sync();return await repo.get('aid',id,{pii:'none'})},seed.webAidId);return !a});
await br.close();st.close();
console.log(`\n${pass} passed, ${fail} failed`);process.exit(fail?1:0);
