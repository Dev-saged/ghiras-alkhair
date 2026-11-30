// منصة سحابية محلية للاختبار: الـWorker الحقيقي + محاكيا Firestore وAuth بالقواعد الحقيقية، خلف أصل واحد مع index.html
// (فتنطبق CSP الصفحة كما في الإنتاج). الاستخدام: const st=await startStack(); ... st.cfg ; st.close()
import {createServer} from 'node:http';
import {readFileSync} from 'node:fs';
import {generateKeyPairSync} from 'node:crypto';
import {fileURLToPath,pathToFileURL} from 'node:url';
const ROOT=fileURLToPath(new URL('../../',import.meta.url));
const FS='http://127.0.0.1:8080',AUTH='http://127.0.0.1:9099';
export async function startStack({project='demo-ghiras',extraEnv={}}={}){
  const worker=(await import(pathToFileURL(ROOT+'backend/ghiras-worker.js').href+'?t='+Date.now())).default;
  const{privateKey}=generateKeyPairSync('rsa',{modulusLength:2048});
  let base='';
  // حاوية R2 وهمية في الذاكرة؛ r2.on=false تحاكي Worker لم تُربط به الحاوية بعد
  const r2={on:true,store:new Map()};
  const MEDIA={async put(k,b,o){r2.store.set(k,{b:new Uint8Array(b),m:o?.customMetadata||{}})},async get(k){const x=r2.store.get(k);return x?{body:x.b,customMetadata:x.m}:null},async delete(k){r2.store.delete(k)}};
  const env={FIREBASE_SA:JSON.stringify({client_email:'sa@'+project+'.iam.gserviceaccount.com',project_id:project,private_key:privateKey.export({type:'pkcs8',format:'pem'})}),
    SESSION_SECRET:'x'.repeat(40),BOOTSTRAP_SECRET:'boot-secret-123',FIRESTORE_URL:FS+'/v1',get OAUTH_URL(){return base+'/oauth'},get MEDIA(){return r2.on?MEDIA:undefined},...extraEnv};
  const body=req=>new Promise(r=>{const c=[];req.on('data',d=>c.push(d));req.on('end',()=>r(Buffer.concat(c)))});
  const proxy=async(req,res,target)=>{
    const b=await body(req),h={...req.headers};delete h.host;delete h['content-length'];delete h.origin;
    // المحاكي يقبل رموز Auth المحاكي غير الموقّعة كما هي
    const r=await fetch(target,{method:req.method,headers:h,body:['GET','HEAD'].includes(req.method)?undefined:b});
    res.writeHead(r.status,{'Content-Type':r.headers.get('content-type')||'application/json'});res.end(Buffer.from(await r.arrayBuffer()));
  };
  const srv=createServer(async(req,res)=>{
    try{
      const u=req.url;
      if(u==='/oauth'){res.writeHead(200,{'Content-Type':'application/json'});return res.end(JSON.stringify({access_token:'owner',expires_in:3600}))}
      if(u.startsWith('/fs/'))return proxy(req,res,FS+u.slice(3));
      if(u.startsWith('/id/'))return proxy(req,res,AUTH+'/identitytoolkit.googleapis.com'+u.slice(3));
      if(u.startsWith('/st/'))return proxy(req,res,AUTH+'/securetoken.googleapis.com'+u.slice(3));
      if(u.startsWith('/wk/')){
        const b=await body(req),hd={...Object.fromEntries(Object.entries(req.headers).filter(([k])=>/^(content-type|x-)/i.test(k))),'Content-Length':String(b.length),'CF-Connecting-IP':'1.1.1.'+(Math.random()*250|0)};
        const r=await worker.fetch(new Request(base+u,{method:req.method,headers:hd,body:req.method==='POST'?b:undefined}),env);
        res.writeHead(r.status,Object.fromEntries(r.headers));return res.end(Buffer.from(await r.arrayBuffer()));
      }
      const f=u.split('?')[0]==='/'?'/index.html':u.split('?')[0];
      const data=readFileSync(ROOT+f.replace(/^\//,''));res.writeHead(200,{'Content-Type':f.endsWith('.html')?'text/html; charset=utf-8':f.endsWith('.js')?'text/javascript':f.endsWith('.json')?'application/json':'application/octet-stream'});res.end(data);
    }catch(e){if(!res.headersSent){res.writeHead(500);res.end(String(e))}}
  }).listen(0,'127.0.0.1');
  await new Promise(r=>srv.once('listening',r));base=`http://127.0.0.1:${srv.address().port}`;
  const cfg={project,apiKey:'demo-api-key-0000000000000',worker:base+'/wk',org:'ghras',fsBase:base+'/fs/v1',idBase:base+'/id',stBase:base+'/st'};
  const reset=async()=>{await fetch(`${FS}/emulator/v1/projects/${project}/databases/(default)/documents`,{method:'DELETE'});await fetch(`${AUTH}/emulator/v1/projects/${project}/accounts`,{method:'DELETE'})};
  const fsGet=async path=>{const r=await fetch(`${FS}/v1/projects/${project}/databases/(default)/documents/${path}`,{headers:{Authorization:'Bearer owner'}});return r.ok?r.json():null};
  const fsList=async coll=>{const r=await fetch(`${FS}/v1/projects/${project}/databases/(default)/documents/orgs/ghras/${coll}?pageSize=300`,{headers:{Authorization:'Bearer owner'}});return r.ok?((await r.json()).documents||[]):[]};
    const fsPut=(path,fields)=>fetch(`${FS}/v1/projects/${project}/databases/(default)/documents/${path}`,{method:'PATCH',headers:{Authorization:'Bearer owner','Content-Type':'application/json'},body:JSON.stringify({fields})});
  // جلسة Worker موقّعة بالسر نفسه لاختبار الصلاحيات مباشرة
  const session=async p=>{const te=new TextEncoder(),b64=x=>Buffer.from(x).toString('base64url'),h=b64('{"alg":"HS256","typ":"JWT"}'),bd=b64(JSON.stringify({org:'ghras',ep:1,exp:Math.floor(Date.now()/1000)+3600,...p}));
    await fsPut(`orgs/ghras/sessions/${p.uid}`,{ep:{integerValue:'1'}});
    const k=await crypto.subtle.importKey('raw',te.encode(env.SESSION_SECRET),{name:'HMAC',hash:'SHA-256'},false,['sign']);return `${h}.${bd}.${b64(new Uint8Array(await crypto.subtle.sign('HMAC',k,te.encode(h+'.'+bd))))}`};
  return{base,cfg,env,r2,reset,fsGet,fsList,fsPut,session,close:()=>srv.close()};
}
