from pathlib import Path
import hashlib, os, sys, subprocess
src=Path(__file__).resolve().parents[1]
proof=src/'offline-results'
proof.mkdir(exist_ok=True)
android=src/'android'
java=android/'src/cn/catrelay/pilot'
d=proof/'controller'
d.mkdir(exist_ok=True)
# Only UI widgets, a URL lookup and hardware call boundaries are doubled. Compile the original controller itself.
stubs={
'android/app/Dialog':'''public class Dialog {public void dismiss(){} public void show(){}}''',
'android/app/AlertDialog':'''public class AlertDialog extends Dialog {
 public interface Click {void go(Dialog d, int i);}
 public static class Builder {
  public Builder(Object activity){} public Builder setTitle(String s){return this;} public Builder setMessage(String s){return this;}
  public Builder setPositiveButton(String s, Click c){return this;} public Builder setNegativeButton(String s,Click c){return this;}
  public Builder setItems(String[] s,Click c){return this;} public AlertDialog show(){return new AlertDialog();}
 }
}''',
'android/widget/LinearLayout':'''public class LinearLayout { public Runnable clean=()->{}; public void removeAllViews(){clean.run();} }''',
'org/json/JSONObject':'''public class JSONObject {
 public String url="";
 public String optString(String k){return "number".equals(k)?"10367":"url".equals(k)?url:"test";}
 public boolean optBoolean(String k){return k.equals("mine")||k.equals("placed");}
 public JSONArray optJSONArray(String k){return null;}
}''',
'org/json/JSONArray':'''public class JSONArray {public JSONObject optJSONObject(int i){return null;}public int length(){return 0;}}''',
'cn/catrelay/pilot/ControllerChecks':'''import java.util.*;
import java.util.function.*;
import android.app.Dialog;
import android.widget.LinearLayout;
import org.json.JSONObject;
import cn.catrelay.pilot.SpoolProof.*;
class NfcPanel extends Dialog {
 static Runnable yes;
 NfcPanel(MainActivity a,String c,String title,String body,String action,Runnable proceed,Runnable cancel,boolean busy){yes=proceed;}
 static void confirm(){ Runnable r=yes;yes=null;if(r==null)throw new AssertionError("missing confirmation"); r.run();}
 public void dismiss(){yes=null;}
}
class MainActivity {
 final Map<String,String> hints=new HashMap<>();
 String pairHint(String number){return hints.get(number);}
 void savePairHint(String n,String v){ if(v==null)hints.remove(n);else hints.put(n,v); }
 void enterTagNumber(){}
 static final int GREEN=1,INK=2,MUTED=3;
 String origin="https://pilot.test",url=origin+"/n/abcdefabcdefabcdef",opened="";
 boolean member=true,online=true;
 JSONObject state=new JSONObject();
 Map<String,Runnable> actions=new HashMap<>();
 LinearLayout col(){LinearLayout p=new LinearLayout();p.clean=actions::clear;return p;}
 LinearLayout card(){return new LinearLayout();}
 void add(LinearLayout l,Object v,int n){}
 Object text(String s,int i,int j,boolean b){return s;}
 Object button(String s,Runnable r){actions.put(s,r);return s;}
 void quiet(LinearLayout l,String s,Runnable r){actions.put(s,r);}
 void hero(LinearLayout l,String n,String a,int i){}
 JSONObject home(String s){return "10367".equals(s)?state:null;}
 void openNumber(String n){opened=n;}
 void newHomeFromTag(){}
 void login(Runnable cb){cb.run();}
 void say(String message){}
 void fetchSpoolAddress(String id,Consumer<JSONObject> ok,Consumer<String> fail){
  JSONObject r=new JSONObject();r.url=url;
  if(online)ok.accept(r);else fail.accept("offline");
 }
 void tap(String title){
  if(!actions.containsKey(title))throw new AssertionError(title+" missing: "+actions.keySet());
  actions.get(title).run();
 }
}
class Hardware {
 Stage initial; Runnable completion;int changes;
 Hardware(Stage start){initial=start;}
 boolean foreground(){return true;}
 void cancelScan(){completion=null;}
 static int bytesFor(String url){return TestPairPath.message(url).length;}
 void inspect(SpoolProof p,String n,String url){
  boolean fmt=initial==Stage.ORIGINAL;
  boolean writable=initial==Stage.REUSABLE;
  if(initial==Stage.BLOCKED){p.report(Stage.BLOCKED,"",null);return;}
  if(!p.accept(TestPairPath.A,true,!fmt,fmt,true))throw new AssertionError();
  p.report(initial,"",new Snapshot(initial,true,fmt,writable,writable?716:0,null,writable?TestPairPath.OLD:null));
 }
 void change(SpoolProof p,Snapshot snap,Change c,String n,String url){throw new AssertionError("missing preparation");}
 void change(SpoolProof p,Snapshot snap,Change c,String n,String url,PrepareFlow f){
  if(f==null || !f.matches(n,url))throw new AssertionError("unconfirmed");
  String slug=RelayTagPolicy.slug("https://pilot.test",url);
  byte[] payload=c==Change.WRITE?TestPairPath.message(url):c==Change.INITIALIZE?new byte[0]:TestPairPath.EMPTY;
  if(!p.consume(snap,c,slug,c==Change.INITIALIZE?bytesFor(url):payload.length))throw new AssertionError("not eligible");
  changes++; p.report(Stage.RECHECK,"");
  completion=()->{
   TagReadback receipt=c==Change.INITIALIZE?TagReadback.blankFormat():new TagReadback(c,payload);
   if(!receipt.start() || (c!=Change.INITIALIZE&&!receipt.compareOnConnection(payload)))throw new AssertionError("same connection");
   if(c==Change.WRITE)f.wrote(true);else f.prepared(true);
   if(!receipt.armReadOnly() || !p.accept(TestPairPath.A,true,true,false,false) || !receipt.verifyNewDiscovery(payload))throw new AssertionError("confirmation");
   Stage stage=c==Change.WRITE?Stage.WRITTEN:Stage.READY;
   p.report(stage,"",new Snapshot(stage,true,false,true,716,c==Change.WRITE?slug:null,payload));
  };
 }
 void complete(){Runnable r=completion;completion=null;if(r==null)throw new AssertionError("no operation");r.run();}
}
public class ControllerChecks {
 static int count;
 static void check(boolean cond){if(!cond)throw new AssertionError("check "+count);count++;}
 public static void main(String[] args){
  for(Stage first:new Stage[]{Stage.ORIGINAL,Stage.REUSABLE}){
   for(String scenario:new String[]{"normal","offline","switch","prechange","pause","retry","close"}){
    MainActivity a=new MainActivity();Hardware h=new Hardware(first);
    SpoolSetup screen=new SpoolSetup(a,h,new LinearLayout(),"10367");
    a.tap("检查贴片");check(h.changes==0);
    a.tap("为 10367 号准备贴片");check(h.changes==0);NfcPanel.confirm();check(h.changes==0);
    if(scenario.equals("pause")){screen.pause();check(NfcPanel.yes==null && h.changes==0);screen.close();continue;}
    if(scenario.equals("prechange"))a.url=a.origin+"/n/aaaaaaaaaaaaaaaaaa";
    NfcPanel.confirm();
    if(scenario.equals("prechange")){check(h.changes==0 && !a.actions.containsKey("查看猫窝"));screen.close();continue;}
    check(h.changes==1);check(!a.actions.containsKey("查看猫窝"));
    if(scenario.equals("close")){screen.close();check(h.completion==null);continue;}
    h.complete();check(h.changes==1);check(NfcPanel.yes!=null);
    if(scenario.equals("switch"))a.url=a.origin+"/n/aaaaaaaaaaaaaaaaaa";
    NfcPanel.confirm();
    if(scenario.equals("switch")){check(h.changes==1 && !a.actions.containsKey("查看猫窝"));screen.close();continue;}
    check(h.changes==2);check(!a.actions.containsKey("查看猫窝"));
    if(scenario.equals("offline"))a.online=false;
    if(scenario.equals("retry"))a.url=a.origin+"/n/aaaaaaaaaaaaaaaaaa";
    h.complete();
    if(scenario.equals("retry")){check(!a.actions.containsKey("查看猫窝")&&h.changes==2);screen.close();continue;}
    if(!a.online){check(!a.actions.containsKey("查看猫窝"));a.online=true;a.tap("只重查服务器");}
    a.tap("查看猫窝");check(a.opened.equals("10367") && h.changes==2);screen.close();
   }
  }
  for(Stage stage:new Stage[]{Stage.BLOCKED,Stage.ADDRESS,Stage.OCCUPIED,Stage.UNUSABLE}){
   MainActivity a=new MainActivity();Hardware h=new Hardware(stage);
   SpoolSetup screen=new SpoolSetup(a,h,new LinearLayout(),"10367");a.tap("检查贴片");
   check(!a.actions.containsKey("为 10367 号准备贴片")&&!a.actions.containsKey("写入 10367 号猫窝")&&h.changes==0);screen.close();
  }
  System.out.println("PASS "+count+" checks / 18 paths: real SpoolSetup controller, UI, network and NFC test doubles, no hardware");
 }
}'''
}
sources=[]
for name,body in stubs.items():
 path=d/(name+'.java');path.parent.mkdir(parents=True,exist_ok=True)
 path.write_text('package '+name.rsplit('/',1)[0].replace('/','.')+';\n'+body,encoding='utf8')
 sources.append(str(path))
jdk=Path(os.environ['JAVA_HOME'])/'bin'
cp=android/'hardware-tests/out'
out=d/'out';out.mkdir(exist_ok=True)
subprocess.run([str(jdk/'javac.exe'),'-Xlint:-options','--release','8','-encoding','UTF-8','-d',str(out),'-cp',str(cp),str(java/'SpoolSetup.java'),*sources],check=True)
result=subprocess.run([str(jdk/'java.exe'),'-Dfile.encoding=UTF-8','-cp',str(out)+os.pathsep+str(cp),'cn.catrelay.pilot.ControllerChecks'],encoding='utf8',capture_output=True,timeout=15)
(proof/'controller.log').write_text(result.stdout+result.stderr,encoding='utf-8')
print(result.stdout,result.stderr)
sys.exit(result.returncode)
