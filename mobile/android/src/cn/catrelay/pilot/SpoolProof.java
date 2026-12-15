package cn.catrelay.pilot;

import java.util.Arrays;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.BiConsumer;

/** A single, RAM-only pairing. A tag ID prevents mix-ups, never grants access. */
final class SpoolProof {
    enum Stage { START, ORIGINAL, REUSABLE, BLOCKED, RECHECK, READY, ADDRESS, OCCUPIED, UNUSABLE, MATCH, WRITTEN }
    enum Change { ERASE, INITIALIZE, CLEAR, WRITE }
    private byte[] first;
    private PairCheckpoint checkpoint;
    private Change pendingChange, verifiedPreparation;
    private boolean verifiedWrite, zeroRead, mappingRead;
    private String initialMark;
    private boolean spoolOnly, historical;
    synchronized boolean expectsMarker(){
        return spoolOnly && mappingRead && checkpoint!=null &&
            (checkpoint.step.equals("MAPPED")||checkpoint.step.equals("RESUMED_MAP")||checkpoint.step.equals("SPOOL_READY"));
    }
    synchronized void pinAttempt(String number) {
        if(!closed && first!=null && checkpoint==null)
            checkpoint=PairCheckpoint.start(number,"ARMED",System.currentTimeMillis(),first);
    }
    synchronized void rawProgress(boolean mapped){
        if(closed || checkpoint==null || pendingChange!=Change.ERASE)return;
        if(mapped)mappingRead=true;
        else {zeroRead=true;historical=false;}
        checkpoint=checkpoint.advance(mapped?(zeroRead?"MAPPED":"RESUMED_MAP"):"ZERO");
    }
    synchronized String rawStatus(){
        if(historical&&first==null)return "";
        String zero=zeroRead?"已核实 47 个数据块全部清空。":"";
        return (historical?"上次同卡记录　":"")+zero+(mappingRead?"已核对贴片格式，须再碰确认手机能用。":"");
    }
    synchronized void verifiedOperation(Change change){
        if(closed||change==null||pendingChange!=change)return;
        if(change==Change.WRITE)verifiedWrite=true;
        else verifiedPreparation=change;
        pendingChange=null;
    }
    synchronized String receipt(boolean confirmed){
        if(closed)return "";
        if(historical&&first==null)return "尚未核实上次的贴片。请先拿开，再碰原来的那张。";
        String prep;
        if(verifiedPreparation==Change.CLEAR)prep="旧记录已替换，再碰时读到空记录。";
        else if(verifiedPreparation==Change.INITIALIZE)prep="初始化后再碰，读到空记录。不能据此确认其他存储内容已擦除。";
        else if(verifiedPreparation==Change.ERASE)
            prep=(historical?"上次同卡记录　":"")+(zeroRead?"已核实 47 个数据块全部清空。":"未记录原始清除过程。")+"标准格式已核对，再碰后读到了可写空贴片。";
        else if(mappingRead||zeroRead)prep=rawStatus();
        else if(pendingChange==Change.CLEAR || pendingChange==Change.INITIALIZE || pendingChange==Change.ERASE)prep="准备结果尚未核实。";
        else if(stage==Stage.READY)prep="贴片里没有需要清空的文字。";
        else prep="本次未核实清空结果。";
        String url=verifiedWrite?"写入后两次读回一致。":
            (stage==Stage.MATCH||stage==Stage.ADDRESS)?"已读到原有猫窝网址，未重复写入。":"尚未核实猫窝网址。";
        String server=confirmed && (stage==Stage.MATCH||stage==Stage.WRITTEN)
            ?"网址与猫窝编号相符。":"还没有确认关联。";
        return (initialMark==null?"":"起始内容校验码　"+initialMark+"\n")+"贴片准备　"+prep+"\n网址核对　"+url+"\n服务器　"+server;
    }
    synchronized PairCheckpoint checkpoint(){return checkpoint;}
    synchronized void recordAttempt(String number,Change change){
        if(closed || first==null || number==null)return;
        pendingChange=change;
        verifiedWrite=false;
        if(change!=Change.WRITE)verifiedPreparation=null;
        if(change==Change.INITIALIZE)triedFormat=true;
        String step=change==Change.WRITE&&verifiedPreparation==Change.ERASE&&zeroRead?"SPOOL_WRITE":change.name();
        if(change==Change.ERASE && zeroRead)step="ZERO";
        checkpoint=PairCheckpoint.start(number,step,System.currentTimeMillis(),first);
    }
    synchronized void finishCheckpoint(){checkpoint=null;}
    synchronized boolean matchCurrent(Snapshot seen,String expected){
        if(closed || stage!=Stage.ADDRESS || seen==null || seen!=snapshot)return false;
        Snapshot match=seen.matched(expected);
        if(match==null)return false;
        stage=Stage.MATCH;
        snapshot=match;
        return true;
    }
    synchronized boolean resumeFor(PairCheckpoint hint){
        if(closed||hint==null)return false;
        if(first!=null && !hint.matches(first))return false;
        checkpoint=hint;
        historical=true;
        spoolOnly=hint.step.equals("ERASE")||hint.step.equals("ZERO")||hint.step.equals("MAPPED")
                ||hint.step.equals("RESUMED_MAP")||hint.step.startsWith("SPOOL_");
        triedFormat="INITIALIZE".equals(hint.step);
        zeroRead="ZERO".equals(hint.step)||"MAPPED".equals(hint.step)||hint.step.startsWith("SPOOL_");
        mappingRead="MAPPED".equals(hint.step)||"RESUMED_MAP".equals(hint.step)||hint.step.startsWith("SPOOL_");
        if(hint.step.startsWith("SPOOL_"))verifiedPreparation=Change.ERASE;
        return true;
    }
    private boolean closed, triedFormat, sawNdef, inspectedClassic, inspectedFormat;
    private Stage stage=Stage.START;
    private Snapshot snapshot;
    private final BiConsumer<Stage,String> listener;
    SpoolProof(BiConsumer<Stage,String> listener){this.listener=listener;}

    synchronized boolean accept(byte[] id,boolean classic1k,boolean ndef,boolean offered,boolean inspection){
        if(closed || !StandardEntry.validId(id) || (spoolOnly && !classic1k)
                || (!classic1k && StandardEntry.route(ndef,offered,false)==StandardEntry.Route.BLOCKED))return false;
        if(first==null){
            if(!inspection || (checkpoint!=null && !checkpoint.matches(id)))return false;
            first=id.clone();
        }
        if(!RelayTagPolicy.sameTag(false,first,id))return false;
        if(inspection){
            if(checkpoint!=null && checkpoint.step.equals("ARMED"))triedFormat=false;
            inspectedClassic=classic1k;
            inspectedFormat=!ndef && offered;
        }
        if(ndef)sawNdef=true;
        return true;
    }
    synchronized void close(){
        closed=true;
        if(first!=null)Arrays.fill(first,(byte)0);
        first=null;
        snapshot=null;
    }
    synchronized Stage retryStage(){return first==null ? Stage.START:Stage.RECHECK;}
    synchronized boolean canWrite(){return !closed && first!=null && stage==Stage.READY;}
    synchronized boolean formatPending(){
        return !closed && triedFormat && !sawNdef && first!=null && stage==Stage.RECHECK;
    }
    synchronized boolean needsReadback(){
        return !closed && first!=null && (stage==Stage.ORIGINAL || stage==Stage.READY
                || stage==Stage.RECHECK || stage==Stage.ADDRESS);
    }
    synchronized boolean canInitialize(boolean classic,boolean offered){
        return classic==inspectedClassic && StandardEntry.allowFormat(!closed,first!=null,sawNdef,
                triedFormat,inspectedFormat && offered);
    }
    synchronized boolean rawAllowed(){
        return first!=null && first.length==4 && !closed && !sawNdef && inspectedClassic;
    }
    synchronized void report(Stage state,String info){ report(state,info,null); }
    synchronized void report(Stage state,String info,Snapshot next){
        if(closed)return;
        snapshot=next;
        if(next!=null && next.raw!=null){
            spoolOnly=true;
            if(initialMark==null)initialMark=next.raw.mark();
            if(next.raw.hasMaterial){
                zeroRead=mappingRead=historical=false;
                verifiedPreparation=null;
            }
        }
        if(checkpoint!=null && next!=null && state==next.stage){
            if(state==Stage.READY){
                if(mappingRead && next.classic && TagReadback.isSetupRecord(next.prior))verifiedPreparation=Change.ERASE;
                checkpoint=checkpoint.advance(verifiedPreparation==Change.ERASE&&zeroRead?"SPOOL_READY":"READY");
            }
            else if(state==Stage.WRITTEN||state==Stage.MATCH||state==Stage.ADDRESS)
                checkpoint=checkpoint.advance(verifiedPreparation==Change.ERASE&&zeroRead?"SPOOL_VERIFY":"VERIFY");
        }
        stage=state;
        listener.accept(state,info);
    }
    synchronized Snapshot current(){return closed ? null:snapshot;}

    /** Consume the exact inspection the person confirmed. Never re-arm on resume. */
    synchronized boolean consume(Snapshot inspected,Change action,String liveSlug,int bytesNeeded){
        if(closed || first==null || inspected==null || snapshot!=inspected || stage!=inspected.stage
                || !inspected.permits(action,liveSlug,bytesNeeded))return false;
        if(action==Change.ERASE && !rawAllowed())return false;
        if(action==Change.INITIALIZE){
            if(!canInitialize(inspected.classic,inspected.formatable))return false;
            triedFormat=true;
        }
        snapshot=null;
        stage=Stage.RECHECK;
        return true;
    }

    static Stage classify(String expected,String actual,byte[] data,boolean writable,int size,int needed){
        if(actual!=null){
            if(expected==null)return Stage.ADDRESS;
            return RelayTagPolicy.sameAddress(actual,expected)?Stage.MATCH:Stage.OCCUPIED;
        }
        if(!RelayTagPolicy.blank(data)&&!RelayTagPolicy.emptyText(data))return Stage.OCCUPIED;
        return writable && size>=needed && needed>0 ? Stage.READY:Stage.UNUSABLE;
    }

    // Explicit recycling is limited to a single, writable plain text record on an owner's old spool.
    // Never offer this path on a URI, an Android app record, a multi-record message or an unknown type.
    static Stage forInspection(Stage original,boolean classic,boolean writable,boolean singleText,
                               boolean hasAddress, int capacity,int needed){
        if(original!=Stage.OCCUPIED || !classic || !writable || !singleText || hasAddress)return original;
        return needed>0 && capacity>=needed?Stage.REUSABLE:Stage.UNUSABLE;
    }
    private static byte[] digest(byte[] bytes){
        try{return MessageDigest.getInstance("SHA-256").digest(bytes);}
        catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    /** A reusable text record keeps a session-only fingerprint, never its content. */
    static final class Snapshot {
        final Stage stage;
        final boolean classic,formatable,eraseable,writable,placeholder;
        final int capacity;
        final SpoolErase.Scan raw;
        final String slug;
        private final byte[] prior, fingerprint;
        Snapshot(Stage stage,boolean classic,boolean formatable,boolean writable,int capacity,
                 String slug,byte[] bytes){
            this(stage,classic,formatable,null,writable,capacity,slug,bytes);
        }
        Snapshot(Stage stage,boolean classic,boolean formatable,SpoolErase.Scan raw,
                 boolean writable,int capacity,String slug,byte[] bytes){
            this.stage=stage;this.classic=classic;this.formatable=formatable;this.raw=raw;this.eraseable=raw!=null && raw.kind!=SpoolErase.Kind.MAPPED;
            this.writable=writable;this.capacity=capacity;
            boolean own=stage==Stage.MATCH || stage==Stage.WRITTEN;
            this.slug=own || stage==Stage.ADDRESS ? slug : null;
            prior=bytes!=null && (own || stage==Stage.READY || stage==Stage.ADDRESS)?bytes.clone():null;
            fingerprint=stage==Stage.REUSABLE && classic && writable && slug==null && bytes!=null &&
                    !RelayTagPolicy.blank(bytes) && !RelayTagPolicy.emptyText(bytes) ? digest(bytes) : null;
            placeholder=RelayTagPolicy.emptyText(prior);
        }
        Snapshot matched(String expected){
            if(stage!=Stage.ADDRESS || prior==null || !RelayTagPolicy.sameAddress(slug,expected))return null;
            return new Snapshot(Stage.MATCH,classic,false,writable,capacity,slug,prior);
        }
        boolean permits(Change action,String liveSlug,int needed){
            if(action==Change.INITIALIZE)
                return stage==Stage.ORIGINAL && formatable && prior==null
                        && liveSlug!=null && needed>0;
            if(action==Change.ERASE)
                return stage==Stage.ORIGINAL && classic && eraseable && !formatable && prior==null
                        && liveSlug!=null && needed>0 && needed<=716;
            if(stage==Stage.REUSABLE)return action==Change.CLEAR && liveSlug!=null && fingerprint!=null
                    && needed>0 && capacity>=needed && writable;
            if(prior==null || !writable || needed<=0 || capacity<needed)return false;
            if(action==Change.WRITE)
                return liveSlug!=null && stage==Stage.READY && (placeholder||RelayTagPolicy.blank(prior));
            if(action==Change.CLEAR)
                return (stage==Stage.READY && placeholder)
                        || ((stage==Stage.MATCH||stage==Stage.WRITTEN) && RelayTagPolicy.sameAddress(slug,liveSlug));
            return false;
        }
        boolean unchanged(boolean isClassic,boolean offered,boolean hasNdef,byte[] bytes){
            if(isClassic!=classic)return false;
            if(stage==Stage.ORIGINAL)return !hasNdef && bytes==null && formatable && offered && raw==null;
            if(stage==Stage.REUSABLE)return hasNdef && fingerprint!=null && bytes!=null
                    && MessageDigest.isEqual(fingerprint,digest(bytes));
            return hasNdef && prior!=null && Arrays.equals(prior,bytes);
        }
    }
}
