// يتحقق أن index.html ما زال يطابق متجهات العقد. أي فشل = تغيير في الصيغة كسر التوافق مع الأندرويد والبيانات المخزنة.
import {readFileSync} from 'node:fs';
import {withPage} from './_page.mjs';
const V=JSON.parse(readFileSync(new URL('vectors.json',import.meta.url),'utf8'));
const res=await withPage(async(pg,errs)=>{
  const r=await pg.evaluate(async V=>{
    const te=new TextEncoder(),fails=[];let n=0;
    const ok=(c,m)=>{n++;if(!c)fails.push(m)};
    const unhex=h=>new Uint8Array((h.match(/../g)||[]).map(x=>parseInt(x,16)));
    for(const x of V.b64u){ok(b64u.enc(unhex(x.hex))===x.b64u,'b64u.enc '+x.hex);ok([...b64u.dec(x.b64u)].map(b=>b.toString(16).padStart(2,'0')).join('')===x.hex,'b64u.dec '+x.b64u)}
    for(const x of V.passKeys){
      const r=await Sec.passKeys(x.password,b64u.dec(x.saltB64u),x.iterations);
      ok(r.auth===x.auth,'passKeys.auth '+x.password);ok(r.verifier===x.verifier,'passKeys.verifier '+x.password);
      let pt=null;try{pt=new TextDecoder().decode(await Sec.decBytes(r.kek,x.wrapToken,x.wrapAad))}catch{}ok(pt===x.wrapPlain,'passKeys.unwrap '+x.password);
    }
    const keys=await Sec.derive(b64u.dec(V.hkdf.masterB64u));
    for(const f of V.hkdf.fields){let pt=null;try{pt=await Sec.dec(keys.aes,f.token,f.aad)}catch{}ok(pt===f.plain,'hkdf.dec '+f.aad)}
    for(const b of V.hkdf.blind)ok(await Sec.blind(keys.hmac,b.kind,b.value)===b.index,'blind '+b.kind+':'+b.value);
    for(const x of V.normalizeAr)ok(normalizeAr(x.in)===x.out,'normalizeAr '+x.in);
    for(const x of V.normBI)ok(normBI(x.kind,x.in)===x.out,'normBI '+x.in);
    for(const x of V.nidValid)ok(nidValid(x.in)===x.out,'nidValid '+x.in);
    for(const x of V.kidField)ok(kidField(x.store,x.id)===x.field,'kidField '+x.id);
    for(const x of V.monthName)ok(monthName(x.in)===x.out,'monthName '+x.in);
    for(const x of V.verCmp)ok(verCmp(x.a,x.b)===x.out,'verCmp '+x.a+' '+x.b);
    for(const x of V.sniffImage)ok(sniffImage(unhex(x.hex))===x.out,'sniffImage '+x.out);
    for(const x of V.canPush)ok(!!canPush(x.role,x.store,x.id)===x.out,`canPush ${x.role} ${x.store} ${x.id}`);
    const o=V.hlc.order;ok(o.every((h,i)=>!i||h>o[i-1]),'hlc order');
    return{n,fails};
  },V);
  return{...r,errs};
});
console.log(`contract v${V.contractVersion}: ${res.n-res.fails.length}/${res.n} vectors pass`);
for(const f of res.fails)console.log('FAIL',f);
for(const e of res.errs)console.log('PAGE ERROR',e);
process.exit(res.fails.length||res.errs.length?1:0);
