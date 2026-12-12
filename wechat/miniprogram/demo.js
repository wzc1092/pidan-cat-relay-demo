// 所有演示身份均为虚构。时间统一按北京时间生成。
const neighbors='快乐的小鸟 一颗松子 山茶团子 海盐饼干 木棉同学 南风满袖 小禾 阿栗 云朵邮差 月光泡芙 毛球观察员 椰青 糯米团 林间小满 橙子汽水 早起松鼠 青禾猫社 小麦 小熊面包 毛衣口袋 胡萝卜船长 小梅子 热心邻居 猫爪拿铁'.split(' ')
const options=[
 ['换水',5,'刚换好清水。','冲了水碗，换上清水。','把水碗移到了阴凉处。','清水已添好，傍晚再来看看。'],
 ['清洁',8,'清理了猫箱旁的杂物。','扫掉门边的落叶。','擦干了门口的积水。','清理了散落的纸屑。'],
 ['添粮',5,'补了一小份干粮。','食盆已经洗好，添了少量新粮。','按约定补了一餐。','收走剩粮，添了新粮。'],
 ['观察',3,'今天精神不错。','在树荫下睡着了。','听见脚步声就抬头了。','绕着猫箱慢悠悠走了一圈。'],
 ['检查门扇',6,'门扇两侧都能正常推开。','清掉了门轴旁的沙粒。','猫门能自己回落。','四角固定得很好。'],
 ['更换垫料',10,'换上干燥的垫料。','把潮湿的垫料带走了。','重新铺好了干稻草。','检查完内壁，换了新垫料。'],
 ['防雨检查',6,'下过雨，箱子里面还是干的。','屋顶和接缝没有渗水。','箱底干燥，没有积水。','雨后检查了门框。'],
 ['维修猫箱',15,'重新固定了松动的门框。','换了一个固定钉。','调整了挡雨板。','修好了松动的箱盖。']
]
const pad=n=>String(n).padStart(2,'0')
function day(at){return new Date(at+28800000).toISOString().slice(0,10)}
function clock(at){return new Date(at+28800000).toISOString().slice(11,16)}
function examples(now=Date.now()){
 const rows=[]
 for(let j=0;j<3;j++) for(let n=0;n<112;n++){
   const at=now-(8+j*9+n*480+((n*41+j*7)%93))*60000
   const who=(j*7+n*5+Math.floor(n/24)*7)%neighbors.length
   const choice=options[(n*3+j+Math.floor(n/4))%options.length]
   const sample=choice[2+(Math.floor(n/8)+j+n)%4]
   rows.push({nest:String(10364+j),by:neighbors[who],avatar:who,at,type:choice[0],note:sample,points:choice[1],mine:who===22,seed:true})
 }
 return rows.sort((a,b)=>b.at-a.at)
}
function level(n){return [[0,'见习铲屎官'],[40,'巡巷小爪'],[100,'猫咪信任官'],[200,'一街之喵'],[400,'呼噜守护星']].filter(a=>n>=a[0]).pop()[1]}
const Demo={neighbors,options,day,clock,examples,level}
if(typeof module!=='undefined')module.exports=Demo
