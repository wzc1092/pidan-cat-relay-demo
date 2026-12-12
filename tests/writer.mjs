import assert from 'node:assert/strict'
import write from '../wechat/miniprogram/write-tag.js'
let cb,notice,connection,written=[]
const adapter={onDiscovered(fn){cb=fn},offDiscovered(){cb=null},startDiscovery(){},stopDiscovery(){},
 getNdef(){return {connect(o){connection=o.success},writeNdefMessage(o){written.push(o.texts);o.success()},close(){}}}}
const mock={getDeviceInfo:()=>({platform:'android'}),getNFCAdapter:()=>adapter}
const begin=()=>write(mock,'10364',m=>notice=m)
begin();cb({messages:[{records:[{}]}]});assert.match(notice,/取消/)
begin();cb({});assert.match(notice,/无法确认/)
let stop=begin();cb({messages:[]});stop();connection();assert.equal(written.length,0)
begin();const old=cb;cb({messages:[]});connection();old({messages:[]});assert.deepEqual(written,[['pidan:relay:demo:10364']])
assert.match(notice,/已写入/);console.log('NFC writer · empty / occupied / unknown / cancel / single write OK')
