package cn.catrelay.pilot;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

/** One narrowly supported spool profile, with resumable transitions derived from
 * the physical contents. No general-purpose formatter or arbitrary block editor. */
final class SpoolErase {
    interface Port {
        int sectorToBlock(int sector);
        int getBlockCountInSector(int sector);
        boolean authenticateSectorWithKeyA(int sector, byte[] key) throws IOException;
        boolean authenticateSectorWithKeyB(int sector, byte[] key) throws IOException;
        byte[] readBlock(int block) throws IOException;
        void writeBlock(int block, byte[] data) throws IOException;
    }

    enum Kind { RAW, CLEARED, PARTIAL, MAPPED }
    static final class Scan {
        final Kind kind;
        final boolean hasMaterial;
        private final byte[] fingerprint;
        Scan(Kind kind, boolean material, byte[] hash) {
            this.kind=kind; this.hasMaterial=material; fingerprint=hash;
        }
        boolean same(Scan other) {
            return other!=null && kind==other.kind && MessageDigest.isEqual(fingerprint,other.fingerprint);
        }
        String mark() {
            StringBuilder value=new StringBuilder();
            for(int i=0;i<4;i++)value.append(String.format(java.util.Locale.ROOT,"%02X",fingerprint[i]&255));
            return value.toString();
        }
    }

    static final class Refused extends IOException {
        Refused(String reason) { super(reason); }
    }
    // Only these complete control fields (including GPB) occur in this workflow.
    private static final int ORIGINAL=0x87878769, CLEARING=0xf0f78069, TRANSITION=0x78778869;
    private static final int DIRECTORY=0x787788c1, NFC=0x7f078840;
    private static final byte[] ZERO=new byte[16];
    private static final byte[] EMPTY={(byte)0xd1,1,3,'T',2,'e','n'};
    static byte[] marker(){return EMPTY.clone();}
    private static final byte[] MAD=directory();
    private static byte[] directory() {
        // NXP AN10787, MAD1. CRC covers the information byte and fifteen AIDs.
        byte[] table=new byte[32];
        table[1]=1;
        for(int i=2;i<table.length;i+=2){table[i]=3;table[i+1]=(byte)0xe1;}
        int crc=0xc7;
        for(int i=1;i<table.length;i++){
            crc^=table[i]&255;
            for(int bit=0;bit<8;bit++) crc=((crc<<1)^((crc&128)==0?0:0x1d))&255;
        }
        table[0]=(byte)crc;
        return table;
    }
    private static byte[] target(int block) {
        if(block==1||block==2)return Arrays.copyOfRange(MAD,(block-1)*16,block*16);
        if(block!=4)return ZERO;
        byte[] tlv=new byte[16];
        tlv[0]=3;tlv[1]=(byte)EMPTY.length;
        System.arraycopy(EMPTY,0,tlv,2,EMPTY.length);
        tlv[2+EMPTY.length]=(byte)0xfe;
        return tlv;
    }
    private static int mapped(int s){return s==0?DIRECTORY:NFC;}
    private static byte[] standardA(int s){
        return s==0 ? new byte[]{-96,-95,-94,-93,-92,-91} : new byte[]{-45,-9,-45,-9,-45,-9};
    }
    private final Port port;
    private final byte[][] keyA,keyB;
    private final BooleanSupplier active;
    private final byte[] id;
    private final byte[][] data=new byte[64][];
    private final int[] control=new int[16];

    private SpoolErase(Port port,byte[][] a,byte[][] b,byte[] uid,BooleanSupplier active)throws IOException{
        if(uid==null||uid.length!=4||!StandardEntry.validId(uid)||a==null||b==null||a.length!=16||b.length!=16)
            throw new Refused("无法核实旧料盘的类型。");
        for(int s=0;s<16;s++){
            if(a[s]==null||b[s]==null||a[s].length!=6||b[s].length!=6||
                port.sectorToBlock(s)!=4*s||port.getBlockCountInSector(s)!=4)
                throw new Refused("这张贴片的存储格式不匹配。");
        }
        this.port=port; keyA=a; keyB=b; this.active=active; id=uid.clone();
    }
    private void guard()throws IOException{
        if(!active.getAsBoolean())throw new IOException("会话已结束");
    }
    private void select(int s,int config)throws IOException{
        byte[] a=config==mapped(s)?standardA(s):keyA[s];
        if(!port.authenticateSectorWithKeyA(s,a)||!port.authenticateSectorWithKeyB(s,keyB[s]))
            throw new Refused("这张贴片不符合支持的料盘格式，或手机未能读取。");
    }
    private byte[] read(int block)throws IOException{
        byte[] bytes=port.readBlock(block);
        if(bytes==null||bytes.length!=16)throw new IOException("读数不完整");
        return bytes.clone();
    }
    private int config(int s)throws IOException{
        return java.nio.ByteBuffer.wrap(read(4*s+3)).getInt(6);
    }
    private void load()throws IOException{
        for(int s=0;s<16;s++){
            guard();
            // B is invariant. The observed profile selects exactly one expected A.
            if(!port.authenticateSectorWithKeyB(s,keyB[s]))
                throw new Refused("未认出可处理的拓竹料盘。请确认贴片来源，或换一张空白贴片。");
            int c=config(s);
            if(c!=ORIGINAL&&c!=CLEARING&&c!=TRANSITION&&c!=mapped(s))
                throw new Refused("这张贴片使用了其他设置，已停止。");
            select(s,c);
            control[s]=c;
            for(int i=s*4;i<s*4+3;i++)data[i]=read(i);
        }
        if(!Arrays.equals(id,Arrays.copyOf(data[0],4)))throw new Refused("贴片身份与本次读取不一致。");
    }
    private static boolean dataBlock(int i){return i>0 && i%4!=3;}
    private String text(int block,int start,int limit){
        int end=start;
        while(end<limit && data[block][end]!=0)end++;
        return new String(data[block],start,end-start,StandardCharsets.US_ASCII).trim();
    }
    private boolean materialHeader(){
        String variant=text(1,0,8),material=text(1,8,16);
        return material.matches("GF[A-Z0-9]{3,6}") && variant.startsWith(material.substring(2))
                && variant.matches("[A-Z0-9-]{3,8}");
    }
    private Scan identify()throws IOException{
        boolean clean=true,allMapped=true,standard=true,started=false,temporary=false;
        MessageDigest hash;
        try{hash=MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
        for(int s=0;s<16;s++){
            int c=control[s];
            started|=c==TRANSITION||c==mapped(s);
            temporary|=c==CLEARING;
            allMapped&=c==mapped(s);
            hash.update(java.nio.ByteBuffer.allocate(4).putInt(c).array());
            for(int i=4*s;i<4*s+3;i++){
                hash.update(data[i]);
                if(i==0)continue;
                boolean zero=Arrays.equals(data[i],ZERO),done=Arrays.equals(data[i],target(i));
                clean&=zero;
                standard&=zero||done;
                allMapped&=done;
            }
        }
        Kind kind;
        boolean hasMaterial=false;
        if(started){
            if(!standard||temporary||(!allMapped && control[0]==DIRECTORY))
                throw new Refused("这张贴片含有其他数据，无法安全接着准备。");
            kind=allMapped?Kind.MAPPED:Kind.PARTIAL;
        }else if(clean)kind=temporary?Kind.PARTIAL:Kind.CLEARED;
        else{
            // Erase last-to-first so the identifying material record survives until the last write.
            boolean type=text(2,0,16).matches("[A-Za-z][A-Za-z0-9 +_.\\-/]{0,15}");
            boolean tailEmpty=true;
            for(int i=2;i<64;i++)if(dataBlock(i)&&!Arrays.equals(data[i],ZERO))tailEmpty=false;
            if(!materialHeader()||(!type&&!tailEmpty))
                throw new Refused("没读到能确认来源的耗材信息。已保留贴片内容。");
            hasMaterial=true;
            kind=temporary||tailEmpty||Arrays.equals(data[4],ZERO)?Kind.PARTIAL:Kind.RAW;
        }
        return new Scan(kind,hasMaterial,hash.digest());
    }
    static Scan inspect(Port p,byte[][] a,byte[][] b,byte[] uid)throws IOException{
        SpoolErase card=new SpoolErase(p,a,b,uid,()->true);
        card.load();
        return card.identify();
    }
    static void prepare(Port p,byte[][] a,byte[][] b,byte[] uid,Scan approved,
                        BooleanSupplier active,Runnable cleared)throws IOException{
        SpoolErase card=new SpoolErase(p,a,b,uid,active);
        card.load();
        Scan now=card.identify();
        if(!now.same(approved))throw new Refused("内容和刚才不同。请重新检查，未开始本次改写。");
        if(now.kind==Kind.MAPPED)return;
        byte[] manufacturer=card.data[0].clone();
        boolean converting=false;
        for(int s=0;s<16;s++)converting|=card.control[s]==TRANSITION||card.control[s]==mapped(s);
        if(!converting){
            for(int s=15;s>=0;s--)card.clearSector(s);
            card.load();
            if(card.identify().kind!=Kind.CLEARED||!Arrays.equals(manufacturer,card.data[0]))
                throw new IOException("未核实清空");
            card.guard();cleared.run();
        }
        // Finish the data area before publishing the directory in sector 0.
        for(int s=1;s<16;s++)card.mapSector(s);
        card.mapSector(0);
        card.load();
        if(card.identify().kind!=Kind.MAPPED||!Arrays.equals(manufacturer,card.data[0]))
            throw new IOException("未核实标准格式");
    }
    private void clearSector(int s)throws IOException{
        guard();
        boolean dirty=false;
        for(int i=s*4;i<s*4+3;i++)if(dataBlock(i)&&!Arrays.equals(data[i],ZERO))dirty=true;
        if(!dirty && control[s]==ORIGINAL)return;
        select(s,control[s]);
        try{
            if(dirty){
                setConfig(s,CLEARING);
                for(int i=s*4+2;i>=s*4;i--)if(dataBlock(i))writeIfChanged(i,ZERO);
            }
        }finally{
            // Only the original profile may be restored, even if cancellation was requested.
            if(control[s]==CLEARING)setConfig(s,ORIGINAL);
        }
    }
    private void mapSector(int s)throws IOException{
        guard();
        if(control[s]==mapped(s)){
            for(int i=4*s;i<4*s+3;i++)if(dataBlock(i)&&!Arrays.equals(data[i],target(i)))
                throw new Refused("标准区与预期不同，已停止。");
            return;
        }
        select(s,control[s]);
        setConfig(s,TRANSITION);
        for(int i=4*s;i<4*s+3;i++)if(dataBlock(i))writeIfChanged(i,target(i));
        setConfig(s,mapped(s));
    }
    private void writeIfChanged(int i,byte[] next)throws IOException{
        if(!dataBlock(i))throw new AssertionError("wrong block");
        if(Arrays.equals(data[i],next))return;
        guard();
        if(!Arrays.equals(read(i),data[i]))throw new Refused("原内容发生变化，已停止。");
        guard();port.writeBlock(i,next.clone());
        if(!Arrays.equals(read(i),next))throw new IOException("读回不同");
        data[i]=next.clone();
    }
    private void setConfig(int s,int next)throws IOException{
        int from=control[s];
        if(from==next)return;
        if(next!=ORIGINAL)guard();
        if(!port.authenticateSectorWithKeyB(s,keyB[s])||config(s)!=from)throw new IOException("配置变化");
        // Read-back key slots are masked. Never use a read trailer as a write buffer.
        byte[] record=new byte[16];
        System.arraycopy(next==mapped(s)?standardA(s):keyA[s],0,record,0,6);
        java.nio.ByteBuffer.wrap(record).putInt(6,next);
        System.arraycopy(keyB[s],0,record,10,6);
        try{
            if(next!=ORIGINAL)guard();
            port.writeBlock(4*s+3,record);
        }finally{Arrays.fill(record,(byte)0);}
        control[s]=next;
        select(s,next);
        if(config(s)!=next)throw new IOException("设置未核实");
    }
}
