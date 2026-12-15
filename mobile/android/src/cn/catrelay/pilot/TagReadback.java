package cn.catrelay.pilot;

import java.util.Arrays;

/** One receipt per operation. No tag identity or personal content is persisted. */
final class TagReadback {
    enum Phase { NEW, CHECK_NOW, REMOVE, CHECK_AGAIN, VERIFIED, STOPPED }
    private final SpoolProof.Change action;
    private final byte[] expected;
    private Phase phase=Phase.NEW;

    /** Only a standard format with no first message uses this receipt. Normal writes always require bytes. */
    static TagReadback blankFormat(){return new TagReadback();}
    static TagReadback blankErase(){return new TagReadback(SpoolProof.Change.ERASE,SpoolErase.marker());}
    private TagReadback(){
        action=SpoolProof.Change.INITIALIZE;
        expected=new byte[0];
    }
    TagReadback(SpoolProof.Change action, byte[] bytes){
        this.action=action;
        if(action==null || bytes==null || bytes.length==0
                || ((action==SpoolProof.Change.INITIALIZE || action==SpoolProof.Change.ERASE) && !isSetupRecord(bytes))
                || (action==SpoolProof.Change.CLEAR && !RelayTagPolicy.blank(bytes))
                || (action==SpoolProof.Change.WRITE && (RelayTagPolicy.blank(bytes)||RelayTagPolicy.emptyText(bytes))))
            throw new IllegalArgumentException("Invalid NFC operation");
        expected=bytes.clone();
    }
    // NFC Forum single UTF-8 text record, language "en", no text. No other records.
    static boolean isSetupRecord(byte[] bytes){
        return Arrays.equals(bytes,new byte[]{(byte)0xd1,1,3,'T',2,'e','n'});
    }
    synchronized boolean start(){
        if(phase!=Phase.NEW)return false;
        // After format the old discovery object has no Ndef interface. Rediscover it.
        phase=action==SpoolProof.Change.INITIALIZE||action==SpoolProof.Change.ERASE?Phase.REMOVE:Phase.CHECK_NOW;
        return true;
    }
    synchronized boolean compareOnConnection(byte[] bytes){
        if(phase!=Phase.CHECK_NOW)return false;
        phase=RelayTagPolicy.readBack(expected,bytes)?Phase.REMOVE:Phase.STOPPED;
        return phase==Phase.REMOVE;
    }
    synchronized boolean armReadOnly(){
        if(phase!=Phase.REMOVE)return false;
        phase=Phase.CHECK_AGAIN;
        return true;
    }
    synchronized boolean verifyNewDiscovery(byte[] bytes){
        if(phase!=Phase.CHECK_AGAIN)return false;
        phase=((action==SpoolProof.Change.INITIALIZE||action==SpoolProof.Change.ERASE) && expected.length==0
                ? RelayTagPolicy.blank(bytes)
                : RelayTagPolicy.readBack(expected,bytes))?Phase.VERIFIED:Phase.STOPPED;
        Arrays.fill(expected,(byte)0);
        return phase==Phase.VERIFIED;
    }
    synchronized boolean verified(){return phase==Phase.VERIFIED;}
    synchronized void close(){
        Arrays.fill(expected,(byte)0);
        phase=Phase.STOPPED;
    }
}
