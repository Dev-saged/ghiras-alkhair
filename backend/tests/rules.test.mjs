// اختبارات قواعد Firestore على المحاكي: cd backend && npm i && npm run test:rules
import {readFileSync} from 'node:fs';
import {initializeTestEnvironment,assertSucceeds,assertFails} from '@firebase/rules-unit-testing';
import {doc,getDoc,setDoc,updateDoc,serverTimestamp} from 'firebase/firestore';

const O='ghras',P='demo-ghiras';
const env=await initializeTestEnvironment({projectId:P,firestore:{rules:readFileSync(new URL('../firestore.rules',import.meta.url),'utf8'),host:'127.0.0.1',port:8080}});
const users={admin:'u-admin-0001',officer:'u-officer-01',accountant:'u-acct-00001',viewer:'u-viewer-001',orphan:'u-orphan-001'};
await env.withSecurityRulesDisabled(async c=>{
  const db=c.firestore();
  for(const uid of Object.values(users))await setDoc(doc(db,`orgs/${O}/sessions/${uid}`),{ep:1});
  await setDoc(doc(db,`orgs/${O}/meta/pulse`),{orphans:1});
  await setDoc(doc(db,`orgs/${O}/orphans/oid-1`),{o:'{}',oid:'oid-1'});
  await setDoc(doc(db,`orgs/${O}/orphans/oid-2`),{o:'{}',oid:'oid-2'});
});
const as=(role,ep=1)=>env.authenticatedContext(users[role],{org:O,role,oid:role==='orphan'?'oid-1':'',ep}).firestore();
let pass=0,fail=0;
async function t(name,fn){try{await fn();pass++;console.log('ok  ',name)}catch(e){fail++;console.log('FAIL',name,'—',e.message)}}
const auditRow=(uid,id='0000000aa.0000.n1')=>({d:'{"x":1}',h:id,u:uid,ts:serverTimestamp()});

await t('audit: officer writes own row',()=>assertSucceeds(setDoc(doc(as('officer'),`orgs/${O}/audit/0000000aa.0000.n1`),auditRow(users.officer))));
await t('audit: officer cannot forge another uid',()=>assertFails(setDoc(doc(as('officer'),`orgs/${O}/audit/0000000ab.0000.n1`),auditRow(users.admin,'0000000ab.0000.n1'))));
await t('audit: missing u rejected',()=>assertFails(setDoc(doc(as('officer'),`orgs/${O}/audit/0000000ac.0000.n1`),{d:'{}',h:'0000000ac.0000.n1',ts:serverTimestamp()})));
await t('audit: viewer cannot write',()=>assertFails(setDoc(doc(as('viewer'),`orgs/${O}/audit/0000000ad.0000.n1`),auditRow(users.viewer,'0000000ad.0000.n1'))));
await t('audit: only admin reads',async()=>{await assertFails(getDoc(doc(as('officer'),`orgs/${O}/audit/0000000aa.0000.n1`)));await assertSucceeds(getDoc(doc(as('admin'),`orgs/${O}/audit/0000000aa.0000.n1`)))});
await t('audit: retry same row ok, altered row rejected',async()=>{
  const db=as('officer'),r=doc(db,`orgs/${O}/audit/0000000aa.0000.n1`);
  await assertSucceeds(setDoc(r,auditRow(users.officer)));
  await assertFails(setDoc(r,{...auditRow(users.officer),d:'{"x":2}'}));
});
await t('meta/app: admin writes minClient',()=>assertSucceeds(setDoc(doc(as('admin'),`orgs/${O}/meta/app`),{min:'1.7.0'})));
await t('meta/app: officer cannot',()=>assertFails(setDoc(doc(as('officer'),`orgs/${O}/meta/app`),{min:'9.9.9'})));
await t('meta/app: everyone reads',()=>assertSucceeds(getDoc(doc(as('orphan'),`orgs/${O}/meta/app`))));
await t('meta/other: nobody writes',()=>assertFails(setDoc(doc(as('admin'),`orgs/${O}/meta/keycheck`),{d:'x'})));
await t('orphans: orphan reads own only',async()=>{await assertSucceeds(getDoc(doc(as('orphan'),`orgs/${O}/orphans/oid-1`)));await assertFails(getDoc(doc(as('orphan'),`orgs/${O}/orphans/oid-2`)))});
await t('orphans: viewer cannot write',()=>assertFails(updateDoc(doc(as('viewer'),`orgs/${O}/orphans/oid-1`),{o:'x'})));
await t('session ended: stale ep rejected',()=>assertFails(getDoc(doc(as('officer',0),`orgs/${O}/orphans/oid-1`))));
await t('creds: unreachable',()=>assertFails(getDoc(doc(as('admin'),`orgs/${O}/creds/${users.admin}`))));
await env.cleanup();
console.log(`\n${pass} passed, ${fail} failed`);process.exit(fail?1:0);
