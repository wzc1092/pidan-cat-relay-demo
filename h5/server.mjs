// Optional local integration fixture. No account, no disk storage, no external requests.
import {createServer} from 'node:http'
import {readFileSync} from 'node:fs'
import {resolve} from 'node:path'
import {fileURLToPath} from 'node:url'
import sites from '../wechat/miniprogram/sites.js'
import demo from '../wechat/miniprogram/demo.js'
const codes=['water','clean','feed','watch','hinge','bedding','rain','repair']
export function createDemo(){
 const actions=[],claims={},seed=demo.examples(),keys=new Map()
 const html=readFileSync(new URL('../体验入口.html',import.meta.url),'utf8').replace('online=false','online=true')
 return createServer(async(req,res)=>{
  const url=new URL(req.url,'http://localhost'),p=url.pathname
  const send=(data,status=200)=>{res.writeHead(status,{'Content-Type':'application/json; charset=utf-8','Cache-Control':'no-store'});res.end(JSON.stringify(data))}
  if(!/^127\.0\.0\.1:\d+$/.test(req.headers.host)||req.headers.origin&&req.headers.origin!=='http://'+req.headers.host)return send({error:'local_only'},403)
  if(req.method==='GET'){
   if(['/','/map','/build',...sites.map(s=>'/nest/'+s.id)].includes(p)){
    res.writeHead(200,{'Content-Type':'text/html; charset=utf-8','Cache-Control':'no-store'});return res.end(html)
   }
   if(p==='/api/sites')return send(sites)
   if(p==='/api/state')return send({actions,claims})
   const rows=actions.concat(seed)
   if(p==='/api/events'){
    const nest=url.searchParams.get('nest'),day=url.searchParams.get('date')
    if(!sites.some(s=>s.id===nest)||day&&!/^\d{4}-\d\d-\d\d$/.test(day))return send({error:'query'},400)
    return send(rows.filter(r=>r.nest===nest&&(!day||demo.day(r.at)===day)))
   }
   if(p==='/api/points'){
    const ledger=rows.filter(r=>r.mine),balance=ledger.reduce((n,r)=>n+r.points,0)
    return send({ledger,balance,level:demo.level(balance),previewFen:Math.min(balance,3900)})
   }
  }
  if(req.method!=='POST'||!['/api/claim','/api/action'].includes(p))return send({error:'not_found'},404)
  if(!/^application\/json\b/i.test(req.headers['content-type']||''))return send({error:'json_only'},415)
  let body='',data
  req.setEncoding('utf8')
  for await(const chunk of req){body+=chunk;if(body.length>900000)return send({error:'too_large'},413)}
  try{data=JSON.parse(body)}catch{return send({error:'invalid_json'},400)}
  if(!data||typeof data!=='object'||(data.by!=null&&typeof data.by!=='string'))return send({error:'invalid_body'},400)
  const by=data.by?.trim().slice(0,12)||'热心邻居'
  if(p==='/api/claim'){
   if(!Number.isInteger(data.site)||!sites[data.site])return send({error:'site'},400)
   claims[data.site] ||= by
   return send(claims)
  }
  const {nest,type,photo='',note=''}=data,action=demo.options[codes.indexOf(type)]
  if(!sites.some(s=>s.id===nest)||!action||typeof note!=='string'||note.length>100||typeof photo!=='string'||photo&&!/^data:image\/jpeg;base64,[a-zA-Z0-9+/=]+$/.test(photo))return send({error:'fields'},400)
  const key=req.headers['idempotency-key']
  if(key&&keys.has(key))return keys.get(key).body===body?send({duplicate:true,action:keys.get(key).row}):send({error:'key_conflict'},409)
  const at=Date.now(),message=note.trim()||action[2]
  const same=actions.find(r=>r.nest===nest&&r.type===type&&r.by===by&&r.note===message&&at-r.at<60000)
  if(same)return send({duplicate:true,action:same})
  const row={nest,type,at,by,note:message,photo,avatar:22,points:action[1],mine:true,seed:false}
  actions.unshift(row)
  if(key)keys.set(key,{body,row})
  send({duplicate:false,action:row},201)
 })
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
 createDemo().listen(4173,'127.0.0.1',()=>console.log('http://127.0.0.1:4173/map'))
}
