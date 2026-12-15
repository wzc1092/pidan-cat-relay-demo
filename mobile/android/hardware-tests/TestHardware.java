package cn.catrelay.pilot;

import java.util.Arrays;

// Direct checks of the same pure Java policies used by the Android application.
public final class TestHardware {
    static int checks;
    static void check(boolean test) {
        if (!test) throw new AssertionError();
        ++checks;
    }
    static void runBlankFormatTests(){
        byte[][] samples = new byte[][]{
            new byte[0],
            new byte[]{(byte)0xd0,0,0},
            null,
            new byte[]{0,0},
            new byte[]{(byte)0xd1,1,3,'T',2,'e','n'},
            new byte[]{(byte)0xd1,1,2,'U',4,'a'}
        };
        for(int i=0;i<samples.length;i++){
            TagReadback t = TagReadback.blankFormat();
            check(t.start());
            check(t.armReadOnly());
            check(t.verifyNewDiscovery(samples[i]) == (i<2));
            check(!t.verifyNewDiscovery(samples[i]));
        }
        boolean threw = false;
        try {
            new TagReadback(SpoolProof.Change.WRITE, new byte[]{(byte)0xd1,1,3,'T',2,'e','n'});
        } catch(IllegalArgumentException e){
            threw = true;
        }
        check(threw);
    }

    public static void main(String[] args) {
        runBlankFormatTests();
        // Own pins: overview may show all, detail must match the exact owner + number.
        check(MapPolicy.visiblePin(true,true,false,false,"1234",null));
        check(MapPolicy.visiblePin(true,true,false,false,"1234","1234"));
        check(!MapPolicy.visiblePin(true,true,false,false,"1234","4321"));
        check(!MapPolicy.visiblePin(true,true,false,false,"1234",""));
        check(!MapPolicy.visiblePin(true,true,false,false,"1234","01234"));
        check(!MapPolicy.visiblePin(true,true,false,false,"1234","1234 "));
        check(!MapPolicy.visiblePin(true,true,false,false,"1234","1234a"));
        check(!MapPolicy.visiblePin(true,true,false,false,"",""));
        check(!MapPolicy.visiblePin(true,true,false,false,null,null));
        check(!MapPolicy.visiblePin(true,true,false,false,"0000000000123",null));
        check(!MapPolicy.visiblePin(false,true,false,false,"1234","1234"));
        check(!MapPolicy.visiblePin(true,false,false,false,"1234","1234"));
        check(!MapPolicy.visiblePin(true,true,true,false,"1234","1234"));
        check(!MapPolicy.visiblePin(true,true,false,true,"1234","1234"));
        SaveReceipt draft=SaveReceipt.home("1234",false,false);
        check(draft.draft && draft.detail.contains("还没摆放") && draft.detail.contains("只有你"));
        check(!draft.detail.contains("已摆放") && draft.title.contains("草稿"));
        check("1234".equals(draft.number));
        check(!SaveReceipt.home("1234",true,false).draft);
        check(SaveReceipt.home("1234",true,true).detail.contains("已更新"));
        SaveReceipt saved=SaveReceipt.care("1234",false,5);
        check(!saved.draft && saved.detail.contains("+5"));
        check(!SaveReceipt.care("1234",true,5).detail.contains("+"));
        check(SaveReceipt.care("1234",true,0).title.contains("已存在"));
        check(SaveReceipt.care("1234",false,0).detail.contains("不再加分"));
        check(saved.beginRefresh());
        check(!saved.beginRefresh());
        check(draft.beginRefresh());
        saved.finishRefresh();
        check(saved.beginRefresh());
        check(!draft.beginRefresh());
        draft.finishRefresh();
        check(draft.beginRefresh());
        SpoolProof.Snapshot available=new SpoolProof.Snapshot(SpoolProof.Stage.ORIGINAL,true,true,false,0,null,null);
        SpoolProof.Snapshot absent=new SpoolProof.Snapshot(SpoolProof.Stage.BLOCKED,true,false,false,0,null,null);
        check(PairSummary.describe(SpoolProof.Stage.ORIGINAL,available,false).contains("选项：有"));
        check(PairSummary.describe(SpoolProof.Stage.BLOCKED,absent,false).contains("选项：无"));
        check(!PairSummary.describe(SpoolProof.Stage.BLOCKED,absent,false).contains("只读"));
        check(PairSummary.describe(SpoolProof.Stage.RECHECK,null,true).contains("无法确认"));
        check(PairSummary.describe(SpoolProof.Stage.MATCH,absent,true).contains("无法确认"));
        for(SpoolProof.Stage step:new SpoolProof.Stage[]{SpoolProof.Stage.MATCH,SpoolProof.Stage.WRITTEN}){
            SpoolProof.Snapshot known=new SpoolProof.Snapshot(step,true,false,true,133,"private-slug",new byte[]{1,2,3});
            String offline=PairSummary.describe(step,known,false),online=PairSummary.describe(step,known,true);
            check(offline.contains("还没得到服务器确认"));
            check(online.contains("已核对编号"));
            check(online.contains("133 字节"));
            check(online.split("\n").length==4 && !online.contains("\\n"));
            check(!offline.contains("private-slug") && !online.contains("private-slug"));
        }
        final String host = "https://trial.invalid", slug = "aabbccddeeff001122";
        final String valid = host + "/n/" + slug;
        check(MapPolicy.mode("GCJ02",31.2,121.4)==MapPolicy.Mode.DRAW);
        check(MapPolicy.mode("WGS84",31.2,121.4)==MapPolicy.Mode.TRANSLATE);
        check(MapPolicy.mode("WGS84",121.4,31.2)==MapPolicy.Mode.SKIP);
        check(MapPolicy.mode("WGS84",Double.NaN,0)==MapPolicy.Mode.SKIP);
        check(MapPolicy.mode("GCJ02",0,Double.POSITIVE_INFINITY)==MapPolicy.Mode.SKIP);
        check(MapPolicy.mode("GCJ02",0,180.1)==MapPolicy.Mode.SKIP);
        check(MapPolicy.mode(null,0,0)==MapPolicy.Mode.SKIP);
        check(MapPolicy.mode("unknown",0,0)==MapPolicy.Mode.SKIP);
        for(int i=0;i<16;i++)check(MapPolicy.ownPin((i&1)>0,(i&2)>0,(i&4)>0,(i&8)>0,"12345")==(i==3));
        check(!MapPolicy.ownPin(true,true,false,false,""));
        check(!MapPolicy.ownPin(true,true,false,false,null));
        double[] bj=MapPolicy.preview("WGS84",39.915,116.404);
        check(Math.abs(bj[0]-39.91640428150164)<1e-8);
        check(Math.abs(bj[1]-116.41024449916938)<1e-8);
        check(Arrays.equals(bj,MapPolicy.preview("GCJ02",bj[0],bj[1])));
        check(MapPolicy.preview("WGS84",51.50,-0.12)==null);
        check(MapPolicy.preview(null,30,120)==null);
        check(MapPolicy.preview("WGS84",Double.NaN,120)==null);
        check(slug.equals(RelayTagPolicy.slug(host,valid)));
        check(RelayTagPolicy.bound(host,"10368",valid,"10368",slug));
        check(!RelayTagPolicy.bound(host,"10368",valid,"10369",slug));
        check(!RelayTagPolicy.bound(host,"10368",valid,"10368","hw9m3q2ck6pv"));
        check(!RelayTagPolicy.bound(host,"10368",valid,"10368",null));
        check(!RelayTagPolicy.bound(host,"10368",valid,null,slug));
        check(!RelayTagPolicy.bound(host,"",valid,"",slug));
        check(!RelayTagPolicy.bound(host,null,valid,null,slug));
        check(!RelayTagPolicy.bound(host,"10368",valid+"?invite=x","10368",slug));
        check(!RelayTagPolicy.bound(host,"10368",host+"/n/../../","10368",null));
        check("hw9m3q2ck6pv".equals(RelayTagPolicy.slug(host,host+"/n/hw9m3q2ck6pv")));
        for(String bad : Arrays.asList(null, "", valid+"?invite=1",valid+"#x", valid+"/", valid+"/more",
                valid+"%00",valid.replace("https:", "http:"),valid.replace("trial.", "other."),
                valid.replace(".invalid", ".invalid.attacker"),valid.replace(".invalid", ".invalid@other"),
                host+"/n/1234",host+"/n/"+slug.toUpperCase(),host+"/nest/10364"))
            check(RelayTagPolicy.slug(host,bad)==null);
        byte[] blank = new byte[0], old = {0x01}, changed = {0x02};
        check(RelayTagPolicy.blank(blank));
        check(RelayTagPolicy.blank(new byte[]{(byte)0xd0,0,0}));
        check(!RelayTagPolicy.blank(null));
        check(!RelayTagPolicy.blank(new byte[]{(byte)0xd1,0,0}));
        check(!RelayTagPolicy.blank(new byte[]{(byte)0xd0,0,0,1}));
        check(!RelayTagPolicy.blank(new byte[]{(byte)0x90,0,0,0x50,0,0}));
        check(RelayTagPolicy.check(true,65,65,false,false,false,null,blank)==null);
        check(RelayTagPolicy.check(true,65,65,false,false,true,blank,blank)==null);
        check(RelayTagPolicy.check(false,65,65,false,false,true,blank,blank)!=null);
        check(RelayTagPolicy.check(true,64,65,false,false,true,blank,blank)!=null);
        check(RelayTagPolicy.check(true,80,65,true,false,false,null,old)!=null);
        check(RelayTagPolicy.check(true,80,65,true,true,true,null,old)!=null);
        check(RelayTagPolicy.check(true,80,65,true,true,true,old,changed)!=null);
        check(RelayTagPolicy.check(true,80,65,true,true,true,old,old)==null);
        check(!RelayTagPolicy.sameTag(true,null,null));
        check(!RelayTagPolicy.sameTag(true,null,blank));
        check(RelayTagPolicy.sameTag(true,null,old));
        check(!RelayTagPolicy.sameTag(false,null,old));
        check(!RelayTagPolicy.sameTag(false,old,changed));
        check(RelayTagPolicy.sameTag(false,old,old.clone()));
        check(!RelayTagPolicy.readBack(blank,blank));
        check(!RelayTagPolicy.readBack(null,null));
        check(!RelayTagPolicy.readBack(old,changed));
        check(RelayTagPolicy.readBack(old,old.clone()));
        check("NfcA · NdefFormatable".equals(RelayTagPolicy.techNames(new String[]{"android.nfc.tech.NfcA","android.nfc.tech.NdefFormatable"})));
        check("未提供".equals(RelayTagPolicy.techNames(new String[]{})));
        byte[] emptyEn={(byte)0xd1,1,3,'T',2,'e','n'};
        byte[] emptyPl={(byte)0xd1,1,3,'T',2,'p','l'};
        byte[] text={(byte)0xd1,1,4,'T',2,'e','n','x'};
        byte[] erased={(byte)0xd0,0,0};
        byte[] urlRecord={(byte)0xd1,1,2,'U',4,'x'};
        check(TagReadback.isSetupRecord(emptyEn));
        for(byte[] invalid:new byte[][]{null,blank,emptyPl,text,erased,urlRecord}){
            check(!TagReadback.isSetupRecord(invalid));
            boolean rejected=false;
            try{new TagReadback(SpoolProof.Change.INITIALIZE,invalid);}
            catch(IllegalArgumentException expected){rejected=true;}
            check(rejected);
        }
        TagReadback init=new TagReadback(SpoolProof.Change.INITIALIZE,emptyEn);
        check(!init.armReadOnly());
        check(init.start()&&!init.start());
        check(!init.compareOnConnection(emptyEn));
        check(!init.verifyNewDiscovery(emptyEn));
        check(init.armReadOnly()&&!init.armReadOnly());
        check(init.verifyNewDiscovery(emptyEn));
        check(!init.verifyNewDiscovery(emptyEn));
        TagReadback wrongLang=new TagReadback(SpoolProof.Change.INITIALIZE,emptyEn);
        check(wrongLang.start()&&wrongLang.armReadOnly());
        check(!wrongLang.verifyNewDiscovery(emptyPl)&&!wrongLang.verifyNewDiscovery(emptyEn));
        for(SpoolProof.Change operation:new SpoolProof.Change[]{SpoolProof.Change.WRITE,SpoolProof.Change.CLEAR}){
            byte[] same=operation==SpoolProof.Change.WRITE?urlRecord:erased;
            byte[] copy=same.clone();
            TagReadback ok=new TagReadback(operation,copy);
            copy[0]=0;
            check(ok.start()&&!ok.start());
            check(!ok.armReadOnly()&&!ok.verifyNewDiscovery(same));
            check(ok.compareOnConnection(same));
            check(!ok.compareOnConnection(same));
            check(ok.armReadOnly()&&!ok.armReadOnly());
            check(ok.verifyNewDiscovery(same)&&!ok.verifyNewDiscovery(same));
            for(byte[] bad:new byte[][]{null,blank,text,emptyPl,old}){
                TagReadback early=new TagReadback(operation,same);
                check(early.start()&&!early.compareOnConnection(bad));
                check(!early.armReadOnly()&&!early.verifyNewDiscovery(same));
                TagReadback late=new TagReadback(operation,same);
                check(late.start()&&late.compareOnConnection(same)&&late.armReadOnly());
                check(!late.verifyNewDiscovery(bad)&&!late.verifyNewDiscovery(same));
            }
            for(int stage=0;stage<4;stage++){
                TagReadback interrupted=new TagReadback(operation,same);
                if(stage>0)check(interrupted.start());
                if(stage>1)check(interrupted.compareOnConnection(same));
                if(stage>2)check(interrupted.armReadOnly());
                interrupted.close();
                check(!interrupted.start()&&!interrupted.compareOnConnection(same)
                    &&!interrupted.armReadOnly()&&!interrupted.verifyNewDiscovery(same));
            }
        }
        check(RelayTagPolicy.emptyText(emptyEn));
        check(RelayTagPolicy.emptyText(emptyPl));
        check(RelayTagPolicy.emptyText(new byte[]{(byte)0xd1,1,6,'T',5,'z','h','-','C','N'}));
        check(!RelayTagPolicy.blank(emptyEn));
        check(!RelayTagPolicy.emptyText(null));
        check(!RelayTagPolicy.emptyText(blank));
        check(!RelayTagPolicy.emptyText(old));
        check(!RelayTagPolicy.emptyText(text));
        check(!RelayTagPolicy.emptyText(new byte[]{(byte)0x91,1,3,'T',2,'e','n',0x50,0,0}));
        check(!RelayTagPolicy.emptyText(new byte[]{(byte)0xd1,1,3,'U',2,'e','n'}));
        check(!RelayTagPolicy.emptyText(new byte[]{(byte)0xd1,1,3,'T',1,'e','n'}));
        check(!RelayTagPolicy.emptyText(new byte[]{(byte)0xd1,1,3,'T',2,'e','-'}));
        check(!RelayTagPolicy.emptyText(new byte[]{(byte)0xd1,1,3,'T',2,'e',0}));
        check(!RelayTagPolicy.emptyText(new byte[]{(byte)0xd1,1,2,'T',2,'e','n'}));
        check(!RelayTagPolicy.emptyText(new byte[]{(byte)0xd1,1,3,'T',(byte)0x82,'e','n'}));
        check(!RelayTagPolicy.emptyText(new byte[]{(byte)0xd1,1,3,'T',0x42,'e','n'}));
        check(!RelayTagPolicy.emptyText(new byte[]{(byte)0xd9,1,3,0,'T',2,'e','n'}));
        check(RelayTagPolicy.check(true,70,68,true,true,true,emptyEn,emptyEn.clone())==null);
        check(RelayTagPolicy.check(true,70,68,true,true,true,emptyEn,emptyPl)!=null);
        check(RelayTagPolicy.check(true,70,68,true,true,true,emptyEn,text)!=null);
        check(RelayTagPolicy.check(true,67,68,true,true,true,emptyEn,emptyEn)!=null);
        check(RelayTagPolicy.check(false,70,68,true,true,true,emptyEn,emptyEn)!=null);
        check(!RelayTagPolicy.sameAddress(null,null));
        check(!RelayTagPolicy.sameAddress(slug,null));
        check(!RelayTagPolicy.sameAddress(null,slug));
        check(!RelayTagPolicy.sameAddress(slug,"aabbccddeeff001123"));
        check(RelayTagPolicy.sameAddress(slug,RelayTagPolicy.slug(host,valid)));
        check(!RelayTagPolicy.sameAddress(slug,RelayTagPolicy.slug(host,valid+"?x=1")));
        check(!RelayTagPolicy.sameAddress(slug,RelayTagPolicy.slug(host,valid+"#x")));
        check(!RelayTagPolicy.sameAddress(slug,RelayTagPolicy.slug(host,valid.replace(host,"https://other.invalid"))));
        // Unit checks of the page-local comparison and authorization rules only.
        // No emulator, virtual NFC service or manufactured tag event.
        byte[] id1={1,2,3,4},id2={1,2,3,5};
        SpoolProof pair=new SpoolProof((phase,info)->{});
        check(!pair.canWrite());
        check(pair.retryStage()==SpoolProof.Stage.START);
        check(!pair.needsReadback());
        check(!pair.accept(null,true,false,true,true));
        check(!pair.accept(blank,true,false,true,true));
        check(!pair.accept(id1,false,false,false,true));
        check(!pair.accept(id1,true,false,true,false));
        check(pair.accept(id1,true,false,true,true));
        check(pair.retryStage()==SpoolProof.Stage.RECHECK);
        check(!pair.accept(id2,true,true,false,true));
        check(!pair.accept(id2,true,true,false,false));
        check(pair.accept(id1,false,true,false,true));
        check(!pair.canWrite());
        check(!pair.accept(new byte[]{3},true,true,false,true));
        check(SpoolProof.classify(null,slug,old,false,0,0)==SpoolProof.Stage.ADDRESS);
        check(SpoolProof.classify(slug,slug,old,false,0,0)==SpoolProof.Stage.MATCH);
        check(SpoolProof.classify(slug,"other",old,true,100,67)==SpoolProof.Stage.OCCUPIED);
        check(SpoolProof.classify(slug,null,text,true,100,67)==SpoolProof.Stage.OCCUPIED);
        check(SpoolProof.classify(slug,null,null,true,100,67)==SpoolProof.Stage.OCCUPIED);
        check(SpoolProof.classify(slug,null,emptyPl,true,67,67)==SpoolProof.Stage.READY);
        check(SpoolProof.classify(slug,null,blank,true,67,67)==SpoolProof.Stage.READY);
        check(SpoolProof.classify(slug,null,blank,true,66,67)==SpoolProof.Stage.UNUSABLE);
        check(SpoolProof.classify(slug,null,blank,false,100,67)==SpoolProof.Stage.UNUSABLE);
        check(SpoolProof.classify(slug,null,blank,true,100,0)==SpoolProof.Stage.UNUSABLE);
        for(SpoolProof.Stage state:SpoolProof.Stage.values()){
            pair.report(state,"");
            check(pair.canWrite()==(state==SpoolProof.Stage.READY));
            check(pair.needsReadback()==java.util.EnumSet.of(SpoolProof.Stage.ORIGINAL,
                SpoolProof.Stage.RECHECK,SpoolProof.Stage.READY,SpoolProof.Stage.ADDRESS).contains(state));
        }
        pair.report(SpoolProof.Stage.READY,"");
        pair.report(SpoolProof.Stage.RECHECK,"");
        check(!pair.canWrite()&&pair.needsReadback());
        check(!pair.accept(id2,true,true,false,true)&&pair.accept(id1,true,true,false,true));
        pair.report(SpoolProof.Stage.READY,"");
        pair.close();
        check(!pair.needsReadback());
        check(!pair.canWrite());
        check(!pair.accept(id1,true,true,false,true));
        check(Arrays.equals(id1,new byte[]{1,2,3,4}));
        SpoolProof fresh=new SpoolProof((phase,info)->{});
        SpoolProof.Snapshot raw=new SpoolProof.Snapshot(SpoolProof.Stage.ORIGINAL,true,true,false,0,null,null);
        check(!fresh.canInitialize(true,true));
        check(fresh.accept(id1,true,false,true,true));
        check(!fresh.canInitialize(true,false));
        check(!fresh.canInitialize(false,true));
        check(fresh.canInitialize(true,true));
        check(!fresh.formatPending());
        fresh.report(SpoolProof.Stage.ORIGINAL,"",raw);
        check(!fresh.consume(raw,SpoolProof.Change.WRITE,slug,64));
        check(!fresh.consume(raw,SpoolProof.Change.CLEAR,null,3));
        check(!raw.unchanged(false,true,false,null));
        check(!raw.unchanged(true,false,false,null));
        check(!raw.unchanged(true,true,true,blank));
        check(raw.unchanged(true,true,false,null));
        check(!fresh.consume(raw,SpoolProof.Change.INITIALIZE,null,3));
        check(fresh.consume(raw,SpoolProof.Change.INITIALIZE,slug,3));
        check(fresh.formatPending());
        check(!fresh.canInitialize(true,true));
        check(!fresh.consume(raw,SpoolProof.Change.INITIALIZE,slug,3));
        fresh.report(SpoolProof.Stage.ORIGINAL,"",raw);
        check(!fresh.consume(raw,SpoolProof.Change.INITIALIZE,slug,3));
        check(!fresh.accept(id2,true,true,false,false));
        check(fresh.accept(id1,true,true,false,false));
        check(!fresh.formatPending());
        SpoolProof.Snapshot vacant=new SpoolProof.Snapshot(SpoolProof.Stage.READY,true,false,true,716,null,emptyEn);
        SpoolProof.Snapshot different=new SpoolProof.Snapshot(SpoolProof.Stage.READY,true,false,true,716,null,emptyPl);
        fresh.report(SpoolProof.Stage.READY,"",vacant);
        check(vacant.placeholder);
        check(vacant.unchanged(true,false,true,emptyEn));
        check(!vacant.unchanged(false,false,true,emptyEn));
        check(!vacant.unchanged(true,false,true,emptyPl));
        check(!vacant.unchanged(true,false,false,emptyEn));
        check(!fresh.consume(different,SpoolProof.Change.CLEAR,null,3));
        check(!fresh.consume(vacant,SpoolProof.Change.WRITE,null,67));
        check(!fresh.consume(vacant,SpoolProof.Change.WRITE,slug,717));
        check(!fresh.consume(vacant,SpoolProof.Change.INITIALIZE,null,3));
        check(fresh.consume(vacant,SpoolProof.Change.WRITE,slug,67));
        check(!fresh.consume(vacant,SpoolProof.Change.WRITE,slug,67));
        check(!fresh.canWrite() && fresh.needsReadback());
        fresh.report(SpoolProof.Stage.READY,"",vacant);
        check(fresh.consume(vacant,SpoolProof.Change.CLEAR,null,3));
        check(!fresh.consume(vacant,SpoolProof.Change.CLEAR,null,3));
        SpoolProof.Snapshot cleared=new SpoolProof.Snapshot(SpoolProof.Stage.READY,true,false,true,716,null,new byte[]{(byte)0xd0,0,0});
        check(!cleared.permits(SpoolProof.Change.CLEAR,null,3));
        check(cleared.permits(SpoolProof.Change.WRITE,slug,716));
        for(SpoolProof.Stage state : new SpoolProof.Stage[]{SpoolProof.Stage.MATCH,SpoolProof.Stage.WRITTEN}){
            SpoolProof.Snapshot own=new SpoolProof.Snapshot(state,true,false,true,716,slug,old);
            check(own.permits(SpoolProof.Change.CLEAR,slug,3));
            check(!own.permits(SpoolProof.Change.CLEAR,null,3));
            check(!own.permits(SpoolProof.Change.CLEAR,"other",3));
            check(!own.permits(SpoolProof.Change.WRITE,slug,67));
            check(!own.unchanged(true,true,true,changed));
            check(!new SpoolProof.Snapshot(state,true,false,false,716,slug,old).permits(SpoolProof.Change.CLEAR,slug,3));
        }
        for(SpoolProof.Stage state : new SpoolProof.Stage[]{SpoolProof.Stage.UNUSABLE,SpoolProof.Stage.OCCUPIED,
                    SpoolProof.Stage.BLOCKED,SpoolProof.Stage.ADDRESS,SpoolProof.Stage.RECHECK}){
            SpoolProof.Snapshot blocked=new SpoolProof.Snapshot(state,true,true,true,716,slug,emptyEn);
            for(SpoolProof.Change kind:SpoolProof.Change.values())check(!blocked.permits(kind,slug,3));
        }
        SpoolProof seen=new SpoolProof((phase,info)->{});
        check(seen.accept(id1,true,true,false,true));
        check(!seen.canInitialize(true,true));
        seen.report(SpoolProof.Stage.READY,"",vacant);
        seen.close();
        check(seen.current()==null && !seen.consume(vacant,SpoolProof.Change.WRITE,slug,67));
        check(!seen.accept(id1,true,true,false,true));
        fresh.close();
        // 0.9.4: INITIALIZE then VERIFY flow with setup record.
        SpoolProof initProof=new SpoolProof((phase,info)->{});
        check(initProof.accept(id1,true,false,true,true));
        SpoolProof.Snapshot rawTag=new SpoolProof.Snapshot(SpoolProof.Stage.ORIGINAL,true,true,false,0,null,null);
        initProof.report(SpoolProof.Stage.ORIGINAL,"",rawTag);
        check(initProof.canInitialize(true,true));
        check(initProof.consume(rawTag,SpoolProof.Change.INITIALIZE,slug,7));
        check(initProof.formatPending());
        // After format, tag should be recognized as NDEF with setup record
        check(initProof.accept(id1,false,true,false,true));
        SpoolProof.Snapshot formatted=new SpoolProof.Snapshot(SpoolProof.Stage.READY,false,false,true,716,null,emptyEn);
        check(formatted.placeholder);
        check(formatted.permits(SpoolProof.Change.WRITE,slug,67));
        check(!formatted.permits(SpoolProof.Change.INITIALIZE,slug,7));
        initProof.report(SpoolProof.Stage.READY,"",formatted);
        check(initProof.canWrite());
        check(initProof.consume(formatted,SpoolProof.Change.WRITE,slug,67));
        initProof.report(SpoolProof.Stage.RECHECK,"");
        initProof.close();
        // Verify TagReadback INITIALIZE phase transitions
        TagReadback initVerify=new TagReadback(SpoolProof.Change.INITIALIZE,emptyEn);
        check(initVerify.start());
        check(!initVerify.start());
        check(initVerify.armReadOnly());
        check(!initVerify.armReadOnly());
        check(initVerify.verifyNewDiscovery(emptyEn));
        check(!initVerify.verifyNewDiscovery(emptyEn));
        initVerify.close();
        check("10367".equals(RelayTagPolicy.guestNumber("/nest/10367")));
        for(String wrong:new String[]{null,"/nest/010367","/nest/10367?join","//host/nest/1","/nest/1#secret","/nest/1/","https://other/nest/1"})
            check(RelayTagPolicy.guestNumber(wrong)==null);
        check(SaveReceipt.home("10367",true,false).newlyPlaced);
        check(!SaveReceipt.home("10367",true,true).newlyPlaced);
        check(!SaveReceipt.home("10367",false,false).newlyPlaced);
        check(!SaveReceipt.care("10367",false,5).newlyPlaced);
        System.out.println("PASS "+checks+" checks: same-card state, empty NDEF/text, URI, capacity, protection, readback, server binding, map CRS, focused visibility, save receipt and read retry and INITIALIZE-VERIFY flow. No device or RF exercised.");
    }
}
