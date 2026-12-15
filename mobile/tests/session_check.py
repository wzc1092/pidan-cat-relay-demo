from pathlib import Path
import hashlib, os, sys, subprocess
src=Path(__file__).resolve().parents[1]
proof=src/'offline-results'
proof.mkdir(exist_ok=True)
android=src/'android'
java=android/'src/cn/catrelay/pilot'
d=proof/'session'
d.mkdir(exist_ok=True)
# Host test of actual controller and NFC session against fake Android tag transport and fake UI.
stubs={
'android/app/Dialog':'''public class Dialog {public void dismiss(){} public void show(){}}''',
'android/app/AlertDialog':'''public class AlertDialog extends Dialog {
 public interface Click {void go(Dialog d, int i);}
 public static Click pick; public static String[] choices; public static String headline,report;
 public static class Builder {
  public Builder(Object activity){} public Builder setTitle(String s){headline=s;return this;} public Builder setMessage(String s){report=s;return this;}
  public Builder setPositiveButton(String s, Click c){return this;} public Builder setNegativeButton(String s,Click c){return this;}
  public Builder setItems(String[] s,Click c){choices=s;pick=c;return this;} public AlertDialog show(){return new AlertDialog();}
 }
}''',
'android/widget/LinearLayout':'''public class LinearLayout { public Runnable clean=()->{}; public void removeAllViews(){clean.run();} }''',
'org/json/JSONObject':'''public class JSONObject {
 public String url="",number="10367";public boolean mine=true,placed=true,sample=false,archived=false;public JSONArray homes;
 public String optString(String k){return "number".equals(k)?number:"url".equals(k)?url:"test";}
 public boolean optBoolean(String k){return k.equals("mine")?mine:k.equals("placed")?placed:k.equals("sample")?sample:k.equals("archived")&&archived;}
 public JSONArray optJSONArray(String k){return "homes".equals(k)?homes:null;}
}''',
'org/json/JSONArray':'''public class JSONArray {final JSONObject[] items;public JSONArray(JSONObject... args){items=args;}public JSONObject optJSONObject(int i){return items[i];}public int length(){return items.length;}}''',
'cn/catrelay/pilot/SessionChecks':'''import java.util.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import android.nfc.*;
import android.nfc.tech.*;
import java.util.function.*;
import android.app.Dialog;
import android.widget.LinearLayout;
import org.json.JSONObject;
import cn.catrelay.pilot.SpoolProof.*;
class NfcPanel extends Dialog {
 static Runnable yes; void busy(String s,boolean b){}
 NfcPanel(MainActivity a,String c,String title,String body,String action,Runnable proceed,Runnable cancel,boolean busy){yes=proceed;}
 static void confirm(){ Runnable r=yes;yes=null;if(r==null)throw new AssertionError("missing confirmation"); r.run();}
 public void dismiss(){yes=null;}
}
class MainActivity {
 final Map<String,String> hints=new HashMap<>();
 String pairHint(String number){return hints.get(number);}
 void savePairHint(String n,String v){ if(v==null)hints.remove(n);else hints.put(n,v); }
 boolean storage=true; boolean commitPairAttempt(String n,String value){if(storage)hints.put(n,value);return storage;}
 void enterTagNumber(){}
 static final int GREEN=1,INK=2,MUTED=3;
 String origin="https://pilot.test",url=origin+"/n/abcdefabcdefabcdef",opened="";
 boolean member=true,online=true;
 JSONObject state=new JSONObject();
 Map<String,Runnable> actions=new HashMap<>();
 int primarySwap=0,secondarySwap=0;
 java.util.List<String> lines=new java.util.ArrayList<>();
 LinearLayout col(){LinearLayout p=new LinearLayout();p.clean=()->{actions.clear();lines.clear();primarySwap=0;secondarySwap=0;};return p;}
 LinearLayout card(){return new LinearLayout();}
 void add(LinearLayout l,Object v,int n){}
 Object text(String s,int i,int j,boolean b){lines.add(s);return s;}
 Object button(String s,Runnable r){if(s.equals("换一张贴片"))primarySwap++;actions.put(s,r);return s;}
 void quiet(LinearLayout l,String s,Runnable r){if(s.equals("换一张贴片"))secondarySwap++;actions.put(s,r);}
 void hero(LinearLayout l,String n,String a,int i){}
 JSONObject home(String s){return "10367".equals(s)?state:null;}
 void openNumber(String n){opened=n;}
 void newHomeFromTag(){} void go(Runnable r){} void spoolGuide(){}
 void login(Runnable cb){cb.run();}
 String last=""; void say(String message){last=message;}
 void fetchSpoolAddress(String id,Consumer<JSONObject> ok,Consumer<String> fail){
  JSONObject r=new JSONObject();r.url=url;
  if(online)ok.accept(r);else fail.accept("offline");
 }
 void tap(String title){
  if(!actions.containsKey(title))throw new AssertionError(title+" missing: "+actions.keySet());
  actions.get(title).run();
 }
}

class Log {static void d(String k,String v){}}
class MainLoop {
 Runnable timeout;
 void postDelayed(Runnable work,int ms){timeout=work;}
 void removeCallbacks(Runnable work){if(timeout==work)timeout=null;}
 void post(Runnable work){work.run();}
}
class NfcAdapter {
 static final int FLAG_READER_NFC_A=1,FLAG_READER_NFC_B=2,FLAG_READER_NFC_F=4,FLAG_READER_NFC_V=8;
 static final String EXTRA_READER_PRESENCE_CHECK_DELAY="delay";
 Consumer<Tag> discovered;
 Runnable afterRemoval; int silenced; boolean rejectIgnore;
 void enableReaderMode(MainActivity a,Consumer<Tag> discovered,int flags,android.os.Bundle opts){this.discovered=discovered;}
 void disableReaderMode(MainActivity a){discovered=null;}
 boolean ignore(Tag tag,int ms,Runnable after,MainLoop handler){if(after==null){silenced++;if(rejectIgnore)throw new UnsupportedOperationException();}afterRemoval=after;return true;}
 void tap(Tag t){if(discovered==null)throw new AssertionError("no reader");discovered.accept(t);}
 void remove(){Runnable r=afterRemoval;afterRemoval=null;if(r==null)throw new AssertionError("no removal expected");r.run();}
}
class Hardware {
 static final String TAG="test";
 MainActivity a;Hardware(MainActivity a){this.a=a;}
 Session active; NfcAdapter reader=new NfcAdapter();
 MainLoop main=new MainLoop();
 java.util.concurrent.Executor io=Runnable::run;
 boolean foreground(){return true;}
 boolean available(){cancelScan();return true;}
 // ORIGINAL_SESSION_SOURCE
public class SessionChecks {
 static int n,paths;
 static void check(boolean c,String what){n++;if(!c)throw new AssertionError(what);}
 static final String OTHER="https://pilot.test/n/fedcbafedcbafedcba";
 static class Run {
  MainActivity a=new MainActivity();Hardware hw=new Hardware(a);
  SpoolSetup screen;Run(){this("10367");}Run(String id){screen=new SpoolSetup(a,hw,new LinearLayout(),id);}
  Tag t=new Tag();
  void inspect(){a.tap("检查贴片");hw.reader.tap(t);}
  void request(){a.tap("为 10367 号准备贴片");NfcPanel.confirm();NfcPanel.confirm();}
  void write(){a.tap("写入 10367 号猫窝");NfcPanel.confirm();}
  void rescan(){hw.reader.remove();hw.reader.tap(t);}
  void notBound(){check(!a.actions.containsKey("查看猫窝") && a.opened.isEmpty(),"premature success");}
  void done(String label){screen.close();paths++;System.out.println("PASS "+label);}
 }
 static void normal(boolean format,boolean classic,boolean placeholder,boolean offline){
   Run r=new Run();Tag t=r.t;t.classic=classic&&!format;t.ndef=!format;t.format=format;
   if(placeholder)t.record=NdefRecord.createTextRecord("en","");
   r.inspect();r.notBound();check(t.writes+t.formats==0,"inspection changed tag");
   if(format){
     r.request();check(t.formats==0,"premature format");r.hw.reader.tap(t);
     check(t.formats==1&&t.writes==0,"expected one format");r.notBound();
     r.rescan();check(t.writes==0,"no auto-write");NfcPanel.confirm();
   }else{
     r.write();check(NfcPanel.yes==null,"only one confirmation for an empty card");
   }
   check(t.writes==0,"no write until tap");r.hw.reader.tap(t);r.notBound();
   check(t.writes==1 && t.record!=null,"write once");
   check(Arrays.equals(t.record.bytes,TestPairPath.message(r.a.url)),"single HTTPS packet");
   if(offline)r.a.online=false;
   r.rescan();
   if(offline){r.notBound();r.a.tap("只重查服务器");r.notBound();r.a.online=true;r.a.tap("只重查服务器");}
   r.a.tap("查看本次检查结果");
   String detail=android.app.AlertDialog.report;
   check(detail.contains("写入后两次读回一致")&&detail.contains("网址与猫窝编号相符"),"receipt evidence");
   check(detail.contains("初始化后再碰")==format && !detail.contains("旧记录已替换"),"format is not an erase report");
   r.a.tap("查看猫窝");check("10367".equals(r.a.opened)&&t.writes==1,"same home");
   String[] opened={""}; r.hw.scan(slug->opened[0]=slug); r.hw.reader.tap(t);
   check(opened[0].equals("abcdefabcdefabcdef") && t.writes==1,"visit must only read");
   r.done("standard format="+format+" classic="+classic+" prepared="+placeholder+" networkRetry="+offline);
 }
 static void clearText(boolean changed){
  Run r=new Run();Tag t=r.t;t.classic=true;t.record=NdefRecord.createTextRecord("en","PLA Basic");
  r.inspect();r.notBound();check(t.writes==0,"no changes on view");
  r.request();check(t.writes==0,"wait for tap before clear");
  if(changed)t.record=NdefRecord.createTextRecord("en","new text");
  r.hw.reader.tap(t);r.notBound();
  if(changed){check(t.writes==0&&r.hw.active==null,"new text was altered");r.done("textChangedAfterConsent");return;}
  check(t.writes==1 && t.record.getTnf()==NdefRecord.TNF_EMPTY,"clear to empty record");
  r.rescan();r.notBound();check(t.writes==1,"clear did not auto write");
  NfcPanel.confirm();r.hw.reader.tap(t);r.notBound();
  check(t.writes==2 && Arrays.equals(t.record.bytes,TestPairPath.message(r.a.url)),"write after clear");
  r.rescan();r.a.tap("查看本次检查结果");
  check(android.app.AlertDialog.report.contains("旧记录已替换") && android.app.AlertDialog.report.contains("写入后两次读回一致"),"clear and write receipts");
  r.a.tap("查看猫窝");check("10367".equals(r.a.opened)&&t.writes==2,"same home after clear");r.done("clearPreparedText");
 }
 static void chooseHome(boolean authorized){
  Run r=new Run(null);android.app.AlertDialog.pick=null;
  JSONObject other=new JSONObject(),draft=new JSONObject(),sample=new JSONObject(),old=new JSONObject();
  other.number="10001";other.mine=false;draft.number="10002";draft.placed=false;
  sample.number="10003";sample.sample=true;old.number="10004";old.archived=true;
  r.a.state.homes=authorized?new org.json.JSONArray(other,draft,r.a.state,sample,old):new org.json.JSONArray(other,draft,sample,old);
  r.inspect();r.notBound();r.a.tap("选择我的猫窝");
  if(!authorized){
   check(android.app.AlertDialog.pick==null&&"先给猫窝建档".equals(android.app.AlertDialog.headline),"no eligible home");
   check(r.t.writes==0&&!r.a.actions.containsKey("写入 10367 号猫窝"),"must not offer write");r.done("noEligibleHome");return;
  }
  check(android.app.AlertDialog.choices.length==1 && android.app.AlertDialog.choices[0].startsWith("10367 "),"filter list");
  android.app.AlertDialog.pick.go(null,0);check(r.t.writes==0,"selection should not write");r.write();r.hw.reader.tap(r.t);r.notBound();
  r.rescan();r.a.tap("查看猫窝");check(r.t.writes==1&&"10367".equals(r.a.opened),"chosen home received");
  r.done("selectOwnedHome");
 }
 static void recovery(String path){
  Run r=new Run();Tag t=r.t;t.classic=false;t.ndef=false;t.format=true;
  r.inspect();r.request();t.uncertain=true;r.hw.reader.tap(t);r.notBound();
  check(t.writes==0 && !r.a.actions.containsKey("为 10367 号准备贴片"),"unknown result must not retry");
  check(r.a.actions.containsKey("只读检查同一张"),"missing read-only recovery");
  r.a.online=false;t.uncertain=false;
  t.ndef=!path.equals("stillUnformatted");t.format=!t.ndef;
  if(path.equals("otherCard"))t.id=new byte[]{4,3,2,1};
  if(path.equals("pendingText"))t.record=NdefRecord.createTextRecord("en","");
  if(path.equals("pendingOccupied"))t.record=NdefRecord.createUri(OTHER);
  if(path.equals("pendingReadOnly"))t.writable=false;
  r.a.tap("只读检查同一张");r.hw.reader.tap(t);r.notBound();
  check(t.writes==0 && t.formats==0 && t.attempts==1,"recovery mutated or retried");
  boolean ready=path.equals("pendingText")||path.equals("pendingBlank");
  check(r.a.actions.containsKey("写入 10367 号猫窝")==ready,"wrong recovery result "+path);
  check(!r.a.actions.containsKey("为 10367 号准备贴片"),"second format offered");
  if(ready){
   check(!r.a.actions.containsKey("只清空这条空文本"),"redundant clearing");
   r.a.online=true;r.write();check(t.writes==0,"must wait for another tap");r.hw.reader.tap(t);r.notBound();
   r.rescan();r.a.tap("查看猫窝");check("10367".equals(r.a.opened)&&t.writes==1&&t.attempts==1,"recovered");
  }
  r.done(path);
 }
 static void preparedMismatch(boolean swapped){
  Run r=new Run();Tag t=r.t;t.classic=true;r.inspect();r.write();
  t.record=NdefRecord.createTextRecord("en","");
  if(swapped)t.id=new byte[]{4,3,2,1};
  r.hw.reader.tap(t);r.notBound();
  check(t.writes==0 && t.formats==0,"write after change");
  check(r.a.actions.containsKey("只读检查同一张"),"must inspect again");
  r.a.tap("只读检查同一张");r.hw.reader.tap(t);r.notBound();
  check(t.writes==0 && r.a.actions.containsKey("写入 10367 号猫窝")!=swapped,"recovery on wrong tag");
  if(!swapped){
    r.write();r.hw.reader.tap(t);r.notBound();r.rescan();r.a.tap("查看猫窝");
    check(t.writes==1 && "10367".equals(r.a.opened),"confirm once after recheck");
  }
  r.done(swapped?"twoSeparateTags":"blankThenPrepared");
 }
 static void quietRead(boolean unsupported){
  Run r=new Run();r.hw.reader.rejectIgnore=unsupported;
  r.inspect();r.notBound();check(r.hw.reader.silenced==1 && r.t.writes==0,"inspection suppression");
  r.write();r.hw.reader.tap(r.t);r.notBound();r.rescan();
  r.a.tap("查看猫窝");check(r.t.writes==1 && r.hw.reader.silenced==2,"final suppression");
  r.done(unsupported?"unsupportedIgnore":"heldTagQuiet");
 }
 static void coldFormat(String reason){
  Run r=new Run();Tag t=r.t;t.ndef=false;t.format=true;t.classic=false;
  if(reason.equals("shortLink"))r.a.url=r.a.origin+"/n/abcdefgh1234";
  int needed=Hardware.bytesFor(r.a.url);r.inspect();r.notBound();r.request();r.notBound();
  if(reason.equals("changedTech")){t.ndef=true;t.format=false;}
  if(reason.equals("replacedBeforeFormat"))t.id=new byte[]{8,6,5,1};
  r.hw.reader.tap(t);r.notBound();
  if(reason.equals("changedTech")||reason.equals("replacedBeforeFormat")){
   check(t.attempts==0&&t.writes==0&&r.hw.active==null,"stale init must stop");r.done(reason);return;
  }
  check(t.attempts==1 && t.formats==1 && t.record==null && t.writes==0 && t.blankFormat,"must format without a first NDEF message");
  t.capacity=needed;
  if(reason.equals("emptyTnf"))t.record=new NdefRecord(NdefRecord.TNF_EMPTY,null,null,null);
  if(reason.equals("unexpectedText"))t.record=NdefRecord.createTextRecord("en","");
  if(reason.equals("unexpectedUrl"))t.record=NdefRecord.createUri(OTHER);
  if(reason.equals("replacedAfterFormat"))t.id=new byte[]{9,1,4,3};
  if(reason.equals("readOnlyFormatted"))t.writable=false;
  if(reason.equals("tooSmall"))t.capacity=needed-1;
  if(reason.equals("missingNdef")){t.ndef=false;t.format=true;}
  r.rescan();r.notBound();check(t.attempts==1 && t.writes==0,"automatic extra operation");
  if(reason.equals("emptyTnf")||reason.equals("shortLink")||reason.equals("confirmedBlank")||reason.equals("changedBeforeCommit")){
    check(NfcPanel.yes!=null,"should request explicit URL authorization");NfcPanel.confirm();
    if(reason.equals("changedBeforeCommit"))t.record=NdefRecord.createUri(OTHER);
    r.hw.reader.tap(t);r.notBound();
    if(reason.equals("changedBeforeCommit")){check(t.writes==0,"overwrote new contents");r.done(reason);return;}
    check(t.writes==1 && Arrays.equals(t.record.bytes,TestPairPath.message(r.a.url)),"not exact link");
    r.rescan();r.a.tap("查看猫窝");check("10367".equals(r.a.opened)&&t.writes==1,"must recheck same home");
  }else{
    check(NfcPanel.yes==null&&!r.a.actions.containsKey("写入 10367 号猫窝"),"bad formatted state enabled writing");
  }
  r.done(reason);
 }
 static void restart(Run r){
   r.screen.pause(); r.screen.close();
   MainActivity old=r.a; r.a=new MainActivity();
   r.a.hints.putAll(old.hints);r.a.url=old.url;
   r.hw=new Hardware(r.a);r.screen=new SpoolSetup(r.a,r.hw,new LinearLayout(),"10367");
   check(r.hw.active==null && NfcPanel.yes==null,"restart must not start RF or resume consent");
 }
 static void restored(String kind){
   Run r=new Run();Tag t=r.t;t.classic=true;
   boolean prepare=kind.startsWith("format");
   if(prepare){t.classic=false;t.ndef=false;t.format=true;}
   if(kind.startsWith("clear"))t.record=NdefRecord.createTextRecord("en","old spool");
   r.inspect();r.notBound();check(r.a.hints.isEmpty(),"inspection leaked a checkpoint");
   if(prepare||kind.startsWith("clear")){
     r.request();if(kind.equals("formatUnknown"))t.uncertain=true;
     r.hw.reader.tap(t);
     if(kind.equals("formatReady")||kind.equals("clearReady"))r.rescan();
   }else{
     r.write();
     if(kind.equals("writeLost"))t.loseAfterWrite=true;
     if(!kind.equals("beforeWrite"))r.hw.reader.tap(t);
     if(kind.equals("serverPending")){r.a.online=false;r.rescan();}
   }
   r.notBound();
   String hint=r.a.hints.get("10367");check(hint!=null && !hint.contains("https") && !hint.contains("old spool"),"resume hint");
   final int writes=t.writes,formats=t.formats,attempts=t.attempts;
   restart(r);
   if(kind.equals("writeOtherCard")||kind.equals("formatOtherCard"))t.id=new byte[]{3,1,4,5};
   if(kind.equals("writeOtherAddress"))t.record=NdefRecord.createUri(OTHER);
   if(kind.equals("writeOffline"))r.a.online=false;
   if(kind.equals("formatUnknown"))t.uncertain=false;
   if(kind.equals("writeNewOwner"))r.a.state.mine=false;
   r.inspect();
   check(t.writes==writes && t.formats==formats && t.attempts==attempts,"auto replay after restart");
   if(kind.endsWith("OtherCard"))check(r.a.actions.containsKey("换一张贴片"),"can explicitly start over");
   if(kind.endsWith("OtherCard")||kind.equals("writeOtherAddress")||kind.equals("writeNewOwner")||kind.equals("formatUnknown")){
      r.notBound();check(!r.a.actions.containsKey("为 10367 号准备贴片") && !r.a.actions.containsKey("写入 10367 号猫窝"),"wrong card or repeated initialization");
   }else if(prepare||kind.startsWith("clear")||kind.equals("beforeWrite")){
      r.notBound();check(NfcPanel.yes==null,"restart cannot carry consent");
      r.write();r.hw.reader.tap(t);r.rescan();r.a.tap("查看猫窝");
      check(t.writes==writes+1 && t.attempts==attempts && r.a.hints.isEmpty(),"finish once and clear");
   }else{
      if(kind.equals("writeOffline")){
          r.notBound();r.a.online=true;r.a.tap("只重查服务器");
      }
      r.a.tap("查看猫窝"); check(t.writes==writes && r.a.hints.isEmpty(),"no second write after restart");
   }
   r.done("restart "+kind);
 }
 static void unrelatedLabel(String name,String value){
   Run r=new Run(); Tag t=r.t;t.classic=true;
   t.record=NdefRecord.createTextRecord("en",value);
   byte[] original=t.record.bytes.clone();
   r.inspect();r.notBound();
   check(!r.a.actions.containsKey("为 10367 号准备贴片")&&!r.a.actions.containsKey("写入 10367 号猫窝"),"unrelated text offered for reuse: "+name);
   check(t.writes==0 && t.attempts==0 && Arrays.equals(original,t.record.bytes),"must not modify: "+name);
   check(r.a.hints.isEmpty(),"foreign record saved a resume hint");
   r.done("retain "+name);
 }
 static void swapAfter(String kind){
   Run r=new Run();Tag t=r.t;t.classic=true;
   if(kind.equals("readOnly"))t.writable=false;
   else if(kind.equals("noSpace"))t.capacity=7;
   else if(kind.equals("blocked")){t.ndef=false;t.format=false;}
   else t.record=NdefRecord.createTextRecord("en","name@example.invalid");
   r.inspect();r.notBound();
   check(r.a.primarySwap==1 && r.a.secondarySwap==0,"need one primary swap button: "+kind);
   if(kind.equals("readOnly"))check(r.a.lines.contains("这张贴片只能读取"),"read-only title");
   if(kind.equals("noSpace"))check(r.a.lines.contains("贴片空间不够"),"capacity title");
   if(kind.equals("blocked"))check(r.a.actions.containsKey("输入猫窝编号"),"manual fallback lost");
   if(kind.equals("occupied"))check(r.a.actions.containsKey("换一个猫窝核对"),"changing home lost");
   r.a.tap("换一张贴片");r.notBound();
   check(t.writes==0 && t.attempts==0 && r.hw.active==null && r.a.actions.containsKey("检查贴片"),"swap must not change tag or auto-scan");
   r.t=new Tag();r.t.id=new byte[]{3,1,4,5};
   r.inspect();check(r.t.writes==0 && r.t.attempts==0,"new card must start read-only");
   r.write();r.hw.reader.tap(r.t);r.notBound();
   check(r.a.primarySwap+r.a.secondarySwap<=1,"duplicate switch while verifying");
   r.rescan();r.a.tap("查看猫窝");
   check(t.writes==0 && r.t.writes==1 && r.a.opened.equals("10367"),"must retain home and only write the second tag");
   r.done("swap after "+kind);
 }
 static void existing(String kind){
   Run r=new Run();Tag t=r.t;t.classic=true;
   if(kind.equals("foreignText"))t.record=NdefRecord.createTextRecord("en","https://example.invalid");
   else if(kind.equals("badText")){t.record=NdefRecord.createTextRecord("en","A"); t.record.bytes[7]=(byte)0x80;}
   else if(kind.equals("textShrank"))t.record=NdefRecord.createTextRecord("en","old spool");
   else if(kind.equals("shortExact")){r.a.url=r.a.origin+"/n/a1b2c3d4e5f6";t.capacity=Hardware.bytesFor(r.a.url);}
   else t.record=NdefRecord.createUri(kind.equals("other")?OTHER:r.a.url);
   if(kind.equals("knownOffline"))r.a.online=false;
   if(kind.equals("readOnlySame"))t.writable=false;
   r.inspect();
   if(kind.equals("textShrank")){
      r.request();t.capacity=5;r.hw.reader.tap(t);r.notBound();
      check(t.writes==0 && t.record.getTnf()==NdefRecord.TNF_WELL_KNOWN,"must not clear when capacity shrinks");
   }else if(kind.equals("shortExact")){
      r.write();r.hw.reader.tap(t);r.rescan();r.a.tap("查看猫窝");
      check(t.writes==1 && Arrays.equals(t.record.bytes,TestPairPath.message(r.a.url)),"use actual link length");
   }else if(kind.equals("foreignText")||kind.equals("badText")||kind.equals("other")){
      r.notBound();check(!r.a.actions.containsKey("为 10367 号准备贴片") && !r.a.actions.containsKey("写入 10367 号猫窝"),"protect other tag");
   }else{
      if(kind.equals("knownOffline")){r.notBound();r.a.online=true;r.a.tap("只重查服务器");}
      r.a.tap("查看本次检查结果");
      check(android.app.AlertDialog.report.contains("未重复写入") && !android.app.AlertDialog.report.contains("写入后两次读回一致"),"no fabricated write");
      r.a.tap("查看猫窝");check(r.a.opened.equals("10367"),"same URL must resolve on first read");
      if(kind.equals("readOnlySame"))check(!r.a.actions.containsKey("清空贴片上的网址"),"read only");
   }
   if(!kind.equals("shortExact"))check(t.writes==0 && t.attempts==0,"existing URL modified");
   r.done("current "+kind);
 }
 // RAW_TAG_CASES
 public static void main(String[] args){
  for(String x:new String[]{"noFormatter","withFormatter","foreign","badSector","alreadyCleared","cancel","member","switch","stale","storage","cutErase","cutMapping","cutTwice","restartSwap","restartMarker","sameIdDifferentFamily","formatFlagChanged","noNdef","wrongMarker","wrongVerifyTag","small","readOnly","afterPrepare","offline","afterWrite"})rawScenario(x);
  earlyReturn();unrelatedLabel("plain-note","building access");unrelatedLabel("private-note","我的门牌");
  for(String x:new String[]{"formatAttempted","formatReady","formatOtherCard","formatUnknown","clearBeforeRescan","clearReady","writeLost","writeOtherCard","writeOtherAddress","writeOffline","serverPending","beforeWrite","writeNewOwner"})restored(x);
  unrelatedLabel("bare-address","example.invalid/n/abc");
  unrelatedLabel("network-path","//example.invalid/page");
  unrelatedLabel("mail","name@example.invalid");
  unrelatedLabel("phone","12345678901");
  unrelatedLabel("short-link","/n/abcdefabcdefabcdef");
  unrelatedLabel("multiline-contact","BEGIN:VCARD\\nFN:Example\\nEND:VCARD");
  unrelatedLabel("empty-padding","\uFEFF  name@example.invalid ");
  unrelatedLabel("site-port","example.invalid:8888/path");
  unrelatedLabel("domain-query","example.invalid?a=b");
  unrelatedLabel("v4-host","192.0.2.7/n/sample");
  for(String x:new String[]{"readOnly","noSpace","occupied","blocked"})swapAfter(x);
  for(String x:new String[]{"known","knownOffline","other","foreignText","badText","textShrank","shortExact","readOnlySame"})existing(x);
  for(String s:new String[]{"confirmedBlank","shortLink","emptyTnf","changedTech","replacedBeforeFormat","replacedAfterFormat","unexpectedText","unexpectedUrl","readOnlyFormatted","tooSmall","missingNdef","changedBeforeCommit"})coldFormat(s);
  for(String s:new String[]{"pendingBlank","pendingText","stillUnformatted","otherCard","pendingOccupied","pendingReadOnly"})recovery(s);
  preparedMismatch(true);preparedMismatch(false);quietRead(false);quietRead(true);
  chooseHome(true);chooseHome(false);
  clearText(false);clearText(true);
  normal(false,false,false,false);normal(false,true,true,true);
  normal(true,false,false,false);normal(true,true,false,true);
  for(String test:new String[]{"noInterface","readOnly","noSpace","missingId","foreignURI","formatDenied","formatUncertain","lostDuringFormat","missingAfterFormat","secondTag","changedBeforeWrite","removed","lossAfterWrite","refused","readOnlyLater","staleURL","corruptFirstRead","corruptSecondRead","lostVerify","differentVerify","staleServer","offlineBeforeWrite","duplicateCallbacks","serverRetry","userCancel","retryAfterLoss"}){
   Run r=new Run(); Tag t=r.t;
   if(test.equals("noInterface")){t.ndef=false;t.classic=true;}
   if(test.equals("readOnly"))t.writable=false;
   if(test.equals("noSpace"))t.capacity=7;
   if(test.equals("missingId"))t.id=null;
   if(test.equals("foreignURI"))t.record=NdefRecord.createUri(OTHER);
   boolean format=Arrays.asList("formatDenied","formatUncertain","lostDuringFormat","missingAfterFormat").contains(test);
   if(format){t.ndef=false;t.format=true;}
   r.inspect();r.notBound();
   if(Arrays.asList("noInterface","readOnly","noSpace","missingId","foreignURI").contains(test)){
    check(!r.a.actions.containsKey("为 10367 号准备贴片")&&!r.a.actions.containsKey("写入 10367 号猫窝"),"unexpected action "+test);
    check(t.writes+t.formats==0,"unexpected operation");r.done(test);continue;
   }
   if(format){
    r.request();
    t.deny=test.equals("formatDenied");t.loss=test.equals("lostDuringFormat");t.uncertain=test.equals("formatUncertain");
    r.hw.reader.tap(t);
    if(test.equals("missingAfterFormat")){t.ndef=false;t.format=false;r.rescan();}
    r.notBound();check(!r.a.actions.containsKey("写入 10367 号猫窝")&&!r.a.actions.containsKey("为 10367 号准备贴片")&&t.writes==0,"re-armed format");
    r.done(test);continue;
   }
   if(test.equals("offlineBeforeWrite")){r.a.online=false;r.a.tap("写入 10367 号猫窝");r.notBound();check(t.writes==0,"offline");r.done(test);continue;}
   if(test.equals("staleURL")){r.a.tap("写入 10367 号猫窝");r.a.url=OTHER;NfcPanel.confirm();r.notBound();check(t.writes==0&&r.hw.active==null,"stale address");r.done(test);continue;}
   if(test.equals("userCancel")){r.a.tap("写入 10367 号猫窝");r.screen.pause();check(NfcPanel.yes==null&&t.writes==0,"confirmation dismissed");r.notBound();r.done(test);continue;}
   r.write();
   if(test.equals("secondTag"))t.id=new byte[]{3,1,2,1};
   if(test.equals("changedBeforeWrite"))t.record=NdefRecord.createUri(OTHER);
   if(test.equals("lossAfterWrite"))t.loseAfterWrite=true;
   if(test.equals("removed")||test.equals("retryAfterLoss"))t.loss=true;
   if(test.equals("refused"))t.deny=true;
   if(test.equals("readOnlyLater"))t.writable=false;
   if(test.equals("corruptFirstRead"))t.corrupt=true;
   Consumer<Tag> first=r.hw.reader.discovered;r.hw.reader.tap(t);r.notBound();
   if(test.equals("lossAfterWrite")){
     check(t.writes==1 && r.hw.active==null,"no false success after loss");t.loseAfterWrite=false;
     r.a.tap("只读检查同一张");r.hw.reader.tap(t);check(t.writes==1,"recheck must not rewrite");
     r.a.tap("查看猫窝");check("10367".equals(r.a.opened),"verified same");r.done(test);continue;
   }
   if(test.equals("retryAfterLoss")){
     check(t.writes==0,"lost");t.loss=false;r.a.tap("只读检查同一张");r.hw.reader.tap(t);r.notBound();
     check(t.writes==0,"no auto retry");r.write();r.hw.reader.tap(t);r.rescan();r.a.tap("查看猫窝");
     check(t.writes==1&&"10367".equals(r.a.opened),"retry completed");r.done(test);continue;
   }
   if(Arrays.asList("secondTag","changedBeforeWrite","removed","refused","readOnlyLater","corruptFirstRead").contains(test)){
     check(t.writes==(test.equals("corruptFirstRead")?1:0)&&r.hw.active==null,"failure must stop "+test);
     r.done(test);continue;
   }
   if(test.equals("corruptSecondRead"))t.record=NdefRecord.createUri(OTHER);
   if(test.equals("lostVerify"))t.loss=true;
   if(test.equals("differentVerify"))t.id=new byte[]{4,3,2,1};
   if(test.equals("staleServer"))r.a.url=OTHER;
   if(test.equals("serverRetry"))r.a.online=false;
   if(test.equals("duplicateCallbacks"))first.accept(t);
   r.rescan();
   if(test.equals("duplicateCallbacks")){r.a.tap("查看猫窝");check(t.writes==1,"duplicate");}
   else if(test.equals("serverRetry")){r.notBound();r.a.online=true;r.a.tap("只重查服务器");r.a.tap("查看猫窝");check("10367".equals(r.a.opened),"offline retry");}
   else r.notBound();
   check(t.writes==1,"rewrote on read");r.done(test);
  }
  System.out.println("PASS "+n+" checks across "+paths+" paths. No RF, no devices.");
 }
}''',
'android/os/Bundle':'''public class Bundle{public void putInt(String k,int v){}}''',
'android/nfc/TagLostException':'''public class TagLostException extends java.io.IOException {}''',
'android/nfc/FormatException':'''public class FormatException extends Exception {}''',
'android/nfc/Tag':'''public class Tag{
 public boolean ndef=true,format=false,classic=false,writable=true,loss,loseAfterWrite,deny,corrupt,uncertain;
 public int writes,formats,attempts,capacity=144; public boolean blankFormat;
 public cn.catrelay.pilot.FakeSpool spool; public boolean unknownData;
 public NdefRecord record;
 public byte[] id={5,7,8,2,3,1,4};
 public byte[] getId(){return id;}
 public String[] getTechList(){return new String[0];}
}''',
'android/nfc/Uri':'''public class Uri {
 final String url;public Uri(String url){this.url=url;}public String toString(){return url;}
}''',
'android/nfc/NdefRecord':'''import java.nio.charset.StandardCharsets;
public class NdefRecord {
 public static final short TNF_EMPTY=0,TNF_WELL_KNOWN=1;
 public static final byte[] RTD_TEXT={'T'},RTD_URI={'U'};
 public byte[] bytes;
 byte[] type;
 String address;
 public NdefRecord(short t,byte[] typ,byte[] id,byte[] data){type=typ;bytes=new byte[]{(byte)0xd0,0,0};}
 public static NdefRecord createTextRecord(String lang,String text){
  if(!"en".equals(lang))throw new AssertionError();
  NdefRecord r=new NdefRecord((short)1,RTD_TEXT,null,null);byte[] txt=text.getBytes(StandardCharsets.UTF_8);
  r.bytes=java.util.Arrays.copyOf(new byte[]{(byte)0xd1,1,(byte)(3+txt.length),'T',2,'e','n'},7+txt.length);
  System.arraycopy(txt,0,r.bytes,7,txt.length);return r;
 }
 public static NdefRecord createUri(String url){
  if(!url.startsWith("https://"))throw new AssertionError();
  NdefRecord r=new NdefRecord((short)1,RTD_URI,null,null);r.address=url;
  java.io.ByteArrayOutputStream b=new java.io.ByteArrayOutputStream();b.write(0xd1);b.write(1);b.write(url.length()-7);b.write('U');b.write(4);
  byte[] tail=url.substring(8).getBytes(StandardCharsets.US_ASCII);b.write(tail,0,tail.length);r.bytes=b.toByteArray();return r;
 }
 public byte[] getPayload(){return java.util.Arrays.copyOfRange(bytes,4,bytes.length);}
 public byte[] getId(){return new byte[0];}
 public byte[] getType(){return type;}
 public short getTnf(){return type==null?TNF_EMPTY:TNF_WELL_KNOWN;}
 public Uri toUri(){return address==null?null:new Uri(address);}
}''',
'android/nfc/NdefMessage':'''public class NdefMessage {
 final NdefRecord record;public NdefMessage(NdefRecord r){record=r;}
 public NdefRecord[] getRecords(){return new NdefRecord[]{record};}
 public byte[] toByteArray(){return record.bytes.clone();}
}''',
'android/nfc/tech/MifareUltralight':'''import android.nfc.*;
public class MifareUltralight implements AutoCloseable {
 private final Tag tag; MifareUltralight(Tag t){tag=t;}
 public static MifareUltralight get(Tag t){return t.classic?null:new MifareUltralight(t);}
 public void connect()throws TagLostException{if(tag.loss)throw new TagLostException();}
 public byte[] readPages(int page){byte[] d=new byte[16];if(page==0){d[12]=(byte)0xe1;d[13]=16;d[14]=18;}
 else if(tag.unknownData&&page==8)d[3]=7;return d;}
 public void close(){}
}''',
'android/nfc/tech/MifareClassic':'''import android.nfc.*;
import cn.catrelay.pilot.FakeSpool;
import java.io.IOException;
public class MifareClassic implements AutoCloseable {
 public static final int TYPE_CLASSIC=0;
 final Tag tag; final FakeSpool card;
 MifareClassic(Tag t){tag=t;card=t.spool;}
 public static MifareClassic get(Tag t){return t.classic?new MifareClassic(t):null;}
 public int getSize(){return 1024;}public int getType(){return TYPE_CLASSIC;}
 public int getSectorCount(){return 16;}public int getBlockCount(){return 64;}
 public void connect()throws IOException{if(tag.loss||card==null)throw new IOException();}
 public int sectorToBlock(int s){return card.sectorToBlock(s);}
 public int getBlockCountInSector(int s){return card.getBlockCountInSector(s);}
 public boolean authenticateSectorWithKeyA(int s,byte[] k)throws IOException{return card.authenticateSectorWithKeyA(s,k);}
 public boolean authenticateSectorWithKeyB(int s,byte[] k)throws IOException{return card.authenticateSectorWithKeyB(s,k);}
 public byte[] readBlock(int b)throws IOException{return card.readBlock(b);}
 public void writeBlock(int b,byte[] d)throws IOException{card.writeBlock(b,d);}
 public void close(){}
}''',
'android/nfc/tech/Ndef':'''import android.nfc.*;
public class Ndef implements AutoCloseable {
 final Tag t;Ndef(Tag t){this.t=t;}
 public static Ndef get(Tag t){return t.ndef?new Ndef(t):null;}
 public void connect()throws TagLostException{if(t.loss)throw new TagLostException();}
 public boolean isWritable(){return t.writable;}
 public int getMaxSize(){return t.capacity;}
 public NdefMessage getNdefMessage(){return t.record==null?null:new NdefMessage(t.record);}
 public void writeNdefMessage(NdefMessage m)throws FormatException,TagLostException{
  if(t.deny)throw new SecurityException(); if(!t.writable||m.toByteArray().length>t.capacity)throw new AssertionError();
  t.writes++;t.record=t.corrupt?null:m.getRecords()[0];
  if(t.spool!=null){
    byte[] tlv=new byte[720],n=m.toByteArray();tlv[0]=3;tlv[1]=(byte)n.length;
    System.arraycopy(n,0,tlv,2,n.length);tlv[2+n.length]=(byte)0xfe;
    for(int s=1;s<16;s++)for(int i=0;i<3;i++)System.arraycopy(tlv,((s-1)*3+i)*16,t.spool.memory[s*4+i],0,16);
  }
  if(t.loseAfterWrite)throw new TagLostException();
 }
 public void close(){}
}''',
'android/nfc/tech/NdefFormatable':'''import android.nfc.*;
public class NdefFormatable implements AutoCloseable {
 final Tag t;NdefFormatable(Tag t){this.t=t;}
 public static NdefFormatable get(Tag t){return t.format?new NdefFormatable(t):null;}
 public void connect()throws TagLostException{if(t.loss)throw new TagLostException();}
 public void format(NdefMessage m)throws FormatException{
  t.attempts++;if(t.deny)throw new SecurityException();if(t.uncertain)throw new FormatException();
  if(t.ndef || !t.format)throw new AssertionError();t.formats++;t.ndef=true;t.format=false;t.blankFormat=m==null;t.record=m==null?null:m.getRecords()[0];
 }
 public void close(){}
}'''
}
stubs['cn/catrelay/pilot/SessionChecks']=stubs['cn/catrelay/pilot/SessionChecks'].replace(' // RAW_TAG_CASES',(src/'tests/raw_session.java.inc').read_text('utf8'))
production=(java/'Hardware.java').read_text('utf8')
parts=production[production.index('    void scan(Consumer<String>'):production.index('    private boolean available(){')]+production[production.index('    private enum Step {'):]
stubs['cn/catrelay/pilot/SessionChecks']=stubs['cn/catrelay/pilot/SessionChecks'].replace(' // ORIGINAL_SESSION_SOURCE',parts)
(proof/'compiled-session-sha256.txt').write_text(hashlib.sha256(parts.encode()).hexdigest())
sources=[]
for name,body in stubs.items():
 path=d/(name+'.java');path.parent.mkdir(parents=True,exist_ok=True)
 path.write_text('package '+name.rsplit('/',1)[0].replace('/','.')+';\n'+body,encoding='utf8')
 sources.append(str(path))
jdk=Path(os.environ['JAVA_HOME'])/'bin'
cp=android/'hardware-tests/out'
out=d/'out';out.mkdir(exist_ok=True)
subprocess.run([str(jdk/'javac.exe'),'-Xlint:-options','--release','17','-encoding','UTF-8','-d',str(out),'-cp',str(cp),str(java/'SpoolSetup.java'),*sources],check=True)
result=subprocess.run([str(jdk/'java.exe'),'-Dfile.encoding=UTF-8','-cp',str(out)+os.pathsep+str(cp),'cn.catrelay.pilot.SessionChecks'],encoding='utf8',capture_output=True,timeout=15)
(proof/'session.log').write_text(result.stdout+result.stderr,encoding='utf-8')
print(result.stdout,result.stderr)
sys.exit(result.returncode)
