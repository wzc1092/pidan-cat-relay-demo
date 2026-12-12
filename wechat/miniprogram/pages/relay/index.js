const sites = require('../../sites')
const Demo = require('../../demo')
const nfc = require('../../nfc')
const key = 'pidan-relay-local-v1'
const notice = title => wx.showToast({title,icon:'none',duration:2400})
function beijing(epoch) {
  const s = new Date(epoch + 28800000).toISOString()
  return s.slice(5,10) + '  ' + s.slice(11,16)
}
Page({
  data:{sites,view:'map',site:sites[0],rows:[],mode:'换水',name:'',note:'',code:'',waiting:false,
    ribbons:[5,33,21,78,55,44,65,9,16,89,27,97,38,61,82,73],modes:Demo.options.map(o=>o[0]),claimed:false,total:0,expanded:false,points:0,
    awards:['清泉小卫士','晴天巡逻员','猫碗管家','猫窝修理匠','雨天小伞','温暖搬运工']},
  onLoad(query) {
    this.examples=Demo.examples()
    this.store = wx.getStorageSync(key) || {history:[],claims:[],name:''}
    this.setData({name:this.store.name})
    this.select(0)
    if (query.id) this.openId(query.id,query.from === 'share' && query.page === 'build' ? 'build':'detail')
  },
  onShow() {
    if (!wx.getEnterOptionsSync) return
    const q = wx.getEnterOptionsSync().query || {}
    const signature = [q.id,q.from,q.page].join('|')
    if (this.lastEntry && this.lastEntry !== signature && q.id && ['share','nfc'].includes(q.from))
      this.openId(q.id,q.from === 'share' && q.page === 'build' ? 'build' : 'detail')
    this.lastEntry = signature
  },
  onHide() { this.stop() }, onUnload() { this.stop() },
  stop() {
    if (this.endScan) this.endScan()
    this.endScan = null
    if (this.data.waiting) this.setData({waiting:false})
  },
  scan() {
    if (this.data.waiting) return this.stop()
    this.setData({waiting:true})
    this.endScan = nfc.scan(wx,{
      origin:'', // 没有经核实的域名时仅接受本项目的文本测试贴
      done:id => { this.setData({waiting:false}); this.openId(id) },
      fail:message => { this.setData({waiting:false}); notice(message) }
    })
  },
  field(e) { this.setData({[e.currentTarget.dataset.field]:e.detail.value}) },
  enter() { this.openId(this.data.code.trim()) },
  openId(id,view='detail') {
    const i = sites.findIndex(site => site.id === id)
    if (i < 0) { this.stop(); this.setData({view:'lookup'}); notice('未收录该编号，请检查贴纸'); return }
    this.stop()
    this.select(i)
    this.setData({view,code:'',note:'',mode:'换水'})
    wx.pageScrollTo({scrollTop:0,duration:0})
  },
  select(i) {
    const site = sites[i]
    const history = this.store.history.map(r=>({...r,nest:r.id,mine:true,avatar:22,points:r.points||0}))
    const feed = history.concat(this.examples).map(r=>({...r,time:beijing(r.at),date:Demo.day(r.at)}))
    const rows = feed.filter(r=>r.nest===site.id)
    const ledger = feed.filter(r=>r.mine).map(r=>({...r,place:sites.find(s=>s.id===r.nest).name}))
    const points = ledger.reduce((n,r)=>n+r.points,0)
    const cats=site.cats.split('、').map((name,j)=>({name,image:j?'sesame':site.image,author:Demo.neighbors[i*7+j]}))
    this.setData({site,rows,cats,visible:rows.slice(0,12),day:'',ledger,points,level:Demo.level(points),expanded:false,claimed:this.store.claims.includes(site.id),total:history.filter(r=>r.nest===site.id).length})
  },
  calendar(e){const day=e.detail.value;this.setData({day,visible:this.data.rows.filter(r=>r.date===day)})},
  clearDay(){this.setData({day:'',visible:this.data.rows})},
  writer(){this.stop();wx.navigateTo({url:'/pages/write/index'})},
  shop(){wx.setClipboardData({data:'https://s.taobao.com/search?q=pidan',success:()=>notice('已复制淘宝搜索链接，请在浏览器打开')})},
  pin(e) { this.select(Number(e.currentTarget.dataset.i)) },
  go(e) {
    this.stop()
    const view=e.currentTarget.dataset.view
    this.setData({view,expanded:false,note:'',mode:'换水'})
    wx.pageScrollTo({scrollTop:0,duration:0})
  },
  expand() { this.setData({expanded:!this.data.expanded}) },
  choose(e) { this.setData({mode:e.currentTarget.dataset.mode}) },
  persist(next) {
    try { wx.setStorageSync(key,next) }
    catch { notice('存储不足，未保存'); return false }
    this.store = next
    this.select(sites.findIndex(s=>s.id===this.data.site.id))
    return true
  },
  save() {
    if (this.data.view !== 'care') return
    const {site,mode,name,note}=this.data
    const now = Date.now()
    const by = name.trim() || '热心邻居'
    const row = {id:site.id,by,time:beijing(now),at:now,type:mode,note:note.trim() || '已完成'+mode,image:mode==='换水'?'water':mode==='观察'?site.image:'tap'}
    row.points=Demo.options.find(o=>o[0]===mode)[1]
    if(this.store.history.some(r => r.id === row.id && r.by === by && r.type === mode && now-r.at < 60000 && r.note === row.note)) return notice('刚才已记录，请勿重复提交')
    if(this.persist({...this.store,name:by,history:[row,...this.store.history]}))
      this.setData({view:'saved',name:by,note:'',reward:true})
  },
  claim() {
    const id = this.data.site.id
    const claims = this.data.claimed ? this.store.claims.filter(x=>x!==id) : this.store.claims.concat(id)
    if(this.persist({...this.store,claims})) notice(this.data.claimed?'已在本机认领':'已取消认领')
  },
  onShareAppMessage() {
    const build = this.data.view === 'build'
    return {title:build?'一起做个猫箱 · '+this.data.site.task:'快装猫箱一号 · 爱心接力',
      path:'/pages/relay/index?id='+this.data.site.id+'&from=share&page='+(build?'build':'detail')}
  }
})
