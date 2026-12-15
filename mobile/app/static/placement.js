'use strict'
{
  const guide = document.getElementById('placement')
  const opener = document.querySelector('.guide-open')
  const deck = guide.querySelector('.guide-deck')
  const scenes = Array.from(deck.querySelectorAll('article'))
  const dots = guide.querySelector('.guide-dots')
  const counter = guide.querySelector('.guide-counter')
  const next = guide.querySelector('.guide-next')
  const previous = guide.querySelector('.guide-prev')
  const dismiss = guide.querySelector('[data-dismiss]')
  const copy = guide.querySelector('#copy-note')
  const seenKey = 'relay.placement.slides.v1'
  const inForm = guide.dataset.mode !== 'browse'
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)')
  let index = 0
  let firstVisit = false
  let copiedTimer

  function hasSeenGuide() {
    try { return localStorage.getItem(seenKey) === 'yes' }
    catch { return false }
  }
  function remember() {
    try { localStorage.setItem(seenKey, 'yes') }
    catch { /* The guide remains usable when browser storage is disabled. */ }
  }

  scenes.forEach((scene, i) => {
    const title = scene.querySelector('h3').textContent
    const dot = document.createElement('button')
    dot.type = 'button'
    dot.setAttribute('aria-label', '第' + (i + 1) + '张，' + title)
    dot.addEventListener('click', () => move(i))
    dots.append(dot)
  })

  function update(current) {
    index = current
    scenes.forEach((scene, i) => {
      scene.inert = i !== index
      dots.children[i].setAttribute('aria-current', String(i === index))
    })
    counter.textContent = (index === 0 ? '向左滑动　' : '') + (index + 1) + ' / ' + scenes.length
    previous.hidden = index === 0
    if (index < scenes.length - 1) next.textContent = '下一张'
    else if (!inForm) next.textContent = '去新建猫窝'
    else next.textContent = firstVisit ? '开始填写猫窝资料' : '返回猫窝资料'
  }

  function move(to) {
    const i = Math.max(0, Math.min(scenes.length - 1, to))
    deck.scrollTo({left:i * deck.clientWidth, behavior:reducedMotion.matches ? 'instant' : 'smooth'})
  }
  deck.addEventListener('scroll', () => {
    if (!guide.open || !deck.clientWidth) return
    const nearest = Math.max(0, Math.min(scenes.length - 1, Math.round(deck.scrollLeft / deck.clientWidth)))
    if (nearest !== index) update(nearest)
  }, {passive:true})
  guide.addEventListener('keydown', event => {
    if (event.key !== 'ArrowRight' && event.key !== 'ArrowLeft') return
    event.preventDefault()
    move(index + (event.key === 'ArrowRight' ? 1 : -1))
  })
  previous.addEventListener('click', () => move(index - 1))
  next.addEventListener('click', () => {
    if (index < scenes.length - 1) {
      move(index + 1)
    } else if (inForm) {
      finish()
    } else {
      remember()
      location.replace('/create')
    }
  })

  copy.addEventListener('click', async () => {
    const note = document.getElementById('note-text')
    try {
      await navigator.clipboard.writeText(note.textContent)
      copy.textContent = '已复制'
    } catch {
      const selection = window.getSelection()
      selection.selectAllChildren(note)
      copy.textContent = '已选中，长按复制'
    }
    clearTimeout(copiedTimer)
    copiedTimer = setTimeout(() => { copy.textContent = '复制纸条文字' }, 3500)
  })

  function show(auto = false) {
    if (guide.open) return
    firstVisit = auto
    dismiss.textContent = !inForm ? '关闭指南' : auto ? '跳过' : '继续填写'
    guide.showModal()
    deck.scrollLeft = 0
    for (const scene of scenes) scene.scrollTop = 0
    update(0)
  }

  function enter(auto) {
    if (!history.state?.placement) history.pushState({placement:true}, '', location.href)
    show(auto)
  }
  function finish() {
    if (inForm || index === scenes.length - 1) remember()
    if (history.state?.placement) history.back()
    else guide.close()
  }
  dismiss.addEventListener('click', finish)
  guide.addEventListener('cancel', event => {
    event.preventDefault()
    finish()
  })
  opener.addEventListener('click', () => enter(false))
  window.addEventListener('popstate', () => {
    if (history.state?.placement) show()
    else if (guide.open) {
      if (firstVisit) remember()
      guide.close()
    }
  })

  const url = new URL(location.href)
  const requested = url.searchParams.get('guide') === 'placement'
  if (requested) {
    url.searchParams.delete('guide')
    history.replaceState(history.state, '', url)
  }
  if (requested || history.state?.placement) enter(false)
  else if (guide.dataset.mode === 'new' && !hasSeenGuide()) enter(true)
}
