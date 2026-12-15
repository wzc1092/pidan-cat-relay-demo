const palette=['#fff0b6','#d7eadf','#ffdecd','#e3e2fa','#d8eafa']
const people=Demo.neighbors,acts=Demo.options
const iconSvg=(content)=>'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64">'+content+'</svg>'
const uri=svg=>'data:image/svg+xml;charset=utf-8,'+encodeURIComponent(svg)
const grain=uri('<svg xmlns="http://www.w3.org/2000/svg" width="140" height="140"><filter id="n"><feTurbulence type="fractalNoise" baseFrequency=".76" numOctaves="3" stitchTiles="stitch"/></filter><path d="M0 0h140v140H0z" filter="url(#n)" opacity=".15"/></svg>')
function pet(i){
 const fur=['#e98946','#fff8e1','#416c69','#a98878','#ffb748','#f8f4e4'][i%6]
 const ears=['M11 30L9 8Q10 3 26 18H39Q55 3 56 9L53 32','M9 30Q-1 4 24 17H40Q64 3 55 33','M15 30Q0 -6 19 4L29 22H35L44 5Q63 -4 49 32'][i%3]
 return iconSvg('<circle cx="32" cy="32" r="32" fill="'+palette[(i+2)%5]+'"/><path d="'+ears+'" fill="'+fur+'"/><ellipse cx="32" cy="36" rx="24" ry="19" fill="'+fur+'"/><path fill="#fffbeb" d="M17 44Q22 35 32 38Q47 35 48 47Q32 60 17 44"/>'+(i%2?'<path d="M21 22l4 6m5-9 2 7m8-5-2 6" stroke="#623d31" stroke-width="3" stroke-linecap="round"/>':'')+'<g fill="#17372e"><ellipse cx="22" cy="34" rx="2.4" ry="3.3"/><ellipse cx="42" cy="34" rx="2.4" ry="3.3"/><path d="M28 40h8l-4 4Z"/></g><path d="M26 45q3 4 6-1 3 5 6 1" stroke="#17372e" stroke-width="1.5" fill="none"/><g fill="#f69b90"><ellipse cx="17" cy="40" rx="4" ry="2"/><ellipse cx="47" cy="40" rx="4" ry="2"/></g>')
}
const face=i=>'<img class="face" src="'+uri(pet(i))+'" alt="邻居头像">'
const esc=x=>String(x??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))
const button=(title,go,cls='pill')=>'<button class="'+cls+'" data-go="'+go+'">'+title+'</button>'
const action=(title,act,cls='pill')=>'<button class="'+cls+'" data-act="'+act+'">'+title+'</button>'
const photo=(id,cls='')=>'<img class="'+cls+'" data-pic="'+id+'" alt="'+['小区','校园','轻碰','猫箱地图','小橘','芝麻','花卷','奶盖'][id]+'">'
const modes=['water','clean','feed','watch','hinge','bedding','rain','repair']
const activity=r=>modes.includes(r.type)?acts[modes.indexOf(r.type)][0]:r.type
const score=r=>r.points??acts.find(a=>a[0]===activity(r))?.[1]??0
const ts=r=>typeof r.at==='number'?r.at:Date.parse(r.at)
const allRows=()=>[...records].sort((a,b)=>ts(b)-ts(a))
const atBox=j=>allRows().filter(r=>r.nest===numbers[j])
const myRows=()=>allRows().filter(r=>r.mine)
const balance=()=>myRows().reduce((s,r)=>s+score(r),archivedPoints)
const today=()=>Demo.day(Date.now())
const when=r=>(Demo.day(ts(r))===today()?'今天':Demo.day(ts(r)).slice(5))+' '+Demo.clock(ts(r))
const heading=(label,link)=>'<div class="heading row"><h1>'+label+'</h1>'+link+'</div>'
const label=()=>'<div class="row"><h3>'+places[k]+' <small>#'+numbers[k]+'</small></h3><small>'+desc[k]+'</small></div>'
const dock=html=>'<div class="dock">'+html+'</div>'
const wrap=(html,fade=false)=>'<div class="scroll'+(fade?' fade':'')+'">'+html+'</div>'
let mode=0,activeDate=today(),shownMonth=activeDate.slice(0,7),returnFrom=0,dayFilter='全部',reward=false
const medalNames=['清泉守护者','扫叶小能手','猫语翻译官','晴雨巡逻员','爪印收藏家','街角好邻居']
const stamps=['<path d="M32 6Q8 33 13 44Q32 69 51 44Q57 31 32 6" fill="#4f9cbd"/><path d="M20 39q0 7 8 9" fill="none" stroke="#fff" stroke-width="4" stroke-linecap="round"/>','<path d="M10 50Q2 14 55 8Q59 60 10 50" fill="#277162"/><path d="M8 55L43 21M23 40l-1-14m6 9 16 1" stroke="#ffe2a2" stroke-width="3"/>',pet(0).split('>')[0]?pet(0).replace(/^<svg[^>]+>|<\/svg>$/g,''):'','<path d="M32 9v43q0 11-10 2" stroke="#14392f" stroke-width="4" fill="none"/><path d="M5 34a27 22 0 0 1 54 0Q47 28 40 36Q31 28 23 36Q14 28 5 34" fill="#dd664b"/>','<g fill="#255649"><ellipse cx="32" cy="42" rx="17" ry="12"/><circle cx="12" cy="29" r="6"/><circle cx="25" cy="18" r="7"/><circle cx="41" cy="18" r="7"/><circle cx="53" cy="30" r="6"/></g>','<path d="M32 55Q-8 26 12 13Q23 7 32 20Q43 6 54 14Q70 29 32 55" fill="#ec7966"/>']
const art=(name,cls,alt='')=>'<img class="'+cls+'" alt="'+alt+'" src="'+asset(name+'.png')+'">'
const scrap=i=>art('paper'+(i%5),'scrap')
function paper(r,i,compact=false){
 const av=r.avatar??22,j=numbers.indexOf(r.nest),img=activity(r)==='观察'?[5,6,7][j]:activity(r)==='换水'?4:[0,2,1][j]
 const pic=r.photo?'<img role="button" tabindex="0" loading="lazy" class="snap" alt="本次照片" src="'+esc(r.photo)+'">':''
 return '<div class="note">'+scrap(i+j+5)+'<div class="row">'+face(av)+'<div class="grow"><b>'+esc(r.by)+'</b><div class="small">'+when(r)+'</div></div><span class="chip">'+esc(activity(r))+'</span></div><div class="row"><p class="grow">'+esc(r.note)+'</p>'+pic+'</div></div>'
}
function feed(rows,compact=false){return rows.length?rows.map((r,i)=>paper(r,i,compact)).join(''):'<div class="empty">给下一位邻居留张便签吧。<small>换过水、检查了门扇，或看见猫咪来过，都可以记在这里。</small></div>'}
function mapView(){
 return heading('猫箱地图',button('回到猫箱',route(4)))+'<div class="map">'+photo(3)+places.slice(0,3).map((p,j)=>'<button class="pin '+(j===k?'yellow':'')+'" style="left:'+ [24,50,78][j]+'%;top:'+ [32,70,22][j]+'%" data-go="'+(j===k?4+j:1+j)+'">0'+(j+1)+' '+p+'</button>').join('')+'<span class="chip" style="position:absolute;right:10px;bottom:9px">示意点位</span></div><div class="pad">'+label()+'<div class="row" style="margin-top:5px"><b>'+cats[k]+'</b><small>'+atBox(k).length+' 条接力　↓</small></div></div>'+wrap(feed(atBox(k),true),true)+dock(button('查看爱心接力',route(4),'cta')+'<a class="ghost" href="/create">新建猫窝</a>')
}
function homeDetail(home){
 const edit='<a class="pill" href="/create?edit='+home.number+'">编辑猫窝</a>'
 const controls=home.archived?'<p class="archived">这只猫窝已停用。旧贴纸已经失效，只有你能查看历史记录。</p>':
   '<div class="tools">'+(home.mine?edit+(home.placed?action('配 NFC 贴纸','tag'):''):'')+
   (home.placed?action('邀请朋友做猫窝','inviteBuild'):'')+'</div>'
 const rows=atBox(k)
 const latest=['water','feed'].map(type=>{
   const last=rows.find(r=>r.type===type)
   return last?'<small>最近'+activity(last)+'　'+when(last)+' · '+esc(last.by)+'</small>':''
 }).join('')
 const family=(home.cats||latest)?'<div class="family">'+
   (home.cats?'<strong>常来的猫咪</strong><p>'+esc(home.cats)+'</p>':'')+latest+'</div>':''
 const summary='<img class="homePhoto" alt="猫窝照片" src="'+esc(home.photo)+'">'+
   '<h2 class="homeTitle">'+esc(home.title)+'</h2><small>'+esc(home.area)+'　#'+home.number+'</small>'+
   (home.description?'<p class="homeText">'+esc(home.description)+'</p>':'')+family+controls
 const timeline=home.placed||home.archived?'<div class="row timeline"><h3>接力便签</h3>'+
   button('日历 · '+atBox(k).length+' 条 ›',route(29))+'</div>'+feed(atBox(k)):'<p>草稿只有自己可见。</p>'
 return heading('爱心接力','<a class="pill" href="/">全部猫窝</a>')+
   wrap(summary+timeline)+(home.archived?'':dock(home.placed?button('我来接力',route(7),'cta'):edit))
}
function inviteBuild(){
 const url=location.origin+'/create?guide=placement'
 sheet('来做一个猫窝吧',
   '<img class="buildHero" src="/static/guide/shade.webp" alt="橘猫从树荫下的猫窝旁经过，插画示意">'+
   '<p>找一个干净结实的泡沫箱，装上能从两边推开的猫门。先问问物业哪里能放，再选一块安静的干地。</p>'+
   '<input readonly class="tagUrl" aria-label="制作邀请" value="'+esc('来给楼下的猫做个窝吧！这里有摆放插画和能打印的纸条。'+url)+'">'+
   action('复制邀请','copyTag','cta')+'<a class="ghost buildLink" href="/create?guide=placement">我也做一个</a>'+
   '<small>只分享指南，不附带猫窝位置和试拍邀请码。</small>')
}
async function showTag(){
 const home=activeHome()
 try {
  const result=await api('homes/'+home.number+'/tag')
  if(activeHome()?.number!==home.number)return
  sheet('猫窝 '+home.number+' 的贴纸',
   '<p>用安卓写卡工具把这个网址写成一条 URL 记录。日常照料只要碰一下贴纸。</p>'+
   '<input readonly aria-label="贴纸网址" class="tagUrl" value="'+esc(result.url)+'">'+
   action('复制贴纸网址','copyTag','cta')+
   '<p>先读标签，核对格式、可用容量和可写状态。已有内容请确认能覆盖，保留可改写。写完再读一次，核对编号。</p>')
 } catch(e){msg(report(e))}
}
async function copyTag(el){
 const input=el.closest('.sheet').querySelector('.tagUrl')
 try{await navigator.clipboard.writeText(input.value);el.textContent='已复制'}
 catch{input.focus();input.select();el.textContent='已选中，长按复制'}
}
function detail(){
 if(activeHome())return homeDetail(activeHome())
 const ids=[[0,1],[2],[3]][k]
 const cards=ids.map(j=>'<button class="cat" data-go="'+(32+j)+'">'+photo(4+j)+'<span>'+bios[j][0]+' <small>档案 ›</small></span></button>').join('')
 return heading('爱心接力',button('返回地图',1+k))+wrap(label()+'<div class="catpair">'+cards+'</div><div class="row"><small>'+'示例档案 · 试拍组可见</small>'+button('▶ 猫咪故事',16+k,'chip')+'</div><div class="row" style="margin:20px 0"><h3>接力便签</h3>'+button('日历 · '+atBox(k).length+' 条 ›',route(29))+'</div>'+feed(atBox(k)))+dock(button('我来接力',route(7),'cta')+(activeHome()?'<a class="ghost" href="/">全部猫窝</a>':button('发起共建',11,'ghost')))
}
function formView(){
 return heading('接力打卡',button('返回',route(4)))+wrap(label()+'<div class="photo">'+(picked?'<img alt="待提交的照片">'+action('移除','remove','pill remove')+action('更换照片','photo'):action('＋ 添加照片','photo','pill empty-photo'))+'</div><div class="row"><h3>今天做了什么</h3><span class="chip">+'+acts[mode][1]+' 积分</span></div><div class="options">'+acts.map(([m],i)=>action(art('care'+i,'emoji')+m,'mode'+i,'pill '+(i===mode?'yellow':''))).join('')+'</div><div class="form">'+scrap(0)+'<div class="row">'+face(22)+'<input id="nick" maxlength="10" aria-label="昵称" value="'+esc(nickname)+'" placeholder="热心邻居"></div><textarea id="memo" maxlength="100" placeholder="给下一位邻居留句话" aria-label="留言">'+esc(draft ?? acts[mode][2])+'</textarea><div class="row"><small>组内共享 · 请避开人脸和住址</small><small id="count"></small></div></div>')+dock(action('保存接力记录','save','cta'))
}
function calendar(){
 const [y,m]=shownMonth.split('-').map(Number),off=(new Date(Date.UTC(y,m-1,1)).getUTCDay()+6)%7,len=new Date(Date.UTC(y,m,0)).getUTCDate()
 const group=atBox(k),has=new Set(group.map(r=>Demo.day(ts(r))))
 let days='<div></div>'.repeat(off)
 for(let d=1;d<=len;d++){
   const date=shownMonth+'-'+String(d).padStart(2,'0')
   days+='<button data-act="date'+date+'" class="'+(has.has(date)?'mark ':'')+(date===activeDate?'selected':'')+'" '+(date>today()?'disabled':'')+'>'+d+'</button>'
 }
 const hits=group.filter(r=>Demo.day(ts(r))===activeDate)
 return heading('接力日历',button('返回接力',route(4)))+wrap(label()+'<div class="row" style="margin-top:14px">'+action('‹','prev')+'<b>'+y+' 年 '+m+' 月</b>'+(shownMonth===today().slice(0,7)?action('今天','today'):action('›','next'))+'</div><div class="cal">'+[...'一二三四五六日'].map(x=>'<small>'+x+'</small>').join('')+days+'</div><div class="row" style="margin-bottom:20px"><h3>'+activeDate.slice(5).replace('-',' 月 ')+' 日 · '+hits.length+' 条</h3>'+action('全部记录','all')+'</div>'+feed(hits))+(activeHome()?.archived?'':dock(button('我来接力',route(7),'cta')))
}
function ledger(){
 return myRows().map(r=>'<div class="ledger">'+face(r.avatar??22)+'<div class="grow"><b>'+places[numbers.indexOf(r.nest)]+' · '+activity(r)+'</b><div class="small">#'+r.nest+'　'+when(r)+'</div></div><b>+'+score(r)+'</b></div>').join('')+
   (archivedPoints?'<p>已停用猫窝的历史积分　+'+archivedPoints+'</p>':'')
}
function points(){
 const mine=myRows(),sum=balance(),types=new Set(mine.map(activity))
 const earned=[types.has('换水'),types.has('清洁'),types.has('观察'),types.has('防雨检查'),mine.length>=5,new Set(mine.map(r=>r.nest)).size>=3]
 return heading('我的 pidan 积分',button('回到接力',route(4)))+wrap('<div class="row" style="margin-bottom:12px">'+action('积分明细　⌄','ledger')+'<small>试拍演示积分</small></div><div class="felt"><div class="row">'+face(22)+'<div class="grow"><b>'+esc(nickname)+'</b><div>'+Demo.level(sum)+'</div></div><div class="score">'+sum+'</div></div><div class="row" style="margin:14px 0"><span>照护 '+mine.length+' 次</span><span>勋章 '+earned.filter(Boolean).length+' / 6</span></div><div class="medals">'+medalNames.map((name,i)=>'<div class="medal"><div class="patch" style="background:'+['#ffe180','#f5bea9','#c8e1cb','#a7d7ed','#f8db88','#e7dbfc'][i]+';opacity:'+(earned[i]?1:.45)+'">'+iconSvg(stamps[i])+'</div>'+name+'</div>').join('')+'</div></div><small>积分仅供演示，不能兑换。</small>')+dock(button('回到猫箱',route(4),'cta'))
}
function latest(){
 return heading('最新接力',button('日历',route(29)))+wrap(label()+'<div style="height:17px"></div>'+feed(atBox(k)))+dock(button('查看爱心接力',route(4),'cta')+(activeHome()?'<a class="ghost" href="/">全部猫窝</a>':button('发起共建',11,'ghost')))
}
function sheet(title,body,gift=false){
 const old=root.querySelector('.shade');if(old)old.remove()
 const layer=document.createElement('div')
 layer.className=gift?'shade celebration':'shade'
 layer.innerHTML='<section class="sheet" role="dialog" aria-label="'+title+'" aria-modal="true"><div class="row"><h2>'+title+'</h2><button class="close" aria-label="关闭" data-act="close">×</button></div>'+body+'</section>'
 if(gift&&!window.captureMode&&!matchMedia('(prefers-reduced-motion: reduce)').matches){
  for(let j=0;j<26;j++){
   const strip=document.createElement('i')
   strip.style.cssText='left:'+((j*37)%100)+'%;background:'+['#ffc637','#ff845e','#69cca1','#aea0ff'][j%4]
   layer.append(strip)
   strip.animate([{transform:'translate(0,-10px)'},{transform:'translate('+Math.sin(j)*58+'px,90vh) rotate('+(360+57*j)+'deg)',opacity:0}],{duration:1150+j%7*133,delay:j%5*55,fill:'both'}).onfinish=()=>strip.remove()
  }
 }
 root.querySelector('.board').append(layer)
 layer.onclick=e=>{if(e.target===layer)layer.remove()}
 fillPics(layer)
}
function fillPics(el){el.querySelectorAll('img[data-pic]').forEach(n=>n.src=photos[+n.dataset.pic])}
function openReward(){
 const plus=score(lastSaved)
 sheet('接力完成',art('gift','giftCat','戴墨镜的小橘从礼盒里探出头')+
  '<div class="earned">获得 <b>+'+plus+'</b> pidan 积分</div><div class="where">'+places[k]+' · '+activity(lastSaved)+'　累计 '+balance()+' 分</div>'+
  action('查看我的积分','points','cta')+action('查看新便签','close','ghost')+
  '<div class="small">演示积分，不能实际抵扣</div>',true)
}
function handleAction(a,el){
 if(a==='close')el.closest('.shade').remove()
 if(a==='points')jump(44)
 if(a==='ledger')sheet('积分明细',ledger()||'<p>完成第一次打卡后，积分会显示在这里。</p>')
 if(a==='all')sheet('全部接力','<div style="height:17px"></div>'+feed(atBox(k)))
 if(a.startsWith('mode')){mode=+a.slice(4);draw(idx)}
 if(a==='save')saveCare()
 if(a==='remove'){picked='';draw(idx)}
 if(a==='photo')pickPhoto()
 if(a==='refresh')refresh(true)
 if(a==='claim')claimTask()
 if(a==='tag')showTag()
 if(a==='copyTag')copyTag(el)
 if(a==='inviteBuild')inviteBuild()
 if(a.startsWith('date')||['next','prev','today'].includes(a)){
  if(a.startsWith('date'))activeDate=a.slice(4)
  else if(a==='today')activeDate=today()
  else{const [y,m]=shownMonth.split('-').map(Number);activeDate=new Date(Date.UTC(y,m-1+(a==='prev'?-1:1),1)).toISOString().slice(0,10)}
  shownMonth=activeDate.slice(0,7);draw(idx)
 }
}
function board(i){
 const screen=i>=1&&i<=3?mapView:i>=4&&i<=6?detail:(i>=7&&i<=9||i>=19&&i<=21)?formView:i>=22&&i<=24?latest:i>=29&&i<=31?calendar:i===44?points:i===11?buildView:null
 if(!screen)return false
 const b=document.createElement('section');b.className='board';b.dataset.screen=i
 if(window.captureMode)b.classList.add('still')
 b.style.setProperty('--grain','url("'+grain+'")')
 b.innerHTML='<div class="bar">'+'<a class="logo" href="/">pidan</a>'+'<strong>猫为先公益计划 · 试拍</strong>'+action(balance()+' 积分','points','chip yellow')+'</div>'+screen()
 root.replaceChildren(b);fillPics(b)
 b.onclick=e=>{if(e.target.matches('img.snap')){sheet('接力照片','<img class="big" alt="接力照片" src="'+esc(e.target.src)+'">');return}const btn=e.target.closest('button');if(!btn)return;if(btn.dataset.go!==undefined)jump(+btn.dataset.go);else if(btn.dataset.act)handleAction(btn.dataset.act,btn)}
 if(screen===formView){
  const nick=b.querySelector('#nick'),memo=b.querySelector('#memo')
  b.querySelectorAll('.options button').forEach((el,i)=>el.setAttribute('aria-pressed',String(i===mode)))
  b.querySelector('#count').textContent=memo.value.length+' / 100';nick.oninput=()=>nickname=nick.value;memo.oninput=()=>{draft=memo.value;b.querySelector('#count').textContent=draft.length+' / 100'}
  if(picked)b.querySelector('.photo img').src=picked
 }
 if([detail,latest,mapView].includes(screen)){
  b.querySelector('.heading').insertAdjacentHTML('beforeend',action('刷新','refresh','refresh'))
 }
 if(reward&&screen===latest){reward=false;openReward()}
 return true
}
