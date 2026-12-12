import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'


import {demo,website,schemeRequest,schemeRecords} from './tags.mjs'
import nfc from './wechat/miniprogram/nfc.js'
import sites from './wechat/miniprogram/sites.js'

import './check.mjs'
const record = b => {
  assert.equal(b[0],0xd1)
  assert.equal(b.length,b[1]+b[2]+3)
  return {type:Uint8Array.from(b.slice(3,4)).buffer,payload:Uint8Array.from(b.slice(4)).buffer}
}
const messages = id=>[record(demo(id))]
for (const {id} of sites) {
  const file = readFileSync('测试贴纸/'+id+'.ndef')
  assert.equal(nfc.identify([record(file)]),id)
  assert.equal(nfc.identify([{records:messages(id)}]),id)
  assert.throws(()=>website('https://example.cn',id))
}
assert.equal(nfc.identify([...messages('10364'),...messages('10365')]),'')
assert.equal(nfc.identify([]),'')
const urlRecord = record(website('https://example.cn','12345'))
assert.equal(nfc.identify([urlRecord]),'')
assert.equal(nfc.identify([urlRecord],'https://example.cn'),'12345')
assert.equal(nfc.identify([urlRecord],'https://other.cn'),'')
assert.equal(schemeRequest('test','12345').jump_wxa.query,'id=12345&from=nfc')
assert.ok(schemeRecords('weixin://dl/business/?t=test').includes('android.com:pkgcom.tencent.mm'))
let store,toast,cb,stops=0,def,platform='android',discoveryError
const adapter={onDiscovered(handler){cb=handler},offDiscovered(){cb=null},
  startDiscovery({fail}){if(discoveryError)fail(discoveryError)},stopDiscovery(){stops++}}
globalThis.wx={getDeviceInfo:()=>({platform}),getNFCAdapter:()=>adapter,pageScrollTo(){},
 getStorageSync:()=>structuredClone(store),setStorageSync(k,v){store=structuredClone(v)},showToast(p){toast=p.title}}
globalThis.Page = page=>{def=page}
await import('./wechat/miniprogram/pages/relay/index.js')
function open(query) {
 const p = {...def,data:structuredClone(def.data),setData(v){Object.assign(this.data,structuredClone(v))}}
 p.onLoad(query)
 return p
}
const event = view=>({currentTarget:{dataset:{view}}})
const p=open({})
p.scan()
const old=cb
cb({messages:messages('10365')})
assert.equal(p.data.site.name,'花样家园')
assert.equal(p.data.view,'detail')
assert.equal(stops,1)
old({messages:messages('10364')})
assert.equal(p.data.site.id,'10365')
p.go(event('care')); p.setData({name:'小雨',note:'换过水了'});p.save()
assert.equal(p.data.view,'saved')
assert.equal(p.data.rows[0].note,'换过水了')
p.go(event('care'));p.setData({note:'换过水了'});p.save()
assert.match(toast,/重复/)
p.go(event('build'));p.claim()
assert.equal(p.data.claimed,true)
assert.match(p.onShareAppMessage().path,/id=10365&from=share&page=build$/)
assert.equal(open({id:'10365'}).data.total,1)
assert.equal(open({id:'10364'}).data.total,0)
assert.equal(open({id:'10366'}).data.claimed,false)
assert.equal(open({id:'10365',from:'share',page:'build'}).data.view,'build')
p.claim();assert.equal(p.data.claimed,false)
p.openId('11111');assert.equal(p.data.view,'lookup')
p.scan();cb({messages:[urlRecord]});assert.match(toast,/未识别/)
p.scan();p.onHide();assert.equal(cb,null);assert.equal(p.data.waiting,false)
discoveryError={errCode:13001};p.scan();assert.match(toast,/打开手机 NFC/)
platform='ios';p.scan();assert.match(toast,/编号/)
p.setData({code:'10366'});p.enter();assert.equal(p.data.site.name,'青禾大学')
let query={id:'10366',from:'nfc'}
wx.getEnterOptionsSync=()=>({query:{...query}})
p.onShow();p.go(event('care'));p.onShow();assert.equal(p.data.view,'care')
query={id:'10365',from:'share',page:'build'}
p.onShow();assert.equal(p.data.site.id,'10365');assert.equal(p.data.view,'build')
console.log('通过：三张 NDEF 贴纸、域名限制、读卡回调模拟、取消、重复提交、换箱隔离、认领与分享、iPhone 编号入口、后台返回')
