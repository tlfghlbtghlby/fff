const http=require('http'),fs=require('fs'),path=require('path'),crypto=require('crypto'),{Client}=require('pg');
const SECRET='s'.repeat(40), WEB=path.join(__dirname,'../web');
const b64=o=>Buffer.from(JSON.stringify(o)).toString('base64url');
const jwt=p=>{const d=b64({alg:'HS256',typ:'JWT'})+'.'+b64({...p,exp:Math.floor(Date.now()/1000)+3600});return d+'.'+crypto.createHmac('sha256',SECRET).update(d).digest('base64url')};
const ANON=jwt({role:'anon'}), SERVICE=jwt({role:'service_role'});
const db=new Client({host:'/tmp/pg',port:5455,user:'postgres',database:'h'});db.connect();
const send=(res,s,o)=>{res.writeHead(s,{'content-type':'application/json','access-control-allow-origin':'*','access-control-allow-headers':'*','access-control-allow-methods':'*'});res.end(o===undefined?'':JSON.stringify(o))};
const csp=JSON.parse(fs.readFileSync(WEB+'/vercel.json')).headers[0].headers[0].value;
http.createServer(async(req,res)=>{
  const u=new URL(req.url,'http://x'),chunks=[];for await(const c of req)chunks.push(c);const raw=Buffer.concat(chunks);
  const body=()=>JSON.parse(raw.toString()||'{}');
  if(req.method==='OPTIONS')return send(res,200);
  if(u.pathname.startsWith('/rest/v1/')){
    const h={...req.headers,host:'localhost:3111'};delete h.connection;
    const p=http.request({port:3111,path:req.url.slice(8),method:req.method,headers:h},r=>{res.writeHead(r.statusCode,r.headers);r.pipe(res)});p.end(raw);return;}
  if(u.pathname==='/functions/v1/account'){
    const r=await fetch('http://localhost:8000',{method:req.method,headers:{authorization:req.headers.authorization||'','content-type':'application/json'},body:raw});
    return send(res,r.status,await r.json());}
  if(u.pathname==='/auth/v1/token'){
    const b=body();let row;
    if(u.searchParams.get('grant_type')==='password')row=(await db.query('select * from auth.users where email=$1 and password=$2 and email_confirmed_at is not null',[b.email,b.password])).rows[0];
    else row=(await db.query('select * from auth.users where id=$1',[b.refresh_token])).rows[0];
    if(!row)return send(res,400,{error:'invalid'});
    return send(res,200,{access_token:jwt({role:'authenticated',sub:row.id}),refresh_token:row.id,expires_at:Math.floor(Date.now()/1000)+3600,user:{id:row.id,email:row.email}});}
  if(u.pathname==='/auth/v1/logout')return send(res,204);
  if(u.pathname.startsWith('/auth/v1/admin/users')){
    const id=u.pathname.split('/')[5];
    try{
      if(req.method==='POST'){const b=body();const r=await db.query('insert into auth.users(email,password,email_confirmed_at) values($1,$2,now()) returning id,email',[b.email,b.password]);return send(res,200,r.rows[0]);}
      if(req.method==='PUT'){await db.query('update auth.users set password=$2 where id=$1',[id,body().password]);return send(res,200,{id});}
      if(req.method==='DELETE'){await db.query('delete from auth.users where id=$1',[id]);return send(res,200,{});}
    }catch(e){return send(res,422,{msg:'exists'})}
  }
  let p=u.pathname;
  if(p==='/config.js'){res.writeHead(200,{'content-type':'text/javascript'});return res.end(`window.CFG={url:location.origin,key:'${ANON}'};`)}
  if(p.endsWith('/'))p+='index.html';
  let f=path.join(WEB,path.normalize(p));
  if(!fs.existsSync(f)||fs.statSync(f).isDirectory()){ if(/^\/(b\/[^/]+|[a-z0-9][a-z0-9-]{2,29})$/.test(u.pathname))f=WEB+'/book.html';else return send(res,404,{}) }
  const t={'.js':'text/javascript','.css':'text/css','.html':'text/html; charset=utf-8','.json':'application/json','.png':'image/png'}[path.extname(f)];
  res.writeHead(200,{'content-type':t,'content-security-policy':csp.replace("connect-src","connect-src http://localhost:8787")});res.end(fs.readFileSync(f));
}).listen(8787);
fs.writeFileSync('env',`SUPABASE_URL=http://localhost:8787\nSUPABASE_ANON_KEY=${ANON}\nSUPABASE_SERVICE_ROLE_KEY=${SERVICE}\n`);
