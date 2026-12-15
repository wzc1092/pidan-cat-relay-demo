'use strict'
const root = document.querySelector('main')
const asset = name => '/static/' + name
const photos = ['courtyard','campus','tap','map','water','sesame','roll','milk'].map(n=>asset(n+'.jpg'))
const requestedNumber = location.pathname.split('/').pop()
const showSaved = new URLSearchParams(location.search).has('saved')
const homes = new Map()
let archivedPoints=0
let initial = numbers.indexOf(requestedNumber)
// The three existing sample routes share their screens with all member-created homes.
function route(base) { return base + (k < 3 ? k : 0) }
function loadHomes(list,carry) {
  archivedPoints=carry||0
  homes.clear()
  for (const home of list) {
    if (!numbers.includes(home.number)) numbers.push(home.number)
    homes.set(home.number, home)
    const index = numbers.indexOf(home.number)
    places[index] = esc(home.title)
    desc[index] = esc(home.area)
  }
}
function activeHome() { return homes.get(numbers[k]) }

let k=initial, idx=4+k, records=[], claims={}, lastSaved, busy=false, uploading=false
let nickname='热心邻居', draft=null, picked='', toastTimer, submission, refreshId=0, ready=false
try { nickname=localStorage.getItem('relayDisplay') || nickname } catch {}
if (location.hash || location.search) history.replaceState(null, '', location.pathname)

function msg(message) {
  const box=document.querySelector('aside')
  box.textContent=message
  box.hidden=false
  clearTimeout(toastTimer)
  toastTimer=setTimeout(()=>box.hidden=true,3000)
}

async function api(path, body) {
  const controller=new AbortController()
  const timeout=setTimeout(()=>controller.abort(),18000)
  try {
    const response=await fetch('/api/'+path, {
      signal:controller.signal, cache:'no-store',
      ...(body ? {method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)} : {})
    })
    if(!response.ok) {
      const hint={400:'请检查昵称、留言和照片。',401:'请刷新页面，重新加入试拍。',
        403:'请使用有效的试拍链接。',409:'记录已变动，请刷新后重试。',413:'照片太大，请换一张。',
        429:'操作太频繁，请稍后再试。',507:'试拍记录已满，请联系发起人。'}
      throw new Error(hint[response.status]||'暂时无法同步，请稍后再试。')
    }
    return await response.json()
  } finally {clearTimeout(timeout)}
}
const report=e=>e.name==='AbortError'||e instanceof TypeError?'网络暂时不可用，请重试。':e.message
function buildView(){
  const task=['打印一扇备用猫门','准备一只干净的泡沫箱','一起检查门扇与防雨'][k]
  const item=claims[numbers[k]]
  const control=(!item||item.mine)?action(item?'撤回认领':'认领任务','claim','pill yellow'):''
  return heading('一起做猫箱',button('返回',4+k))+wrap('<a class="cta" href="/create">我已做好，上传自己的猫窝</a>'+label()+
    '<div class="card"><strong>'+task+'</strong><p>'+(item?esc(item.by)+' 已认领':'等待一位邻居接力')+'</p>'+control+'</div>'+
    '<div class="card"><strong>给伙伴看这只猫箱</strong><p>手机碰一下贴纸，或输入猫屋编号。参加试拍的伙伴请向负责人领取邀请。</p></div>')+
    dock(button('查看爱心接力',4+k,'cta'))
}
async function claimTask(){
  if(busy)return
  busy=true
  const nest=numbers[k]
  try{
    await api('claim',{nest,by:nickname.trim()||'热心邻居',withdraw:!!claims[nest]?.mine})
    await refresh(false,true)
  }catch(e){msg(report(e));await refresh(false,true)}finally{busy=false}
}
function draw(i){
  idx=i
  board(i)
}
function jump(i){
  if(busy||uploading)return
  if(i>=32&&i<=35){
    const [name,breed,when,story,pic]=bios[i-32]
    sheet(name,photo(pic,'big')+'<p>'+breed+' · '+when+'</p><p>'+story+'</p>')
    return
  }
  if(i>=16&&i<=18){
    sheet('猫咪故事','<video controls playsinline preload="metadata" src="'+asset('story'+k+'.mp4')+'"></video>')
    return
  }
  if(!activeHome() && i>=1&&i<=3)k=i-1
  if(!activeHome() && i>=4&&i<=6)k=i-4
  if(i>=7&&i<=9){mode=0;draft=null;picked='';submission=null}
  if(i>=29&&i<=31){activeDate=today();shownMonth=activeDate.slice(0,7)}
  history.pushState({i,k},'','/nest/'+numbers[k])
  draw(i)
  if(i>=1&&i<=6||i===11)refresh()
}
onpopstate=event=>{
  if(!ready)return
  k=event.state?.k??initial
  draw(event.state?.i??route(4))
  refresh()
}
function pickPhoto(){
  const input=document.createElement('input')
  input.type='file'
  input.accept='image/*'
  input.onchange=async()=>{
    const selected=input.files?.[0]
    if(!selected)return
    uploading=true
    try{
      picked=await preparePhoto(selected)
      draw(idx)
    }catch{msg('照片无法打开，请换一张相册图片。')}
    finally{uploading=false}
  }
  input.click()
}

async function saveCare(){
  if(busy||uploading)return
  const by=nickname.trim()||'热心邻居'
  const payload={nest:numbers[k],type:modes[mode],note:draft?.trim()||acts[mode][2],photo:picked,by}
  const signature=JSON.stringify(payload)
  if(submission?.signature!==signature)submission={signature,op:crypto.randomUUID()}
  const btn=root.querySelector('[data-act="save"]')
  btn.disabled=true
  btn.textContent='正在保存…'
  busy=true
  ++refreshId
  const submittedScreen=idx
  try{
    const result=await api('action',{...payload,op:submission.op})
    const state=await api('state')
    loadHomes(state.homes,state.archivedPoints)
    if(k>=3&&!activeHome()){location.replace('/');return}
    records=state.actions
    claims=state.claims
    lastSaved=records.find(r=>r.id===result.id)
    try{localStorage.setItem('relayDisplay',by)}catch{}
    nickname=by
    picked='';draft=null;submission=null
    if(idx!==submittedScreen||numbers[k]!==payload.nest){msg('已保存接力记录');return}
    reward=!result.duplicate && !!lastSaved && lastSaved.points>0
    history.replaceState({i:route(22),k},'','/nest/'+numbers[k])
    draw(route(22))
    if(result.duplicate)msg('刚刚已记录，没有重复计分。')
    else if(result.points===0)msg('便签已保存。十分钟内同一项照料只计一次分。')
  }catch(e){msg(report(e))}
  finally{busy=false;btn.disabled=false;btn.textContent='保存接力记录'}
}

async function refresh(manual=false,force=false){
  if(!force&&(busy||!ready||document.hidden||idx>=7&&idx<=9))return
  const id=++refreshId
  try{
    const data=await api('state')
    if(id!==refreshId || !force&&busy)return
    const revision=activeHome()?.revision
    loadHomes(data.homes,data.archivedPoints)
    if(k>=3&&!activeHome()){location.replace('/');return}
    if(activeHome()?.archived && revision!==activeHome().revision){location.reload();return}
    const changed=revision!==activeHome()?.revision||records.length!==data.actions.length||records[0]?.id!==data.actions[0]?.id||JSON.stringify(claims)!==JSON.stringify(data.claims)
    if(root.querySelector('.shade')||idx>=7&&idx<=9)return
    if(changed||force||manual){
      const scroll=root.querySelector('.scroll')?.scrollTop||0
      records=data.actions
      claims=data.claims
      draw(idx)
      if(!manual&&scroll>30)root.querySelector('.scroll')?.scrollTo(0,scroll)
    }
    if(manual){root.querySelector('.scroll')?.scrollTo(0,0);msg('已同步最新记录')}
  }catch(e){if(manual||force)msg(report(e))}
}

async function start(){
  try{
    const data=await api('state')
    records=data.actions
    claims=data.claims
    loadHomes(data.homes,data.archivedPoints)
    initial=numbers.indexOf(requestedNumber)
    if(initial<0) { location.replace('/'); return }
    k=initial
    idx=route(4)
    ready=true
    history.replaceState({i:idx,k},'',location.pathname)
    draw(idx)
    if(showSaved && activeHome()?.mine)msg('猫窝已保存，编号 '+numbers[k])
  }catch(e){
    root.innerHTML='<section class="intro"><b>pidan</b><h1>爱心接力</h1><p></p><button>重新连接</button></section>'
    root.querySelector('p').textContent=report(e)
    root.querySelector('button').onclick=start
  }
}
document.addEventListener('visibilitychange',()=>{if(!document.hidden) refresh()})
window.addEventListener('pageshow',e=>{if(e.persisted)refresh()})
document.addEventListener('keydown',e=>{
  if(e.key==='Escape')root.querySelector('.shade')?.remove()
  if(e.key==='Enter'&&e.target.matches('.snap'))e.target.click()
})
setInterval(()=>{if(idx<=6||idx===11||idx>=22&&idx<=24)refresh()},8000)
start()
