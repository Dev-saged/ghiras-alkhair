// الإشعارات: الاشتراك، التشفير RFC 8291 وتوقيع VAPID، صلاحيات إصدار الأحداث، تنظيف الاشتراكات الميتة، وحدث حقيقي من التطبيق
import {createServer} from 'node:http';
import {chromium} from 'playwright';
import {startStack} from './stack.mjs';
const st=await startStack({extraEnv:{ALLOW_LOCAL_PUSH:'1'}});await st.reset();
let pass=0,fail=0;const t=async(name,fn)=>{try{const r=await fn();if(r===false)throw new Error('false');pass++;console.log('ok  ',name)}catch(e){fail++;console.log('FAIL',name,'—',e.message)}};
const S=crypto.subtle,te=new TextEncoder(),td=new TextDecoder(),b64u=b=>Buffer.from(b).toString('base64url'),unb=s=>new Uint8Array(Buffer.from(s,'base64url'));
const cat=(...a)=>{const o=new Uint8Array(a.reduce((n,x)=>n+x.length,0));let i=0;for(const x of a){o.set(x,i);i+=x.length}return o};
const hkdf=async(salt,ikm,info,len)=>new Uint8Array(await S.deriveBits({name:'HKDF',hash:'SHA-256',salt,info},await S.importKey('raw',ikm,'HKDF',false,['deriveBits']),len*8));
// مستقبل دفع محلي: كل جهاز وهمي له مسار، و/gone يردّ 410
const got=new Map();let goneHits=0;
const rx=createServer((q,r)=>{const c=[];q.on('data',d=>c.push(d));q.on('end',()=>{if(q.url==='/gone'){goneHits++;r.writeHead(410);return r.end()}const k=q.url.slice(1);(got.get(k)||got.set(k,[]).get(k)).push({h:q.headers,b:new Uint8Array(Buffer.concat(c))});r.writeHead(201);r.end()})}).listen(0,'127.0.0.1');
await new Promise(r=>rx.once('listening',r));const RX=`http://127.0.0.1:${rx.address().port}`;
async function fakeDevice(name){const kp=await S.generateKey({name:'ECDH',namedCurve:'P-256'},true,['deriveBits']);const pub=new Uint8Array(await S.exportKey('raw',kp.publicKey)),auth=crypto.getRandomValues(new Uint8Array(16));
  return{name,kp,pub,auth,sub:{endpoint:`${RX}/${name}`,keys:{p256dh:b64u(pub),auth:b64u(auth)}}}}
async function open(dev,msg){
  const b=msg.b,salt=b.slice(0,16),idlen=b[20],asPub=b.slice(21,21+idlen),ct=b.slice(21+idlen);
  const shared=new Uint8Array(await S.deriveBits({name:'ECDH',public:await S.importKey('raw',asPub,{name:'ECDH',namedCurve:'P-256'},false,[])},dev.kp.privateKey,256));
  const ikm=await hkdf(dev.auth,shared,cat(te.encode('WebPush: info\0'),dev.pub,asPub),32);
  const cek=await hkdf(salt,ikm,te.encode('Content-Encoding: aes128gcm\0'),16),nonce=await hkdf(salt,ikm,te.encode('Content-Encoding: nonce\0'),12);
  const pt=new Uint8Array(await S.decrypt({name:'AES-GCM',iv:nonce},await S.importKey('raw',cek,'AES-GCM',false,['decrypt']),ct));
  let end=pt.length-1;while(end>=0&&pt[end]===0)end--;if(pt[end]!==2)throw new Error('bad delimiter');
  // التحقق من توقيع VAPID بالمفتاح المعلن
  const m=/vapid t=([^,]+), k=(.+)/.exec(msg.h.authorization||'');if(!m)throw new Error('no vapid');const[h,p,sig]=m[1].split('.');
  const k=await S.importKey('raw',unb(m[2]),{name:'ECDSA',namedCurve:'P-256'},false,['verify']);
  if(!(await S.verify({name:'ECDSA',hash:'SHA-256'},k,unb(sig),te.encode(h+'.'+p))))throw new Error('bad vapid signature');
  if(JSON.parse(td.decode(unb(p))).aud!==RX)throw new Error('bad aud');
  return JSON.parse(td.decode(pt.slice(0,end)));
}
const W=(path,body)=>fetch(st.base+'/wk'+path,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({org:'ghras',...body})}).then(async r=>({status:r.status,j:await r.json().catch(()=>null)}));
const wait=async(k,n=1)=>{for(let i=0;i<40;i++){if((got.get(k)||[]).length>=n)return got.get(k);await new Promise(r=>setTimeout(r,100))}return got.get(k)||[]};
const OID='orphan-aaaa-0001';
const ses={orphan:await st.session({uid:'u-orph-0001',role:'orphan',oid:OID}),orphan2:await st.session({uid:'u-orph-0002',role:'orphan',oid:'orphan-bbbb-0002'}),admin:await st.session({uid:'u-admin-0001',role:'admin'}),officer:await st.session({uid:'u-offi-0001',role:'officer'}),viewer:await st.session({uid:'u-view-0001',role:'viewer'})};
const dev={orphan:await fakeDevice('orphan'),orphan2:await fakeDevice('orphan2'),admin:await fakeDevice('admin'),officer:await fakeDevice('officer')};
let vkey='';
await t('VAPID key generated once and stable',async()=>{const a=await W('/v1/push/key',{}),b=await W('/v1/push/key',{});vkey=a.j.key;return a.status===200&&unb(a.j.key).length===65&&a.j.key===b.j.key&&!!(await st.fsGet('orgs/ghras/server/vapid'))});
await t('devices subscribe',async()=>{for(const[r,types] of [['orphan',['aid','sp']],['orphan2',['aid']],['admin',['cr','reg']],['officer',['cr']]]){const x=await W('/v1/push/sub',{session:ses[r],kind:'web',sub:dev[r].sub,types});if(x.status!==200)throw new Error(r+' '+JSON.stringify(x))}return (await st.fsList('pushSubs')).length===4});
await t('subscription rejects non-https endpoint without local flag',async()=>(await W('/v1/push/sub',{session:ses.admin,kind:'web',sub:{endpoint:'ftp://x/y',keys:dev.admin.sub.keys}})).status===400);
await t('aid event reaches only that orphan, decrypts, VAPID valid',async()=>{const r=await W('/v1/notify',{session:ses.officer,events:[{t:'aid',oid:OID}]});const m=await wait('orphan');const p=await open(dev.orphan,m[0]);
  return r.j.sent===1&&p.title==='وصلتك مساعدة جديدة'&&!(got.get('orphan2')||[]).length&&!(got.get('admin')||[]).length});
await t('sp event carries Gregorian month',async()=>{await W('/v1/notify',{session:ses.officer,events:[{t:'sp',oid:OID,m:'2026-10'}]});const m=await wait('orphan',2);return (await open(dev.orphan,m[1])).body==='كفالة أكتوبر 2026'});
await t('viewer cannot emit events',async()=>(await W('/v1/notify',{session:ses.viewer,events:[{t:'aid',oid:OID}]})).j.sent===0);
await t('orphan change request notifies admin and officer',async()=>{const r=await W('/v1/notify',{session:ses.orphan,events:[{t:'cr',oid:OID}]});const a=await wait('admin'),o=await wait('officer');return r.j.sent===2&&(await open(dev.admin,a[0])).title==='طلب تعديل جديد'&&(await open(dev.officer,o[0])).url==='#/requests'});
await t('orphan cannot emit for another orphan or emit aid',async()=>(await W('/v1/notify',{session:ses.orphan,events:[{t:'cr',oid:'orphan-bbbb-0002'},{t:'aid',oid:OID}]})).j.sent===0);
await t('type preferences respected (officer has no reg)',async()=>{const before=(got.get('officer')||[]).length;await W('/v1/notify',{session:ses.orphan2,events:[{t:'cr',oid:'orphan-bbbb-0002'}]});await wait('admin',2);return (got.get('officer')||[]).length===before+1});
await t('dead subscription (410) is removed',async()=>{const d=await fakeDevice('gone');d.sub.endpoint=RX+'/gone';await W('/v1/push/sub',{session:ses.orphan2,kind:'web',sub:d.sub,types:['aid']});const n0=(await st.fsList('pushSubs')).length;await W('/v1/notify',{session:ses.admin,events:[{t:'aid',oid:'orphan-bbbb-0002'}]});return goneHits===1&&(await st.fsList('pushSubs')).length===n0-1});
await t('unsubscribe removes device',async()=>{const id=(await W('/v1/push/sub',{session:ses.officer,kind:'web',sub:dev.officer.sub,types:['cr']})).j.id;const n0=(await st.fsList('pushSubs')).length;await W('/v1/push/unsub',{session:ses.officer,id});return (await st.fsList('pushSubs')).length===n0-1});
// حدث حقيقي من التطبيق: المدير يسجّل مساعدة ← يصل إشعار لجهاز اليتيم
const br=await chromium.launch(process.env.CHROMIUM_PATH?{executablePath:process.env.CHROMIUM_PATH}:{});
await t('app emits aid event after sync',async()=>{
  const ctx=await br.newContext();await ctx.route('**/*',r=>r.request().url().startsWith(st.base)?r.continue():r.abort());const pg=await ctx.newPage();
  await pg.goto(st.base+'/index.html');await pg.waitForFunction(()=>typeof Cloud==='object');await pg.evaluate(c=>Cloud.cfg.set(cloudCfg(c)),st.cfg);
  const oid=await pg.evaluate(async pw=>{await repo.setup({org:'غراس',displayName:'مدير',username:'admin',password:pw});await repo.login('admin',pw);await Cloud.bootstrap('boot-secret-123',pw);return (await repo.save('orphans',{nameAr:'طفل',code:'3001',dob:'2015-03-04',gender:'male',lossType:'father'},{reason:'t'})).id},'Str0ng-pass!X');
  const s3=await st.session({uid:'u-orph-0003',role:'orphan',oid});const d3=await fakeDevice('real');await W('/v1/push/sub',{session:s3,kind:'web',sub:d3.sub,types:['aid']});
  await pg.evaluate(async id=>{await Cloud.sync();const ty=(await repo.list('aidTypes')).find(t=>!t.cash);await Finance.addAid({orphanId:id,typeId:ty.id,date:localDate(),qty:1});await Cloud.sync()},oid);
  const m=await wait('real');if(!m.length)throw new Error('no push');return (await open(d3,m[0])).tag==='aid';
});
await br.close();st.close();rx.close();
console.log(`\n${pass} passed, ${fail} failed`);process.exit(fail?1:0);
