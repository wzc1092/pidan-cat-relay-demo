package cn.catrelay.pilot;

/** Only the latest observed result. No URL, identifiers, tag contents or exception strings. */
final class PairSummary {
    private PairSummary(){}
    static String describe(SpoolProof.Stage stage,SpoolProof.Snapshot snap,boolean confirmed){
        if(snap==null || snap.stage!=stage)return "本次没有完整读数，暂时无法确认贴片内容。";
        String kind=snap.classic?"Classic 1K":"其他 NFC 贴片";
        if(snap.raw!=null)return kind+" · 内容校验码 "+snap.raw.mark()+"\n"+
                (snap.raw.hasMaterial?"检测到料盘耗材记录。":"无需重新清除已空的数据。")+"\n本次检查只读取，没有写入。";
        if(stage==SpoolProof.Stage.ORIGINAL || stage==SpoolProof.Stage.BLOCKED){
            return kind+"\n未读到标准记录（NDEF）\n手机初始化选项："+(snap.formatable?"有":"无")
                    +"\n手机擦除选项："+(snap.eraseable?"有（旧料盘专用）":"无")+"\n尚未核对猫窝。";
        }
        String info=kind+"\n已识别标准记录格式（NDEF）\n"
                +(snap.writable?"可写":"只读")+" · "+(snap.capacity>0?snap.capacity+" 字节":"容量未知");
        switch(stage){
            case MATCH:case WRITTEN:
                return info+"\n已读到猫窝网址。"+(confirmed?"服务器已核对编号。":"还没得到服务器确认。");
            case REUSABLE:return info+"\n有一条旧文字，尚未清空。";
            case READY:return info+"\n"+(snap.placeholder?"内容为空文本。":"未发现占用的记录。");
            case ADDRESS:return info+"\n已读到猫窝网址，尚未核对编号。";
            case OCCUPIED:return info+"\n有其他内容，未确认关联。";
            case UNUSABLE:return info+"\n未能确认可写入猫窝网址。";
            default:return "需要重新读取才能确认结果。";
        }
    }
}
