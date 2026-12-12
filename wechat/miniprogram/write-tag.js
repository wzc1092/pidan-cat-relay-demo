const nfc = require('./nfc')
const sites = require('./sites')
function writeTag(wx, id, report) {
  let adapter, tag, timer, active = true, busy = false
  function stop() {
    if (!active) return
    active = false
    clearTimeout(timer)
    if (tag) tag.close({})
    if (adapter) { adapter.offDiscovered(found); adapter.stopDiscovery({}) }
  }
  function finish(message) { if (active) { stop(); report(message) } }
  const fail = () => finish('未能写入，请检查 NFC 开关和贴纸是否可写。')
  function found(event) {
    if (!active || busy) return
    busy = true
    if (!Array.isArray(event.messages) || event.messages.some(r => !r || !Array.isArray(r.records) || r.records.length)) {
      return finish('贴纸已有内容或无法确认空白，已取消。')
    }
    try {
      tag = adapter.getNdef()
      tag.connect({fail,success() {
        if (!active) return
        try {
          tag.writeNdefMessage({texts:[nfc.textFor(id)],success:()=>finish('已写入，请移开贴纸后点读回核对。'),fail})
        } catch { fail() }
      }})
    } catch { fail() }
  }
  try {
    const device = wx.getDeviceInfo ? wx.getDeviceInfo() : wx.getSystemInfoSync()
    if (device.platform !== 'android' || !wx.getNFCAdapter || !sites.some(s=>s.id===id)) {
      finish('仅支持有 NFC 的安卓手机和示例编号。')
      return stop
    }
    adapter = wx.getNFCAdapter()
    adapter.onDiscovered(found)
    timer = setTimeout(()=>finish('等待超时，请重新操作。'),18000)
    adapter.startDiscovery({fail})
  } catch { fail() }
  return stop
}
module.exports = writeTag
