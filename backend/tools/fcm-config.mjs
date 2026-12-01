// يجلب (أو ينشئ) تطبيق الأندرويد في Firebase بحساب الخدمة ويكتب FCM_APP_ID وFCM_SENDER_ID لبناء الأندرويد.
// الاستخدام: FIREBASE_SA='<json>' node backend/tools/fcm-config.mjs  (يكتب في GITHUB_ENV إن وُجد)
import {createSign} from 'node:crypto';
import {appendFileSync} from 'node:fs';
const sa=JSON.parse(process.env.FIREBASE_SA||'{}'),PKG='org.ghiras.app',project=process.env.FIREBASE_PROJECT||sa.project_id;
if(!sa.private_key)throw new Error('FIREBASE_SA missing');
const b64u=s=>Buffer.from(s).toString('base64url'),now=Math.floor(Date.now()/1000);
const h=b64u(JSON.stringify({alg:'RS256',typ:'JWT'})),p=b64u(JSON.stringify({iss:sa.client_email,scope:'https://www.googleapis.com/auth/cloud-platform https://www.googleapis.com/auth/firebase',aud:'https://oauth2.googleapis.com/token',iat:now,exp:now+3600}));
const sig=createSign('RSA-SHA256').update(`${h}.${p}`).sign(sa.private_key,'base64url');
const tok=(await (await fetch('https://oauth2.googleapis.com/token',{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams({grant_type:'urn:ietf:params:oauth:grant-type:jwt-bearer',assertion:`${h}.${p}.${sig}`})})).json()).access_token;
const api=async(path,opt={})=>{const r=await fetch('https://firebase.googleapis.com/v1beta1/'+path,{...opt,headers:{Authorization:'Bearer '+tok,'Content-Type':'application/json'}});const j=await r.json();if(!r.ok)throw new Error(path+' '+r.status+' '+JSON.stringify(j).slice(0,300));return j};
const proj=await api(`projects/${project}`);
let app=(await api(`projects/${project}/androidApps`)).apps?.find(a=>a.packageName===PKG);
if(!app){let op=await api(`projects/${project}/androidApps`,{method:'POST',body:JSON.stringify({packageName:PKG,displayName:'غراس الخير'})});
  for(let i=0;i<30&&!op.done;i++){await new Promise(r=>setTimeout(r,2000));op=await api(op.name)}app=op.response}
const out=`FCM_APP_ID=${app.appId}\nFCM_SENDER_ID=${proj.projectNumber}\n`;
if(process.env.GITHUB_ENV)appendFileSync(process.env.GITHUB_ENV,out);
console.log('FCM configured for',PKG,'app',app.appId.replace(/:.*:/,':…:'));
