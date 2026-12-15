package cn.catrelay.pilot;

final class PrepareFlow {

    enum Stage {
        INSPECT, CONFIRM, PREPARE, VERIFY_EMPTY, READY,
        WRITE, VERIFY_URL, LOOKUP, BOUND, STOPPED
    }

    private Stage stage;

    private PrepareFlow() {
        this.stage = Stage.INSPECT;
    }

    static PrepareFlow create() {
        return new PrepareFlow();
    }

    Stage stage() {
        return stage;
    }

    boolean isBound() {
        return stage == Stage.BOUND;
    }

    void stop() {
        stage = Stage.STOPPED;
    }

    private String home, address;

    boolean pin(String number,String url){
        if(stage!=Stage.CONFIRM || number==null || !number.matches("[1-9][0-9]{0,11}") ||
                url==null || !url.startsWith("https://")){stop();return false;}
        home=number;address=url;
        return true;
    }
    boolean matches(String number,String url){
        return home!=null && home.equals(number) && address.equals(url);
    }

    private void move(Stage from,boolean ok,Stage to){
        stage=stage==from && ok ? to:Stage.STOPPED;
    }
    void begin(boolean canFormat,boolean writableRecord,boolean existingHome,boolean hasRoom){
        move(Stage.INSPECT,(canFormat!=writableRecord) && !existingHome && hasRoom,Stage.CONFIRM);
    }
    void approve(boolean owner,boolean consent,boolean addressOk){
        move(Stage.CONFIRM,owner && consent && addressOk,Stage.PREPARE);
    }
    void prepared(boolean ok){move(Stage.PREPARE,ok,Stage.VERIFY_EMPTY);}
    void empty(boolean verified){move(Stage.VERIFY_EMPTY,verified,Stage.READY);}
    void write(boolean confirmed,boolean addressUnchanged){
        move(Stage.READY,confirmed && addressUnchanged,Stage.WRITE);
    }
    void wrote(boolean readBack){move(Stage.WRITE,readBack,Stage.VERIFY_URL);}
    void verify(boolean sameTagAndUrl){move(Stage.VERIFY_URL,sameTagAndUrl,Stage.LOOKUP);}
    void resolved(boolean networkOk,boolean matched){
        if(stage==Stage.LOOKUP && !networkOk)return;
        move(Stage.LOOKUP,networkOk && matched,Stage.BOUND);
    }
}
