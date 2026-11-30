// تحميل index.html في Chromium دون شبكة خارجية (مشترك بين gen وverify)
import {chromium} from 'playwright';
import {createServer} from 'node:http';
import {readFileSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
const ROOT=fileURLToPath(new URL('..',import.meta.url));
export async function withPage(fn){
  const srv=createServer((q,r)=>{const f=q.url.split('?')[0]==='/'?'/index.html':q.url.split('?')[0];try{const b=readFileSync(ROOT+f);r.writeHead(200,{'Content-Type':f.endsWith('.html')?'text/html; charset=utf-8':f.endsWith('.js')?'text/javascript':'application/octet-stream'});r.end(b)}catch{r.writeHead(404);r.end()}}).listen(0,'127.0.0.1');
  await new Promise(r=>srv.once('listening',r));
  const br=await chromium.launch(process.env.CHROMIUM_PATH?{executablePath:process.env.CHROMIUM_PATH}:{});
  try{
    const ctx=await br.newContext();await ctx.route('**/*',r=>/127\.0\.0\.1/.test(r.request().url())?r.continue():r.abort());
    const pg=await ctx.newPage();const errs=[];pg.on('pageerror',e=>errs.push(String(e)));
    await pg.goto(`http://127.0.0.1:${srv.address().port}/index.html`);await pg.waitForFunction(()=>typeof APP_VERSION==='string');
    return await fn(pg,errs);
  }finally{await br.close();srv.close()}
}
