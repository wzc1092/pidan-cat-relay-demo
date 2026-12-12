const sites=require('../../sites')
const nfc=require('../../nfc')
const writeTag=require('../../write-tag')
Page({
 data:{sites,id:sites[0].id,text:nfc.textFor(sites[0].id),message:'只使用已格式化的空白 NDEF 测试贴。',busy:false},
 choose(e){if(!this.data.busy){const id=e.currentTarget.dataset.id;this.setData({id,text:nfc.textFor(id),message:'请确认猫箱编号。'})}},
 onHide(){this.cancel()},onUnload(){this.cancel()},
 cancel(){if(this.stop)this.stop();this.stop=null;this.setData({busy:false,message:'已停止操作。'})},
 start(e){
   if(this.data.busy)return
   const id=this.data.id, writing=e.currentTarget.dataset.op==='write'
   const done=message=>this.setData({busy:false,message})
   const begin=()=>{
     this.setData({busy:true,message:'请把手机背面贴近测试贴纸，保持不动。'})
     this.stop=writing?writeTag(wx,id,done):nfc.scan(wx,{origin:'',done:read=>done(read===id?'核对通过 · #'+read:'读到 #'+read+'，与所选编号不符。'),fail:done})
   }
   if(writing)wx.showModal({title:'写入 #'+id+' ？',content:'请取走其他卡片，只靠近一张空白测试贴。写入后仍可改写。',confirmText:'开始写入',success:r=>{if(r.confirm)begin()}})
   else begin()
 }
})
