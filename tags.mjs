import {writeFileSync,mkdirSync} from 'node:fs'
import {fileURLToPath} from 'node:url'
import {resolve} from 'node:path'
import {tagUrl} from './china.ts'
import sites from './wechat/miniprogram/sites.js'
import nfc from './wechat/miniprogram/nfc.js'

// 输出标准 NDEF 消息，不含具体芯片的 TLV、锁定位或密码。
function record(flags,type,payload) {
  if (payload.length>255) throw Error('消息过长，请检查地址')
  return Buffer.concat([Buffer.from([flags,type.length,payload.length]),Buffer.from(type),payload])
}
export function demo(id) {
  if (!sites.some(s=>s.id===id)) throw Error('未收录的测试点')
  return record(0xd1,'T',Buffer.concat([Buffer.from([2]),Buffer.from('en'+nfc.textFor(id))]))
}
export function website(origin,id) {
  const link=tagUrl(origin,id)
  if (sites.some(s=>s.id===id)) throw Error('禁止把示例猫箱编号当正式标签')
  return record(0xd1,'U',Buffer.concat([Buffer.from([4]),Buffer.from(link.slice(8))]))
}
export function schemeRequest(modelId,id) {
  if (!modelId || !/^\d{5,12}$/.test(id) || sites.some(s=>s.id===id)) throw Error('需要审核通过的设备型号和正式猫箱编号')
  return {model_id:modelId,jump_wxa:{path:'pages/relay/index',query:'id='+id+'&from=nfc',env_version:'release'}}
}
// 仅接受经微信接口返回的 openlink，本程序不申请权限、不调用收费接口。
export function schemeRecords(openlink) {
  if(!/^weixin:\/\/dl\/business\/\?t=[a-zA-Z0-9_-]+$/.test(openlink)) throw Error('请核对微信返回的 NFC Scheme')
  return Buffer.concat([record(0x91,'U',Buffer.concat([Buffer.from([0]),Buffer.from(openlink)])),
    record(0x54,'android.com:pkg',Buffer.from('com.tencent.mm'))])
}
if (process.argv[1] && resolve(process.argv[1])===fileURLToPath(import.meta.url)) {
  mkdirSync('测试贴纸',{recursive:true})
  for(const s of sites) {
    const b=demo(s.id)
    writeFileSync('测试贴纸/'+s.id+'.ndef',b)
    console.log(s.name,nfc.textFor(s.id),b.length+' bytes')
  }
}
