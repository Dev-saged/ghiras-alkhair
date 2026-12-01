// مزامنة حقيقية بين جهازين عبر الـWorker ومحاكيات Firebase: cd backend && npm i && npm run test:e2e
import {chromium} from 'playwright';
import {startStack} from './stack.mjs';
const st=await startStack();await st.reset();
const br=await chromium.launch(process.env.CHROMIUM_PATH?{executablePath:process.env.CHROMIUM_PATH}:{});
let pass=0,fail=0;const t=async(name,fn)=>{try{const r=await fn();if(r===false)throw new Error('false');pass++;console.log('ok  ',name)}catch(e){fail++;console.log('FAIL',name,'—',e.message)}};
async function device(){
  const ctx=await br.newContext();await ctx.route('**/*',r=>r.request().url().startsWith(st.base)?r.continue():r.abort());
  const pg=await ctx.newPage();pg.errs=[];pg.on('pageerror',e=>pg.errs.push(String(e)));
  await pg.addInitScript(()=>{window.__csp=[];document.addEventListener('securitypolicyviolation',e=>__csp.push(e.violatedDirective+' '+e.blockedURI))});
  await pg.goto(st.base+'/index.html');await pg.waitForFunction(()=>typeof Cloud==='object');
  await pg.evaluate(c=>Cloud.cfg.set(cloudCfg(c)),st.cfg);return pg;
}
const PW='Str0ng-pass!X';
const A=await device(),B=await device();
const uid=await A.evaluate(async pw=>{await repo.setup({org:'غراس الخير',displayName:'مدير',username:'admin',password:pw});await repo.login('admin',pw);return repo.session.peek().user.id},PW);
await t('bootstrap uploads to cloud',async()=>{await A.evaluate(async pw=>{await Cloud.bootstrap('boot-secret-123',pw)},PW);return !!(await st.fsGet('orgs/ghras/meta/keycheck'))});
const o1=await A.evaluate(async()=>(await repo.save('orphans',{nameAr:'محمد أحمد',code:'1001',dob:'2015-03-04',gender:'male',lossType:'father'},{reason:'t'})).id);
await t('A pushes orphan',async()=>{await A.evaluate(()=>Cloud.sync());return (await st.fsList('orphans')).some(d=>d.name.endsWith('/'+o1))});
await t('B logs in from cloud and pulls orphan',async()=>{await B.evaluate(async pw=>{await Cloud.cloudLogin('admin',pw);await Cloud.sync()},PW);return B.evaluate(async id=>!!(await repo.get('orphans',id,{pii:'none'})),o1)});
await t('audit rows carry writer uid',async()=>{const d=await st.fsList('audit');return d.length>0&&d.every(x=>x.fields.u?.stringValue===uid)});
await t('admin sets minClient 9.9.9',async()=>{await A.evaluate(()=>Cloud.setMinClient('9.9.9'));return (await st.fsGet('orgs/ghras/meta/app'))?.fields?.min?.stringValue==='9.9.9'});
const o2=await B.evaluate(async()=>(await repo.save('orphans',{nameAr:'سارة خالد',code:'1002',dob:'2016-05-04',gender:'female',lossType:'father'},{reason:'t'})).id);
await t('outdated device pulls but does not push',async()=>{
  const s=await B.evaluate(async()=>{await Cloud.sync();await Cloud.sync();return{st:Cloud.state.peek().status,pend:await repo.syncCount()}});
  const inCloud=(await st.fsList('orphans')).some(d=>d.name.endsWith('/'+o2));
  if(s.st!=='outdated'||s.pend<1||inCloud)throw new Error(JSON.stringify({...s,inCloud}));
});
await t('lowering minClient releases queued writes',async()=>{await A.evaluate(()=>Cloud.setMinClient('1.7.0'));await B.evaluate(async()=>{await Cloud.sync();await Cloud.sync()});return (await st.fsList('orphans')).some(d=>d.name.endsWith('/'+o2))});
await t('A receives B change',async()=>{await A.evaluate(()=>Cloud.sync());return A.evaluate(async id=>!!(await repo.get('orphans',id,{pii:'none'})),o2)});
await t('no page errors or CSP violations',async()=>{const e=[...A.errs,...B.errs,...await A.evaluate(()=>__csp),...await B.evaluate(()=>__csp)];if(e.length)throw new Error(e.slice(0,3).join(' | '))});
await br.close();st.close();
console.log(`\n${pass} passed, ${fail} failed`);process.exit(fail?1:0);
