import {spawnSync} from 'node:child_process'
import {join} from 'node:path'
import {fileURLToPath} from 'node:url'
import {statSync,readdirSync} from 'node:fs'
const cwd=fileURLToPath(new URL('./wechat/miniprogram/',import.meta.url))
const dir=join(process.env.WX_DEVTOOLS || 'C:/Program Files (x86)/Tencent/微信web开发者工具','resources/app.asar.unpacked/node_modules/wcc-exec')
for (const [tool,ext] of [['wcc','wxml'],['wcsc','wxss']]) {
 const run=spawnSync(join(dir,tool+'.exe'),['./pages/relay/index.'+ext,'./pages/write/index.'+ext],{cwd,windowsHide:true})
 if (run.error) throw run.error
 if (run.status !== 0 || !run.stdout.length) throw Error(run.stderr.toString() + run.stdout.toString().slice(0,400))
 console.log(tool,run.status,run.stdout.length,'bytes')
}
let size=0
for(const path of readdirSync(cwd,{recursive:true})) {
 const f=statSync(join(cwd,path))
 if(f.isFile()) size+=f.size
}
console.log('本地源码与素材总字节',size)

