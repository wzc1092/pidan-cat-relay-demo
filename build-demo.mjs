import {readFileSync,writeFileSync} from 'node:fs'
import {fileURLToPath} from 'node:url'
process.chdir(fileURLToPath(new URL('.',import.meta.url)))
const src='h5/public/'
const assets={}
for (const name of ['tap','map','campus','courtyard','home','school','water','sesame','roll','milk'].map(x=>x+'.jpg').concat(['story0.mp4','story1.mp4','story2.mp4','kit.zip','guide.pdf'])) {
 const type={jpg:'image/jpeg',mp4:'video/mp4',pdf:'application/pdf',zip:'application/zip'}[name.split('.').pop()]
 assets[name]='data:'+type+';base64,'+readFileSync(src+name).toString('base64')
}
for(const name of ['gift',...Array.from({length:8},(_,i)=>'care'+i),...Array.from({length:5},(_,i)=>'paper'+i)]) {
 assets[name+'.png']='data:image/png;base64,'+readFileSync('wechat/miniprogram/img/'+name+'.png').toString('base64')
}
const ui=['wechat/miniprogram/demo.js',src+'界面.js',src+'board.js'].map(f=>readFileSync(f,'utf8')).join('\n;\n')
let html=readFileSync(src+'index.html','utf8')
html=html.replace('<link rel="stylesheet" href="board.css">',()=>'<style>'+readFileSync(src+'board.css','utf8')+'</style>')
const start=html.indexOf('<script>'),end=html.indexOf('<script>',start+8)
if(start<0 || end<0 || !html.includes('const bundle=window.pidanAssets'))throw Error('入口模板不匹配')
html=html.slice(0,start)+'<script>window.pidanAssets='+JSON.stringify(assets)+';\n'+ui+'</script>\n'+html.slice(end)
if (/<script\s+src=|<base\s+href=/i.test(html))throw Error('仍有外部脚本或路径依赖')
writeFileSync('体验入口.html',html)
console.log('体验入口.html',Buffer.byteLength(html),'bytes',Object.keys(assets).length,'项内嵌资源')
