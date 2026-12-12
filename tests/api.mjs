import {createDemo} from '../h5/server.mjs'
import assert from 'node:assert/strict'
const server=createDemo()
await new Promise(ok=>server.listen(0,'127.0.0.1',ok))
try{
 const call=async(path,data,status=200)=>{
  const r=await fetch('http://127.0.0.1:'+server.address().port+'/api/'+path,data?{method:'POST',headers:{'Content-Type':'application/json','Idempotency-Key':'demo-1'},body:JSON.stringify(data)}:{})
  assert.equal(r.status,status)
  return r.json()
 }
 assert.equal((await call('sites')).length,3)
 assert.equal((await call('events?nest=10365')).length,112)
 const before=await call('points'),row={nest:'10365',type:'hinge',points:900}
 assert.equal((await call('action',row,201)).action.points,6)
 assert.equal((await call('action',row)).duplicate,true)
 await call('action',{...row,note:'new'},409)
 await call('action',{...row,type:'wrong'},400)
 assert.equal((await call('points')).balance,before.balance+6)
 assert.equal((await call('claim',{site:1}))[1],'热心邻居')
 assert.equal((await call('state')).actions.length,1)
 console.log('API · sites/events/action/replay/conflict/points/claim/state OK')
}finally{server.close()}
