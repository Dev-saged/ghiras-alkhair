// يولّد contract/schema.json وcontract/vectors.json من الكود الفعلي. يُشغَّل عند تغيير صيغة البيانات فقط، ثم يُرفع CONTRACT_VERSION.
import {writeFileSync} from 'node:fs';
import {withPage} from './_page.mjs';
const CONTRACT_VERSION=1;
await withPage(async pg=>{
  const out=await pg.evaluate(async()=>{
    const te=new TextEncoder(),S=crypto.subtle,hexOf=b=>[...new Uint8Array(b)].map(x=>x.toString(16).padStart(2,'0')).join('');
    const bytes=n=>Uint8Array.from({length:n},(_,i)=>(i*37+11)&255);
    // تشفير بمتجه ابتداء ثابت ليُعاد إنتاجه على أي منصة
    const gcm=async(raw,iv,pt,aad)=>{const k=await S.importKey('raw',raw,{name:'AES-GCM'},false,['encrypt']);return `g1.${b64u.enc(iv)}.${b64u.enc(await S.encrypt({name:'AES-GCM',iv,additionalData:te.encode(aad)},k,te.encode(pt)))}`};
    const V={};
    V.b64u=[bytes(0),bytes(1),bytes(2),bytes(3),bytes(31),bytes(256)].map(b=>({hex:hexOf(b),b64u:b64u.enc(b)}));
    // PBKDF2: 512 بت؛ أول 256 → auth (hex) وverifier=sha256(auth)؛ آخر 256 → مفتاح التغليف AES-GCM
    V.passKeys=[];
    for(const[pw,iter] of [['Str0ng-pass!X',1000],['كلمة سر عربية ١٢٣',2000],['ﬁ-NFKC',1000]]){
      const salt=bytes(16),r=await Sec.passKeys(pw,salt,iter);
      const base=await S.importKey('raw',te.encode(pw.normalize('NFKC')),'PBKDF2',false,['deriveBits']),bits=new Uint8Array(await S.deriveBits({name:'PBKDF2',hash:'SHA-256',salt,iterations:iter},base,512));
      const iv=bytes(12),aad='mk|u-test',pt='master-key-bytes';
      V.passKeys.push({password:pw,saltB64u:b64u.enc(salt),iterations:iter,auth:r.auth,verifier:r.verifier,wrapAad:aad,wrapPlain:pt,wrapToken:await gcm(bits.slice(32),iv,pt,aad)});
    }
    // HKDF من المفتاح الرئيسي: salt='ghiras-alkhair'، info aes='ghiras/aes-gcm/v1'، blind='ghiras/blind-index/v1'
    const mk=bytes(32),base=await S.importKey('raw',mk,'HKDF',false,['deriveBits']),salt=te.encode('ghiras-alkhair');
    const aesRaw=new Uint8Array(await S.deriveBits({name:'HKDF',hash:'SHA-256',salt,info:te.encode('ghiras/aes-gcm/v1')},base,256));
    const keys=await Sec.derive(mk);
    V.hkdf={masterB64u:b64u.enc(mk),fields:[]};
    for(const[pt,aad] of [['401234567','orphans|nid|o-1'],['محفظة ٠٥٩٩','wallets|number|w-9'],['','x|y|z']]){
      const tok=await gcm(aesRaw,bytes(12).reverse(),pt,aad);
      if(await Sec.dec(keys.aes,tok,aad)!==pt)throw new Error('self-check dec');
      V.hkdf.fields.push({aad,plain:pt,token:tok});
    }
    V.hkdf.blind=[];for(const[k,v] of [['nid','401234567'],['nid','٤٠١٢٣٤٥٦٧'],['wallet','00970599123456'],['wallet','0599123456'],['nid','']])V.hkdf.blind.push({kind:k,value:v,index:await Sec.blind(keys.hmac,k,v)});
    V.normalizeAr=['أحمد','إبراهيم','آمنة','مؤمن','فاطمة','هدى','مصطفى','٠١٢٣٤٥٦٧٨٩','  محمّد  ','عَلِيّ','ﻻ'].map(s=>({in:s,out:normalizeAr(s)}));
    V.normBI=[['nid','٤٠١٢٣٤٥٦٧'],['nid','0040'],['wallet','+970599123456'],['wallet','00972599123456'],['wallet','0599-123-456']].map(([k,v])=>({kind:k,in:v,out:normBI(k,v)}));
    V.nidValid=['401234567','401234568','12345678','٤٠١٢٣٤٥٦٧','000000000'].map(v=>({in:v,out:nidValid(v)}));
    V.kidField=[['sponsorships','a1b2-c3'],['aid','x.y/z'],['wallets','W_1'],['followups','f'],['orphanDonor','l-9']].map(([st,id])=>({store:st,id,field:kidField(st,id)}));
    V.monthName=['2026-01','2026-03','2026-10','2026-12','bad'].map(k=>({in:k,out:monthName(k)}));
    V.verCmp=[['1.7.0','1.6.9'],['1.7.0','1.7.0'],['1.10.0','1.9.9'],['2.0.0','10.0.0'],['','1.0.0']].map(([a,b])=>({a,b,out:verCmp(a,b)}));
    const hdr={jpeg:[0xFF,0xD8,0xFF,0xE0,0,0,0,0,0,0,0,0],png:[0x89,0x50,0x4E,0x47,13,10,26,10,0,0,0,0],gif:[...te.encode('GIF89a'),0,0,0,0,0,0],webp:[...te.encode('RIFF'),0,0,0,0,...te.encode('WEBP')],bmp:[0x42,0x4D,0,0,0,0,0,0,0,0,0,0],heic:[0,0,0,24,...te.encode('ftypheic')],avif:[0,0,0,24,...te.encode('ftypavif')],none:[1,2,3,4,5,6,7,8,9,10,11,12]};
    V.sniffImage=Object.entries(hdr).map(([k,b])=>({hex:hexOf(new Uint8Array(b)),out:sniffImage(new Uint8Array(b))}));
    const roles=['admin','officer','accountant','viewer','orphan'],stores=['orphans','donors','currencies','fxRates','staff','staffPay','expenses','projects','aidTypes','changeRequests','audit','regCodes','regRequests','letterheads','programs','tags','users'];
    V.canPush=[];for(const r of roles){for(const st of stores)V.canPush.push({role:r,store:st,id:'',out:!!canPush(r,st,'')});for(const id of ['finance.base','rcpt.next','app.theme'])V.canPush.push({role:r,store:'settings',id,out:!!canPush(r,'settings',id)})}
    // ترتيب HLC: نص ثابت العرض يُقارن معجمياً، والأحدث يفوز
    const c=createClock('n1','00000000a.0003.n0');V.hlc={format:'<ms base36 pad9>.<counter base36 pad4>.<node>',afterSeed:c.now()>'00000000a.0003.n0',recvMonotonic:(()=>{const a=c.now(),b=c.recv('zzzzzzzzz.0000.n9');return b>a&&b.startsWith('zzzzzzzzz.0001')})(),order:['00000000a.0003.n0','00000000a.0010.n0','00000000b.0000.n0','00000000b.0000.n1']};
    const schema={appVersion:APP_VERSION,stores:DB_STORES,keyPath:KEYPATH,synced:[...SYNCED],cloud:{bundle:[...CLOUD_BUNDLE],flat:CLOUD_FLAT,pull:CLOUD_PULL,selfPull:[...CLOUD_SELF],need:CLOUD_NEED,chunkBytes:CHUNK,kidAbbrev:KID_AB,kidLegacyKeys:KID_LEG},roles:ROLE_CAPS,pollSteps:POLL_STEPS};
    return{schema,vectors:V};
  });
  const docs={
    orphanDoc:'orgs/{org}/orphans/{orphanId}: o=JSON(orphan) · g=JSON(guardian) · r_<kidAbbrev>_<id sanitized [^A-Za-z0-9]→_>=JSON(child|{_del:1,s,id,_hlc}) · h=_hlc · del=bool · oid · v=2 · ts=REQUEST_TIME. Legacy v1: single field d=JSON({o,g,w,sp,aid,fu,ln}).',
    flatDoc:'orgs/{org}/<flat>/{id}: d=JSON(record) · h=_hlc · ts=REQUEST_TIME · del=true for tombstone. changeRequests also oid, st.',
    media:'mediaIdx/{mediaId}: d=JSON(meta+n) · h · oid · ts; mediaChunks/{mediaId}__{i}: b=bytes(chunk ≤ chunkBytes) · i · oid · mid. Bytes are AES-GCM raw [0x01][iv12][ct] encrypted on device. Since 1.8.0: d has r2:1 and n:-1, bytes live in R2 at <org>/<mediaId> via Worker /v1/media/put|get|del (header X-Session = Worker session); chunks are deleted. Readers must fetch R2 when r2:1 and must ignore n<0 otherwise.',
    audit:'audit/{at sanitized}: d=JSON(row) · h=at (must equal doc id) · u=writer uid (must equal auth uid, since 1.7.0) · ts.',
    pulse:'meta/pulse: integer counter per collection, incremented in the same commit as each write; clients pull a collection only when its counter changed.',
    app:'meta/app: min="MAJOR.MINOR.PATCH" (admin only). Clients with APP_VERSION < min pull but never push. Bumping pulse.app notifies clients.',
    merge:'Last-writer-wins per record by _hlc string comparison (fixed-width base36), ties keep local.',
    crypto:'Password: PBKDF2-SHA256(NFKC(pw), salt, iter) → 512 bits; auth=hex(first 32 bytes), verifier=hex(sha256(first 32)), KEK=last 32 bytes (AES-GCM). Field token: "g1.<b64u iv12>.<b64u ct+tag>" with AAD "<store>|<field>|<id>". Data keys: HKDF-SHA256(masterKey, salt="ghiras-alkhair", info="ghiras/aes-gcm/v1" | "ghiras/blind-index/v1"). Blind index: b64u(HMAC(kind+":"+normBI(kind,value)))[0..16 bytes].',
    push:'Worker /v1/push/key (VAPID public, auto-generated in server/vapid) · /v1/push/sub {session, kind:web|fcm, sub:{endpoint,keys}|{token}, types[]} · /v1/push/unsub {session,id} · /v1/notify {session, events:[{t:aid|sp|cr, oid, m?}]}. Clients emit events after a successful data push: aid (new aid record, _created==_hlc), sp (sponsorship status received, m=month), cr (orphan pending change request). Payloads carry no personal data.',
    tokenClaims:'Custom token (Worker): uid=user id · claims {org, role|"must", oid (orphan only), ep (session epoch; must equal sessions/{uid}.ep)}.'
  };
  writeFileSync(new URL('schema.json',import.meta.url),JSON.stringify({contractVersion:CONTRACT_VERSION,...out.schema,docs},null,2)+'\n');
  writeFileSync(new URL('vectors.json',import.meta.url),JSON.stringify({contractVersion:CONTRACT_VERSION,...out.vectors},null,2)+'\n');
  console.log('schema.json + vectors.json written (app',out.schema.appVersion+')');
});
