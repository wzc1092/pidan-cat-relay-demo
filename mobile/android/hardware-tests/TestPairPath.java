package cn.catrelay.pilot;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import cn.catrelay.pilot.SpoolProof.Stage;
import cn.catrelay.pilot.SpoolProof.Change;
import cn.catrelay.pilot.SpoolProof.Snapshot;

/** Exercises production policies. All byte arrays are synthetic. No NFC hardware. */
public final class TestPairPath {
    static int n;
    static final byte[] A={5,2,4,7}, B={1,4,6,9};
    static final byte[] OLD={(byte)0xd1,1,6,'T',2,'e','n','o','l','d'};
    static final byte[] EMPTY={(byte)0xd0,0,0};
    static final byte[] INITIAL={(byte)0xd1,1,3,'T',2,'e','n'};
    static final String HOST="https://pilot.test";
    static void check(boolean x,String err){n++;if(!x)throw new AssertionError(err);}
    static byte[] message(String address){
        check(address.startsWith(HOST+"/n/"),"test domain");
        byte[] data=address.substring("https://".length()).getBytes(StandardCharsets.US_ASCII);
        byte[] packet=new byte[data.length+5];
        packet[0]=(byte)0xd1;packet[1]=1;packet[2]=(byte)(data.length+1);packet[3]='U';packet[4]=4;
        System.arraycopy(data,0,packet,5,data.length);
        return packet;
    }
    static PrepareFlow prepare(boolean format, String number, String address){
        PrepareFlow flow=PrepareFlow.create();
        flow.begin(format,!format,false,true);
        check(flow.pin(number,address),"pin");
        flow.approve(true,true,flow.matches(number,address));
        check(flow.stage()==PrepareFlow.Stage.PREPARE,"consent");return flow;
    }
    static void roundTrip(boolean format,String num,String url,String reverse){
        byte[] link=message(url);
        String slug=RelayTagPolicy.slug(HOST,url);
        SpoolProof proof=new SpoolProof((s,m)->{});
        check(proof.accept(A,true,!format,format,true),"inspect");
        Stage stage=format?Stage.ORIGINAL:SpoolProof.forInspection(Stage.OCCUPIED,true,true,true,false,716,link.length);
        Snapshot prev=new Snapshot(stage,true,format,!format,format?0:716,null,format?null:OLD);
        proof.report(stage,"",prev);
        PrepareFlow f=prepare(format,num,url);
        Change action=format?Change.INITIALIZE:Change.CLEAR;
        byte[] blank=format?new byte[0]:EMPTY;
        int required=format?link.length:blank.length;
        check(proof.consume(prev,action,slug,required),"consume");
        check(!proof.consume(prev,action,slug,required),"no duplicate erase");
        check(!proof.accept(B,true,!format,format,false),"reject second tag");
        check(proof.accept(A,true,!format,format,false),"same tag");
        check(prev.unchanged(true,format,!format,format?null:OLD),"recheck");
        if(!format)check(!prev.unchanged(true,false,true,EMPTY),"content changed");
        TagReadback prep=format?TagReadback.blankFormat():new TagReadback(action,blank);
        check(prep.start(),"first operation");
        if(!format)check(prep.compareOnConnection(blank),"read in place");
        f.prepared(true);
        check(!f.isBound(),"no success on write return");
        check(prep.armReadOnly()&&proof.accept(A,true,true,false,false)&&prep.verifyNewDiscovery(blank),"verify after remove");
        check(!prep.start(),"no second change");
        Stage ready=SpoolProof.classify(null,null,blank,true,716,link.length);
        Snapshot vacant=new Snapshot(ready,true,false,true,716,null,blank);
        proof.report(ready,"",vacant);f.empty(proof.canWrite());
        check(f.stage()==PrepareFlow.Stage.READY,"ready");
        check(!f.matches("99999",url) && !f.matches(num,url+"a"),"changed target");
        f.write(true,f.matches(num,url));
        check(f.stage()==PrepareFlow.Stage.WRITE && proof.consume(vacant,Change.WRITE,slug,link.length),"write");
        check(!proof.consume(vacant,Change.WRITE,slug,link.length),"no second write");
        TagReadback visit=new TagReadback(Change.WRITE,link);
        check(proof.accept(A,true,true,false,false) && vacant.unchanged(true,false,true,blank),"write target");
        check(visit.start() && visit.compareOnConnection(link),"write verification"); f.wrote(true);
        check(visit.armReadOnly() && !proof.accept(B,true,true,false,false),"swap on verification");
        check(proof.accept(A,true,true,false,false) && visit.verifyNewDiscovery(link.clone()),"verify reentry");
        f.verify(true); f.resolved(false,false);
        check(!f.isBound() && f.stage()==PrepareFlow.Stage.LOOKUP,"offline");
        String reread="https://"+new String(link,5,link.length-5,StandardCharsets.US_ASCII);
        boolean bound=RelayTagPolicy.bound(HOST,num,url,reverse,RelayTagPolicy.slug(HOST,reread));
        f.resolved(true,bound && f.matches(num,reread));
        check(f.isBound()==num.equals(reverse),"resolution");
        check(!proof.canWrite(),"no rewrite after server retry");
        proof.close();prep.close();visit.close();
        check(!proof.accept(A,true,true,false,true),"no resurrect");
    }
    public static void main(String[] args){
        String num=args.length==0?"10367":args[0],url=args.length==0?HOST+"/n/abcdefabcdefabcdef":args[1];
        String resolved=args.length==0?num:args[2];
        for(boolean format:new boolean[]{true,false}){
            roundTrip(format,num,url,resolved);
            roundTrip(format,num,url,"99999");
        }
        for(int i=0;i<16;i++){
            boolean fmt=(i&1)!=0,txt=(i&2)!=0,other=(i&4)!=0,home=(i&8)!=0;
            PrepareFlow f=PrepareFlow.create();f.begin(fmt,txt,other,home);
            boolean allowed=(fmt!=txt)&&home&&!other;
            check((f.stage()==PrepareFlow.Stage.CONFIRM)==allowed,"entry table "+i);
            if(!allowed){
                f.approve(true,true,true);f.prepared(true);f.empty(true);f.write(true,true);
                f.wrote(true);f.verify(true);f.resolved(true,true);check(!f.isBound(),"reject false success");
            }
        }
        for(int i=0;i<16;i++){
            boolean classic=(i&1)!=0,writable=(i&2)!=0,single=(i&4)!=0,home=(i&8)!=0;
            for(int cap:new int[]{0,44,45,716}){
                Stage stage=SpoolProof.forInspection(Stage.OCCUPIED,classic,writable,single,home,cap,45);
                check((stage==Stage.REUSABLE)==(classic&&writable&&single&&!home&&cap>=45),"eligibility");
                check(SpoolProof.forInspection(Stage.ADDRESS,classic,writable,single,home,cap,45)==Stage.ADDRESS,"address preserved");
            }
        }
        for(int fail=0;fail<10;fail++){
            PrepareFlow f=PrepareFlow.create();f.begin(true,false,false,true);
            f.approve(fail!=0,fail!=1,fail!=2);f.prepared(fail!=3);f.empty(fail!=4);
            f.write(fail!=5,fail!=6);f.wrote(fail!=7);f.verify(fail!=8);f.resolved(true,fail!=9);
            check(!f.isBound(),"negative sequence "+fail);
        }
        Snapshot text=new Snapshot(Stage.REUSABLE,true,false,true,716,null,OLD);
        check(!text.permits(Change.WRITE,"some",44),"never write over text");
        check(!text.permits(Change.CLEAR,null,3),"no tag target");
        check(!text.permits(Change.INITIALIZE,"some",7),"no formatting a message");
        for(Change action:new Change[]{Change.CLEAR,Change.INITIALIZE}){
            TagReadback fail=new TagReadback(action,action==Change.CLEAR?EMPTY:INITIAL);
            check(fail.start(),"start mismatch");
            if(action==Change.CLEAR)check(fail.compareOnConnection(EMPTY),"clear same");
            check(fail.armReadOnly()&&!fail.verifyNewDiscovery(OLD),"refuse stale");
            check(!fail.verifyNewDiscovery(EMPTY),"no retry on wrong bytes");
        }
        System.out.println("PASS "+n+" independent policy checks. Synthetic bytes; no device.");
    }
}
