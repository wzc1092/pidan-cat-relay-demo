'use strict'
const view = document.querySelector('main')
const fragment = location.hash.slice(1)
if (fragment) history.replaceState(null, '', location.pathname + location.search)
if (view.dataset.view === 'join') {
  const form = document.querySelector('#join')
  const field = document.querySelector('#inv')
  if (fragment) field.value = fragment
  form.onsubmit = async event => {
    event.preventDefault()
    const button = form.querySelector('button')
    const status = document.querySelector('#status')
    button.disabled = true
    try {
      const result = await fetch('/api/join', {method:'POST', headers:{'Content-Type':'application/json'},
        body:JSON.stringify({invite:field.value.trim()})})
      if (result.ok) location.replace(new URLSearchParams(location.search).get('home')==='1' ? '/' : '/nest/' + view.dataset.nest)
      else status.textContent = result.status === 403 ? '邀请码不对，请向负责人核对。' : '暂时无法加入，请重试。'
    } catch { status.textContent = '没有连上，请检查网络。' }
    finally { button.disabled = false }
  }
}
