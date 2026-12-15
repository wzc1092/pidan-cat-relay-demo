'use strict'
const byId = id => document.getElementById(id)
const form = byId('create')
const number = form.dataset.number
let op = crypto.randomUUID()
const localKey = 'relay.pendingHome.v1'
const statusText = byId('status')
let point = JSON.parse(form.dataset.point)
let photo = ''
let processing = false
let locating = false
let saving = false
let localChanged = false
let dismiss
function notify(text) {
  clearTimeout(dismiss)
  statusText.textContent = text
  if (text) dismiss = setTimeout(() => {statusText.textContent = ''}, 4000)
}

function updateControls() {
  for (const button of form.querySelectorAll('button')) {
    button.disabled = saving || (processing && ['camera','album','save-local'].includes(button.id)) ||
      (locating && ['locate','clear'].includes(button.id)) ||
      ((processing || locating) && button.type === 'submit')
  }
  if (!number) byId('delete-local').disabled = saving
}

function readLocal() {
  const raw = localStorage.getItem(localKey)
  if (!raw) return null
  const draft = JSON.parse(raw)
  if (typeof draft.op !== 'string' || !/^[0-9a-f-]{36}$/.test(draft.op) ||
      typeof draft.photo !== 'string' || !/^data:image\/jpeg;base64,/.test(draft.photo) ||
      !['title','area','description'].every(key => typeof draft[key] === 'string')) {
    throw Error('Invalid device draft')
  }
  return draft
}
function localResult(text) {
  byId('local-result').textContent = text
  byId('local-result').hidden = !text
}
function showLocalBanner(loaded) {
  byId('local-banner').hidden = false
  byId('local-heading').textContent = loaded ? '正在填写本机草稿' : '有一份本机草稿'
  byId('resume-local').hidden = loaded
  byId('local-info').textContent = loaded
    ? '改完请再存一次。上传成功后会移除这份本机草稿。' : '只有点继续填写，才会打开照片和留言。'
  byId('save-local').textContent = loaded ? '更新本机草稿' : '先存到本机'
}
function installLocalDraft() {
  const resume = new URLSearchParams(location.search).get('resume') === '1'
  try {
    const draft = readLocal()
    if (draft && resume) {
      op = draft.op
      photo = draft.photo
      byId('preview').src = photo
      byId('preview').hidden = false
      for (const key of ['title','area','description']) byId(key).value = draft[key]
    }
    if (draft) showLocalBanner(resume)
    else if (resume) localResult('这个浏览器里没有待上传的草稿。')
  } catch {
    localResult('浏览器无法读取本机草稿。请保留原照片，联网后再上传。')
  }
  byId('resume-local').onclick = e => {
    if ((localChanged || point || byId('directions').value) &&
        !window.confirm('打开之前的草稿会离开当前表单。要继续吗？')) e.preventDefault()
  }
  byId('delete-local').onclick = () => {
    if (!window.confirm('删除这个浏览器里保存的猫窝草稿？已上传的猫窝不受影响。')) return
    try {
      localStorage.removeItem(localKey)
      byId('local-banner').hidden = true
      byId('save-local').textContent = '先存到本机'
      localResult('已删除本机草稿。当前页面里的内容仍可继续填写。')
      notify('本机草稿已删除。')
    } catch { notify('无法删除，请检查浏览器的存储权限。') }
  }
  byId('save-local').onclick = () => {
    if (processing || saving) return
    if (!photo) {
      notify('先拍一张，或者从相册里选一张猫窝照片。')
      byId('camera').focus()
      return
    }
    try {
      const existing = readLocal()
      if (existing && existing.op !== op &&
          !window.confirm('本机只能留一份草稿。要用这次填写的内容替换之前的草稿吗？')) return
      const draft = {op,photo,title:byId('title').value,area:byId('area').value,
                     description:byId('description').value}
      localStorage.setItem(localKey,JSON.stringify(draft))
      showLocalBanner(true)
      localChanged = false
      localResult('已保存在这个浏览器里，还没上传。联网后从首页点“继续填写本机草稿”。')
    } catch {
      localResult('本机没存成功。请保留照片，检查浏览器存储权限或可用空间。')
    }
  }
  function edited() {
    localChanged = true
    localResult('')
  }
  for (const id of ['title','area','description']) byId(id).addEventListener('input',edited)
  window.addEventListener('pageshow',e => {
    if (!e.persisted) return
    try {
      const draft = readLocal()
      if (!draft) byId('local-banner').hidden = true
      else showLocalBanner(draft.op === op)
    } catch { byId('local-banner').hidden = true }
  })
}
if (!number) installLocalDraft()
for (const [trigger, id] of [['camera','snap'],['album','file']]) {
  const input = byId(id)
  byId(trigger).onclick = () => input.click()
  input.onchange = async () => {
    const file = input.files?.[0]
    if (!file) return
    processing = true
    updateControls()
    notify('正在准备照片…')
    try {
      photo = await preparePhoto(file)
      byId('preview').src = photo
      byId('preview').hidden = false
      if (!number) {
        localChanged = true
        localResult('')
      }
      notify('')
    } catch {
      notify('这张照片打不开，请重新选一张。')
    } finally {
      input.value = ''
      processing = false
      updateControls()
    }
  }
}

function showPoint(message = '') {
  byId('clear').hidden = !point
  byId('locate').textContent = point ? '重新定位' : '用当前位置'
  byId('fix').textContent = message || (point
    ? (point.accuracy > 0 ? '定位精度约 ' + Math.round(point.accuracy) + ' 米。' : '手动选点。') +
      point.lat.toFixed(5) + '，' + point.lng.toFixed(5) + ' · ' + (point.crs || 'WGS84')
    : '到了猫窝旁再定位，也可以直接写位置。')
  locating = false
  updateControls()
}
showPoint()
byId('clear').onclick = () => { point = null; showPoint() }
byId('locate').onclick = () => {
  const failed = () => showPoint(point ? '本次定位失败，保留原位置。' : '没有取到位置。写下附近的标志物也能上传。')
  if (!navigator.geolocation) return failed()
  locating = true
  updateControls()
  byId('fix').textContent = '正在定位…'
  navigator.geolocation.getCurrentPosition(({coords}) => {
    point = {lat:coords.latitude, lng:coords.longitude, accuracy:coords.accuracy}
    showPoint()
  }, failed, {enableHighAccuracy:true, maximumAge:0, timeout:10000})
}

async function post(path, data) {
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), 25000)
  try {
    const response = await fetch('/api/' + path, {
      method:'POST', headers:{'Content-Type':'application/json'},
      body:JSON.stringify(data), signal:controller.signal
    })
    if (!response.ok) {
      const errors = {400:'请检查名称、照片和位置。',401:'试拍会话已失效，请重新加入。',
        403:'邀请不匹配，请再看一眼。',404:'没有这只猫窝的编辑权限。',
        409:'这份资料已经更新，请从首页重新打开。',413:'照片过大，请换一张。',
        507:'试拍存储已满，请联系负责人。'}
      throw Error(errors[response.status] || '暂时没能保存，请再试一次。')
    }
    return await response.json()
  } finally { clearTimeout(timer) }
}

form.onsubmit = async event => {
  event.preventDefault()
  if (processing || locating || saving) return
  const placed = event.submitter?.id !== 'draft'
  const area = byId('area').value.trim()
  const title = byId('title').value.trim()
  if (!photo && !number) {
    notify('请先拍一张猫窝照片，或从相册选一张。')
    byId('camera').focus()
    return
  }
  if (!title || (placed && !area)) {
    notify(!title ? '给猫窝取个名字。' : '上传前请填写小区或学校名。')
    byId(!title ? 'title' : 'area').focus()
    return
  }
  const payload = {title,area,photo,placed,point,op,description:byId('description').value.trim(),
                   directions:byId('directions').value.trim()}
  if (number) Object.assign(payload,{number,revision:Number(form.dataset.revision)})
  saving = true
  updateControls()
  notify('正在保存…')
  try {
    if (byId('invite')) {
      await post('join',{invite:byId('invite').value.trim()})
      byId('admission').remove()
    }
    const result = await post('homes',payload)
    if (!number) {
      try {
        if (readLocal()?.op === op) localStorage.removeItem(localKey)
      } catch { /* A blocked browser store must not turn a completed upload into a retry. */ }
    }
    location.replace(placed ? '/nest/' + result.number + '?saved=1' : '/?draft=1')
  } catch (error) {
    const disconnected = error instanceof TypeError || error.name === 'AbortError'
    if (disconnected && !number) {
      localResult('暂时没收到上传结果。可以先存到本机，联网后再检查首页。')
      byId('save-local').scrollIntoView({block:'center'})
    }
    notify(disconnected ? '连接中断。照片和填写的内容还在。' : error.message)
    saving = false
    updateControls()
  }
}
