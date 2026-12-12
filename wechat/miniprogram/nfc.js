const prefix = 'pidan:relay:demo:'
function textFor(id) {
  if (!/^\d{5,12}$/.test(id)) throw Error('猫箱编号格式不对')
  return prefix + id
}
function ascii(bytes) {
  if (bytes.length > 256 || bytes.some(b => b < 32 || b > 126)) return ''
  return String.fromCharCode.apply(null, bytes)
}
function identify(messages, origin = '') {
  const records = []
  for (const msg of messages || []) {
    for (const row of (Array.isArray(msg) ? msg : msg.records || [msg])) records.push(row)
  }
  if (records.length !== 1) return ''
  const rec = records[0], buf = new Uint8Array(rec.payload), type = ascii(new Uint8Array(rec.type))
  if (type === 'T' && buf.length && !(buf[0] & 192)) {
    const text = ascii(buf.slice(1 + buf[0]))
    const id = text.slice(prefix.length)
    if (/^\d{5,12}$/.test(id) && text === textFor(id)) return id
  }
  if (type === 'U' && /^https:\/\/[a-z0-9.-]+$/.test(origin)) {
    const codes = {0:'',2:'https://www.',4:'https://'}
    if (!(buf[0] in codes)) return ''
    const uri = codes[buf[0]] + ascii(buf.slice(1))
    const id = uri.slice(uri.lastIndexOf('/') + 1)
    if (/^\d{5,12}$/.test(id) && uri === origin + '/nest/' + id) return id
  }
  return ''
}
function scan(wx, {origin, done, fail}) {
  const unavailable = '此设备请按猫箱编号进入'
  let active = true, adapter, timer
  function stop() {
    if (!active) return
    active = false
    clearTimeout(timer)
    if (adapter) {
      adapter.offDiscovered(read)
      adapter.stopDiscovery({fail() { /* 扫描可能尚未开始 */ }})
    }
  }
  function error(reason) {
    if (!active) return
    stop()
    fail(reason)
  }
  function read(event) {
    if (!active) return
    let id
    try { id = identify(event.messages, origin) }
    catch { return error('标签格式有误，请输入猫箱编号') }
    if (!id) return error('未识别这张贴纸，请输入猫箱编号')
    stop()
    done(id)
  }
  try {
    const device = wx.getDeviceInfo ? wx.getDeviceInfo() : wx.getSystemInfoSync()
    if (device.platform !== 'android' || !wx.getNFCAdapter) { error(unavailable); return stop }
    adapter = wx.getNFCAdapter()
    adapter.onDiscovered(read)
    timer = setTimeout(() => error('没有读到贴纸，请重试或输编号'), 18000)
    adapter.startDiscovery({
      fail(e) {
        error(({13001:'请先打开手机 NFC',13019:'未获得 NFC 权限，可输入编号'})[e.errCode] || unavailable)
      }
    })
  } catch { error(unavailable) }
  return stop
}
module.exports = { textFor, identify, scan }
