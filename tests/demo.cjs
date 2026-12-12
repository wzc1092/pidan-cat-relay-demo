const {chromium}=require('playwright'),assert=require('node:assert/strict'),{pathToFileURL}=require('node:url'),path=require('node:path'),fs=require('node:fs')
const base=path.resolve(__dirname,'..')
;(async()=>{
 const browser=await chromium.launch({channel:'chrome',headless:true})
 try{
 const p=await browser.newPage({viewport:{width:390,height:844},deviceScaleFactor:1,acceptDownloads:true,offline:true})
 const errors=[]
 p.on('pageerror',e=>{console.log(e.message);errors.push(e.message)})
 p.setDefaultTimeout(3500)
 p.on('dialog',d=>d.accept())
 await p.addInitScript(()=>window.captureMode=true)
 await p.goto(pathToFileURL(process.argv[2]||path.join(base,'体验入口.html')).href)
 const go=async i=>{await p.locator('[data-go="'+i+'"]').last().click();await p.waitForSelector('[data-screen="'+i+'"]')}
 const act=async a=>p.locator('[data-act="'+a+'"]').last().click()
 const snap=async name=>{
   await p.evaluate(async()=>{await Promise.all([...document.images].map(x=>x.decode()));await document.fonts.ready})
   await p.screenshot({path:path.join(base,'screens',name+'.png')})
   if(process.env.BOARD_EXPORT)await require(process.env.BOARD_EXPORT)(p,name)
 }
 await snap('home');await go(43);await snap('nfc');await go(4);await snap('relay')
 await go(1);await snap('map')
 await p.locator('.scroll').evaluate(e=>e.scrollTop=410);assert.ok(await p.locator('.scroll').evaluate(e=>e.scrollTop>350))
 await go(2);await go(5);await snap('roll');await go(2);await go(3);await go(6);await snap('milk');await go(3);await go(1);await go(4)
 await go(29);await snap('calendar');await p.locator('.cal .mark:not(.selected)').first().click();await snap('day')
 await act('all');await snap('notes');await act('close');await go(4);await go(7);await snap('care')
 assert.equal(await p.locator('.options .emoji').count(),8)
 assert.equal(await p.locator('.options [aria-pressed=true]').innerText(),'换水')
 await act('mode1');await p.fill('#memo','扫掉门口的落叶，水碗也洗干净了。')
 const before=await p.evaluate(()=>balance())
 await snap('clean');await act('save');await snap('reward')
 const gift=await p.getByRole('dialog',{name:'接力完成'}).boundingBox()
 assert.ok(Math.abs(gift.y+gift.height/2-422)<2)
 assert.ok(await p.locator('.giftCat').evaluate(el=>el.naturalWidth>0))
 assert.equal(await p.locator('.earned b').textContent(),'+8')
 assert.equal(await p.evaluate(()=>balance()),before+8)
 await act('points');await snap('points');await act('ledger');await snap('ledger');await act('close')
 await act('redeem');await snap('redeem');await act('close');await act('pat')
 await go(4);await go(7);const upload=p.waitForEvent('filechooser');await act('photo');await(await upload).setFiles(path.join(base,'h5/public/water.jpg'));await p.getByText('更换照片',{exact:true}).waitFor()
 await act('save');await act('close');await snap('latest')
 assert.equal(await p.locator('.note .scrap').count(),await p.locator('.note').count())
 assert.equal(await p.locator('.scrap').first().evaluate(el=>getComputedStyle(el).objectFit),'fill');await go(4);await go(11);await snap('build');await go(36);await go(37);await go(40)
 await p.reload();await p.waitForSelector('article')
 assert.deepEqual(await p.evaluate(()=>[records.length,balance(),Object.keys(claims).length,atBox(0).length]),[2,before+13,1,114])
 console.log('Demo persistence, care, points, calendar, communities, local image and claim OK',before)
 const result=await p.evaluate(async()=>{
   let imgs=0,seconds=[],cut=[]
   for(const i of [...screens.keys(),44]){
     draw(i)
     if(i===10)continue
     await Promise.all([...document.images].map(a=>a.decode()));imgs+=document.images.length
     if(document.querySelector('.board')?.scrollWidth>390)cut.push(i)
     const v=document.querySelector('video');if(v){await v.play();seconds.push(v.duration);v.pause()}
   }
   return {imgs,seconds,cut,seed:mock.length,people:new Set(mock.map(x=>x.by)).size}
 })
 console.log(result);assert.equal(result.seed,336);assert.equal(result.seconds.length,3);assert.deepEqual(errors,[])
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1})
