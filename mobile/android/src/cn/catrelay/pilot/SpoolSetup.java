package cn.catrelay.pilot;

import android.app.AlertDialog;
import android.app.Dialog;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.function.Consumer;

import static cn.catrelay.pilot.MainActivity.*;
import static cn.catrelay.pilot.SpoolProof.Change;
import static cn.catrelay.pilot.SpoolProof.Stage;

/** Shared by 制作, 接力 and the shelter manager. No third-party writer or clipboard handoff. */
final class SpoolSetup {
    private final MainActivity a;
    private final Hardware hardware;
    private final LinearLayout panel;
    private SpoolProof proof;
    private PrepareFlow flow;
    private void endFlow(){
        if(flow!=null)flow.stop();
        flow=null;offerAfterFormat=false;
    }
    private Stage stage=Stage.START;
    private String number, message="";
    private boolean closed,pending,confirmed,offerAfterFormat;
    private int request;
    private Dialog dialog;

    SpoolSetup(MainActivity activity,Hardware hardware,LinearLayout body,String number){
        this.a=activity;this.hardware=hardware;this.number=number;
        proof=new SpoolProof(this::result);
        a.hero(body,"guide/black-cat-nfc.png","猫窝门旁的固定标牌",92);
        panel=a.col();a.add(body,panel,8);
        recoverFor(number);
        render();
    }
    private void recoverFor(String home){
        if(home==null||!a.member||!mine(a.home(home)))return;
        String raw=a.pairHint(home);
        if(raw==null)return;
        PairCheckpoint hint=PairCheckpoint.parse(raw,home,System.currentTimeMillis());
        if(hint==null){a.savePairHint(home,null);return;}
        // Re-entering a flow pins this phone to the previous tag for the next read.
        // Neither the checkpoint nor old screen state may arm an operation.
        if(!proof.resumeFor(hint) || stage==Stage.ORIGINAL){
            proof.close();
            proof=new SpoolProof(this::result);
            proof.resumeFor(hint);
            endFlow();stage=Stage.START;confirmed=false;
        }
        String left;
        switch(hint.step){
            case "INITIALIZE": left="上次停在初始化，结果还没确认。";break;
            case "ARMED": left="上次停在等待碰卡。";break;
            case "ZERO": left="上次已核实 47 个数据块清空，还须核对贴片格式。";break;
            case "RESUMED_MAP": case "MAPPED": left="已读回标准格式，还需确认手机能写入。";break;
            case "SPOOL_READY": case "SPOOL_WRITE": case "SPOOL_VERIFY":
                left="上次已确认贴片可用，还要检查猫窝网址。";break;
            case "ERASE": left="上次停在擦除旧耗材，结果还没确认。";break;
            case "CLEAR": left="上次停在清空，结果还没确认。";break;
            case "READY": left="上次读到了空记录，还没核对网址。";break;
            case "WRITE": left="上次写入后还没核对结果。";break;
            default:left="上次还没完成服务器核对。";
        }
        message=left+" 拿出刚才那张贴片，先检查。不会自动重写。";
    }
    private void saveProgress(){
        PairCheckpoint hint=proof.checkpoint();
        if(hint!=null && hint.number.equals(number) && a.member && mine(a.home(number)))
            a.savePairHint(number,hint.encode());
    }
    private void finished(){
        proof.finishCheckpoint();
        if(number!=null)a.savePairHint(number,null);
    }
    void close(){
        closed=true;request++;endFlow();
        if(dialog!=null)dialog.dismiss();
        hardware.cancelScan();proof.close();
    }
    void pause(){
        offerAfterFormat=false;
        request++;
        if(dialog!=null)dialog.dismiss();
        if(pending){
            pending=false;
            if(needsServer())message="核对中断了。回到这里后可以只查服务器，不用再碰贴片。";
            render();
        }
    }
    boolean keepPairForReadback(){
        if(closed||!proof.needsReadback())return false;
        pause();hardware.cancelScan();
        proof.report(Stage.RECHECK,"收到了猫窝链接。请拿开贴片，再读同一张，看看实际写进去了什么。");
        return true;
    }
    private void result(Stage next,String detail){
        if(closed)return;
        stage=next;message=detail;confirmed=false;
        saveProgress();
        if(flow!=null && next==Stage.READY){
            flow.empty(proof.canWrite() && proof.current()!=null && proof.current().writable);
            if(flow.stage()!=PrepareFlow.Stage.READY){endFlow();proof.report(Stage.RECHECK,"未确认空记录，请再读一次。");return;}
            message="再碰同一张，已确认贴片为空、可写且放得下网址。请拿开贴片，再确认写入。";
        }else if(flow!=null && next==Stage.WRITTEN){
            flow.verify(proof.current()!=null && proof.current().slug!=null);
            if(flow.stage()!=PrepareFlow.Stage.LOOKUP){endFlow();proof.report(Stage.RECHECK,"未完成网址核对，请再读一次。");return;}
        }else if(next!=Stage.RECHECK)endFlow();
        if(needsServer()){verifyBinding();return;}
        if(next==Stage.ADDRESS && number!=null)
            message="读到了猫窝网址，选好自己的猫窝后就能核对。";
        render();
        // A successful blank readback can show the write confirmation. It never authorizes a write.
        if(offerAfterFormat){
            offerAfterFormat=false;
            if(next==Stage.READY&&proof.canWrite()&&number!=null)write();
        }
    }
    private boolean needsServer(){
        return !confirmed && (stage==Stage.MATCH || stage==Stage.WRITTEN ||
            (stage==Stage.ADDRESS && number!=null && proof.current()!=null && proof.current().slug!=null));
    }
    private void verifyBinding(){
        SpoolProof.Snapshot snap=proof.current();
        if(!needsServer()||snap==null||snap.slug==null||number==null){
            proof.report(Stage.RECHECK,"还没读到有效的猫窝网址，请重新检查。");return;
        }
        message="读到了贴片里的网址。等服务器确认编号后再安装。";
        withAddress(url->{
            if(snap!=proof.current())return;
            String expected=RelayTagPolicy.slug(a.origin,url);
            if(stage==Stage.ADDRESS){
                if(!proof.matchCurrent(snap,expected)){
                    proof.report(Stage.OCCUPIED,"这是另一个猫窝的网址。原来的网址还在，没有改写。");
                    return;
                }
                stage=Stage.MATCH;
            }
            confirmed=RelayTagPolicy.sameAddress(snap.slug,expected);
            if(flow!=null){
                flow.resolved(true,confirmed && flow.matches(number,url));
                confirmed=flow.isBound();
                if(!confirmed){endFlow();proof.report(Stage.RECHECK,"猫窝地址已变化。只读检查后再继续。");return;}
                endFlow();
            }
            if(confirmed)finished();
            message=confirmed?"贴片和服务器都指向 "+number+" 号猫窝。以后添水、发照片都不用重写。":
                    "这个猫窝的网址已经更换。保留了原贴片内容，请先核对猫窝。";
            render();
        });
    }
    private void reset(){
        request++;pending=false;endFlow();hardware.cancelScan();finished();proof.close();
        proof=new SpoolProof(this::result);
        result(Stage.START,"");
    }
    private boolean canAct(){return !closed&&!pending&&hardware.foreground();}
    private static boolean mine(JSONObject h){
        return h!=null && h.optBoolean("mine") && h.optBoolean("placed")
                && !h.optBoolean("archived") && !h.optBoolean("sample")
                && h.optString("number").matches("[0-9]{1,12}");
    }
    private void choose(){
        if(!canAct())return;
        a.login(()->{
            if(!canAct())return;
            ArrayList<String> labels=new ArrayList<>(),ids=new ArrayList<>();
            JSONArray list=a.state.optJSONArray("homes");
            if(list!=null)for(int i=0;i<list.length();i++){
                JSONObject home=list.optJSONObject(i);if(!mine(home))continue;
                ids.add(home.optString("number"));
                labels.add(home.optString("number")+"  "+home.optString("title"));
            }
            if(ids.isEmpty()){
                dialog=new AlertDialog.Builder(a).setTitle("先给猫窝建档")
                    .setMessage("拍张照片，填好名字和小区。上传后可以直接给它配贴片。")
                    .setNegativeButton("稍后",null).setPositiveButton("去建档",(d,i)->a.newHomeFromTag()).show();
                return;
            }
            dialog=new AlertDialog.Builder(a).setTitle("选一个猫窝")
                .setItems(labels.toArray(new String[0]),(d,i)->{
                    if(!canAct())return;
                    String chosen=ids.get(i);
                    if(!chosen.equals(number) && (proof.checkpoint()!=null || a.pairHint(chosen)!=null)){
                        endFlow();hardware.cancelScan();proof.close();
                        proof=new SpoolProof(this::result);
                        number=chosen;stage=Stage.START;confirmed=false;message="";
                        recoverFor(number);render();return;
                    }
                    if(flow!=null){
                        endFlow();number=chosen;
                        proof.report(Stage.RECHECK,"已重新选择猫窝，请先核对贴片。");return;
                    }
                    number=chosen;
                    if(stage==Stage.ADDRESS && needsServer()){verifyBinding();return;}
                    if(stage==Stage.ADDRESS||stage==Stage.OCCUPIED||stage==Stage.MATCH||stage==Stage.WRITTEN){
                        proof.report(Stage.RECHECK,"已选好猫窝。请再碰同一张，核对网址。");
                        inspect();
                    }else render();
                }).setNegativeButton("取消",null).show();
        });
    }
    private void withAddress(Consumer<String> use){
        if(!canAct())return;
        final String selected=number;
        if(selected==null || !a.member || !mine(a.home(selected))){
            number=null;render();a.say("请先选择自己已放好的猫窝。");return;
        }
        final int current=++request;
        pending=true;render();
        a.fetchSpoolAddress(selected,response->{
            if(closed||request!=current)return;
            pending=false;render();
            if(!selected.equals(number)||!a.member||!mine(a.home(selected))||!hardware.foreground()){
                a.say("请在当前页面重新检查猫窝。");return;
            }
            String address=response.optString("url");
            if(RelayTagPolicy.slug(a.origin,address)==null){a.say("没有取得本窝的标准网址。");return;}
            use.accept(address);
        },reason->{
            if(closed||request!=current)return;
            pending=false;if(!a.member)number=null;
            if(flow!=null && flow.stage()==PrepareFlow.Stage.LOOKUP)flow.resolved(false,false);
            if(needsServer())message=reason+" 贴片已读回，关联还没确认。请勿重复写入。";
            render();a.say(reason);
        });
    }
    private void inspect(){
        if(!canAct())return;
        endFlow();
        if(number==null || proof.formatPending() || stage==Stage.START || stage==Stage.RECHECK || stage==Stage.ORIGINAL || stage==Stage.BLOCKED)
            hardware.inspect(proof,null,null);
        else withAddress(url->hardware.inspect(proof,number,url));
    }
    private void confirm(String caption,String title,String body,String action,Runnable proceed){
        if(!canAct())return;
        dialog=new NfcPanel(a,caption,title,body,action,()->{
            if(canAct())proceed.run();
        },()->{},false);
        dialog.show();
    }
    private void prepareOld(){
        SpoolProof.Snapshot snap=proof.current();
        if(snap==null || (stage!=Stage.ORIGINAL && stage!=Stage.REUSABLE))return;
        if(number==null){choose();return;}
        final boolean format=stage==Stage.ORIGINAL && !snap.eraseable && proof.canInitialize(snap.classic,snap.formatable);
        final boolean erase=stage==Stage.ORIGINAL && snap.eraseable;
        final String home=number;
        withAddress(address->{
            if(snap!=proof.current() || !home.equals(number))return;
            int bytes=Hardware.bytesFor(address);
            PrepareFlow candidate=PrepareFlow.create();
            candidate.begin(erase || (format && proof.canInitialize(snap.classic,snap.formatable)),
                    !format && snap.stage==Stage.REUSABLE && snap.classic && snap.writable && snap.capacity>=bytes,
                    snap.slug!=null,mine(a.home(home)));
            if(erase && bytes>716){a.say("猫窝网址太长，没有操作这张贴片。");return;}
            if(!erase && (!format || snap.capacity>0) && bytes>snap.capacity){
                a.say("这条网址需要 "+bytes+" 字节，贴片只有 "+snap.capacity+" 字节。没有清空原文。");return;
            }
            if(!candidate.pin(home,address)){
                a.say("还不能准备这张贴片，请检查猫窝和可用空间。");return;
            }
            boolean residue=erase&&snap.raw.hasMaterial;
            String title=format?"初始化这张贴片？":erase?(residue?"清除旧耗材信息？":"继续准备这张贴片？"):"清除这张贴片上的文字？";
            String body="给「"+a.home(home).optString("title")+"」 · "+home+" 号使用。\n"
                    +(format?"这一步只初始化。原来的内容可能丢失。"
                     :erase?(residue?"将清除料盘的材料、颜色、批次等记录，并改成可写网址的贴片。旧信息不能恢复。":"已空的部分会保留，只补齐尚未完成的格式设置。")
                     :"将用空记录替换这条旧文字，无法在这里撤销。")
                    +"完成后拿开再碰一次。确认贴片已空，再由你决定是否写入猫窝网址。";
            String action=format?"确认初始化":erase?(residue?"确认清除并准备":"确认继续准备"):"确认清除旧文字";
            confirm("准备贴片  /  1","这张贴片是你的吗？",
                    "请先拿开贴片。确认这张是你有权改写的贴片，旧资料已不再需要。",
                    "是我的贴片",()->confirm("准备贴片  /  2",title,body,action,()->withAddress(latest->{
                        candidate.approve(mine(a.home(home)),snap==proof.current(),candidate.matches(number,latest));
                        if(candidate.stage()!=PrepareFlow.Stage.PREPARE){
                            proof.report(Stage.RECHECK,"猫窝或贴片已变化，没有进行本次操作。");return;
                        }
                        flow=candidate;
                        hardware.change(proof,snap,format?Change.INITIALIZE:erase?Change.ERASE:Change.CLEAR,home,latest,flow);
                        offerAfterFormat=flow!=null && flow.stage()==PrepareFlow.Stage.PREPARE
                            && proof.current()==null && stage==Stage.RECHECK;
                    })));
        });
    }
    private void clear(){
        SpoolProof.Snapshot snap=proof.current();
        if(snap==null||!snap.writable)return;
        if(snap.slug!=null && number!=null){
            confirm("清空贴片","从贴片移除网址？","清空后，碰这张贴片将无法打开 "+number+" 号猫窝。猫窝资料和原网址仍然保留。",
                "这是我的贴片",()->confirm("清空贴片","确认清空 "+number+" 号的贴片？",
                    "拿开贴片。确认后再碰同一张，只删除贴片上的网址。","确认清空",
                    ()->withAddress(url->hardware.change(proof,snap,Change.CLEAR,number,url))));
        }
    }
    private void write(){
        SpoolProof.Snapshot snap=proof.current();
        if(snap==null||!proof.canWrite())return;
        withAddress(url->{
            int size=Hardware.bytesFor(url);
            if(size>snap.capacity){
                a.say("这条网址需要 "+size+" 字节，贴片只有 "+snap.capacity+" 字节。请换一张。");return;
            }
            if(!snap.permits(Change.WRITE,RelayTagPolicy.slug(a.origin,url),size)){
                a.say("这张贴片无法写入当前网址。请重新检查。");return;
            }
            confirm("写入猫窝","写入 "+number+" 号猫窝？",
                    a.home(number).optString("title")+"\n\n"+(snap.placeholder?"会把空白记录换成猫窝网址。":"只写入猫窝网址。")
                    +"不会写入坐标、密码或邀请码。请先拿开，确认后再碰刚才那张。",
                    "确认写入",()->withAddress(latest->{
                        if(!latest.equals(url)){
                            proof.report(Stage.RECHECK,"猫窝网址刚刚改变，请重新核对。");return;
                        }
                        if(flow!=null){
                            flow.write(snap==proof.current() && proof.canWrite(),flow.matches(number,latest));
                            if(flow.stage()!=PrepareFlow.Stage.WRITE){
                                endFlow();proof.report(Stage.RECHECK,"贴片或猫窝有变化，尚未写入。请重新核对。");return;
                            }
                        }
                        hardware.change(proof,snap,Change.WRITE,number,latest,flow);
                    }));
        });
    }

    private void line(LinearLayout parent,String text,int size,int color,boolean strong,int top){
        a.add(parent,a.text(text,size,color,strong),top);
    }
    private void action(String label,Runnable run){a.add(panel,a.button(label,run),14);}
    private void muted(String label,Runnable run){a.quiet(panel,label,run);}
    private void render(){
        if(closed)return;
        panel.removeAllViews();
        SpoolProof.Snapshot snap=proof.current();
        if(number!=null && a.member && mine(a.home(number))){
            line(panel,"已选猫窝   /   "+number+"   "+a.home(number).optString("title"),14,GREEN,true,6);
        }
        String title;
        switch(stage){
            case ORIGINAL:title=snap!=null&&snap.raw!=null?(snap.raw.hasMaterial?"读到了旧料盘信息":"可以接着准备贴片"):"这张贴片可以尝试初始化";break;
            case REUSABLE:title="贴片上有旧文字";break;
            case BLOCKED:title="这次无法完成操作";break;
            case READY:title="可以写入猫窝网址";break;
            case ADDRESS:title="已经写有猫窝网址";break;
            case RECHECK:title=proof.formatPending()?"先确认贴片有没有准备好":"请再读一次";break;
            case OCCUPIED:title="贴片里已有其他内容";break;
            case UNUSABLE:
                if(snap==null || (snap.writable && snap.capacity<=0))title="请重新检查贴片";
                else if(!snap.writable)title="这张贴片只能读取";
                else title="贴片空间不够";
                break;
            case MATCH:case WRITTEN:title=confirmed?"已关联 "+number+" 号猫窝":"已读回，等待服务器确认";break;
            default:title="先看看贴片能不能用";
        }
        line(panel,title,21,INK,true,12);
        if(stage==Stage.ORIGINAL && snap!=null && snap.raw!=null)
            line(panel,"内容校验码  "+snap.raw.mark()+"  ·  本次只读",14,MUTED,false,6);
        LinearLayout card=a.card();a.add(panel,card,12);
        if(confirmed){
            line(card,"贴片网址已读回  ·  服务器反查为 "+number+" 号",14,GREEN,true,0);
        }else if(stage==Stage.WRITTEN || stage==Stage.MATCH){
            line(card,"已读回网址  ·  等待核对编号",14,INK,true,0);
        }else if(stage==Stage.READY && proof.checkpoint()!=null){
            line(card,"已读到空记录  ·  等待写网址",14,GREEN,true,0);
        }
        if(!proof.rawStatus().isEmpty()&&stage==Stage.RECHECK)line(card,proof.rawStatus(),14,INK,true,4);
        if(snap!=null&&snap.capacity>0&&stage!=Stage.ORIGINAL){
            line(card,(snap.writable?"可写":"只读")+"   ·   "+snap.capacity+" 字节"+(snap.classic?"   ·   Classic 1K":""),14,GREEN,true,0);
        }
        line(card,message.isEmpty()?"标准空白贴片和旧料盘贴片都从这里开始。第一次碰只检查，不改内容。":message,
                15,INK,false,snap!=null&&snap.capacity>0?8:0);
        if(pending){line(panel,"正在向服务器核对猫窝和网址…",15,MUTED,false,14);return;}
        switch(stage){
            case START:
                action("检查贴片",this::inspect);
                muted(number==null?"先选我的猫窝":"换一个猫窝",this::choose);
                line(panel,"用的是旧料盘？",16,INK,true,22);
                line(panel,"一次只拿一张。先看手机读到了什么，再决定下一步。",14,MUTED,false,6);
                break;
            case ORIGINAL:case REUSABLE:
                if(number==null)action("先选我的猫窝",this::choose);
                else action("为 "+number+" 号准备贴片",this::prepareOld);
                muted("只读检查",this::inspect);break;
            case READY:
                if(number==null)action("选择我的猫窝",this::choose);
                else{
                    action("写入 "+number+" 号猫窝",this::write);
                    muted("换一个猫窝",this::choose);
                }
                break;
            case MATCH:case WRITTEN:
                if(!confirmed){
                    if(number==null)action("重新选择我的猫窝",this::choose);
                    else action("只重查服务器",this::verifyBinding);
                    muted("换一个猫窝核对",this::choose);break;
                }
                action("查看猫窝",()->a.openNumber(number));
                line(panel,"现在可以拿开贴片。回到手机桌面，再碰一下，看看能否打开这个猫窝。",14,MUTED,false,12);
                if(snap!=null && snap.writable)muted("清空贴片上的网址",this::clear);
                break;
            case ADDRESS:
                if(needsServer()){
                    action("只重查服务器",this::verifyBinding);
                    muted("换一个猫窝核对",this::choose);
                }
                else if(number==null)action("选择猫窝核对",this::choose);
                else{
                    action("核对 "+number+" 号网址",this::inspect);
                    muted("换一个猫窝核对",this::choose);
                }
                break;
            case OCCUPIED:case BLOCKED:case UNUSABLE:
                action("换一张贴片",this::reset);
                if(stage==Stage.OCCUPIED && number!=null)muted("换一个猫窝核对",this::choose);
                if(stage==Stage.BLOCKED)muted("输入猫窝编号",a::enterTagNumber);
                muted("只读检查同一张",this::inspect);
                break;
            default:action("只读检查同一张",this::inspect);
        }
        if(stage!=Stage.START || !message.isEmpty()){
            muted("查看本次检查结果",()->{
                if(!canAct())return;
                dialog=new AlertDialog.Builder(a).setTitle("本次检查结果")
                    .setMessage(((number==null?"":"目标猫窝　"+number+" 号\n")+proof.receipt(confirmed))+"\n\n"+PairSummary.describe(stage,proof.current(),confirmed))
                    .setPositiveButton("知道了",null).show();
            });
        }
        if((stage!=Stage.START || proof.checkpoint()!=null)
                && stage!=Stage.OCCUPIED && stage!=Stage.BLOCKED && stage!=Stage.UNUSABLE)
            muted("换一张贴片",this::reset);
    }
}
