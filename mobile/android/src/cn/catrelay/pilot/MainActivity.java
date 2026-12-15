package cn.catrelay.pilot;

import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.util.Base64;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

public final class MainActivity extends Activity {
    static final int INK=0xff142f27,MUTED=0xff506958,GOLD=0xffffce49,GREEN=0xff17513f,PAPER=0xfffaf8ef;
    final String origin=BuildConfig.ORIGIN;
    boolean member;
    JSONObject state=new JSONObject();
    private RelayClient api;
    private Hardware hardware;
    private SpoolSetup spoolPage;
    private Screens screens;
    private PlacePicker places;
    private final ArrayDeque<Runnable> history=new ArrayDeque<>();
    private LinearLayout frame;
    private final ExecutorService images=Executors.newFixedThreadPool(3);
    private final android.util.LruCache<String,Bitmap> cache=new android.util.LruCache<String,Bitmap>(14*1024*1024){
        @Override protected int sizeOf(String key,Bitmap bmp){return bmp.getByteCount();}
    };
    private String fileToSave;
    private int revision,tab=0;
    private boolean posting;
    private ProgressBar progress;
    private AlertDialog loginDialog;
    private static final int EXPORT_FILE=540;
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        if(saved!=null)fileToSave=saved.getString("asset");
        api=new RelayClient(this);screens=new Screens(this);hardware=new Hardware(this);
        places=new PlacePicker(this);
        frame=col();
        frame.setBackgroundColor(PAPER);
        if(Build.VERSION.SDK_INT>=35){
            frame.setOnApplyWindowInsetsListener((view,insets)->{
                android.graphics.Insets b=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                view.setPadding(b.left,b.top,b.right,b.bottom);return insets;
            });
        }
        setContentView(frame);
        root(0);
        if(!link(getIntent()) && api.signed()){
            int now=revision;
            refresh(()->{if(revision==now)root(0);});
        }
    }
    @Override protected void onSaveInstanceState(Bundle out){out.putString("asset",fileToSave);super.onSaveInstanceState(out);}
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);
        // Android 16 can deliver an HTTPS tag as a normal VIEW intent.
        // A link alone cannot identify the physical tag being prepared.
        if(spoolPage!=null && i.getData()!=null && RelayTagPolicy.slug(origin,i.getDataString())!=null
                && spoolPage.keepPairForReadback())return;
        setIntent(i);
        link(i);
    }
    private boolean link(Intent i){
        if(i==null||i.getData()==null)return false;
        String slug=RelayTagPolicy.slug(origin,i.getDataString());
        if(slug==null){say("这条链接不属于楼下猫屋。");return false;}
        root(2);
        resolve(slug);
        return true;
    }
    @Override protected void onResume(){super.onResume();hardware.resume();places.resume();}
    @Override protected void onPause(){hardware.pause();if(spoolPage!=null)spoolPage.pause();places.pause();super.onPause();}
    @Override protected void onDestroy(){
        if(loginDialog!=null)loginDialog.dismiss();
        if(spoolPage!=null)spoolPage.close();
        places.close(); hardware.destroy();api.worker.shutdownNow();images.shutdownNow();cache.evictAll();super.onDestroy();
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        if(code==285) places.permission();
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    void say(String message){if(!isDestroyed()&&!isFinishing())Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
    LinearLayout col(){LinearLayout p=new LinearLayout(this);p.setOrientation(LinearLayout.VERTICAL);return p;}
    LinearLayout horizontal(){LinearLayout p=new LinearLayout(this);p.setGravity(Gravity.CENTER_VERTICAL);return p;}
    static JSONObject json(Object... pairs){
        JSONObject j=new JSONObject();
        try{for(int n=0;n<pairs.length;n+=2)j.put((String)pairs[n],pairs[n+1]);}
        catch(JSONException e){throw new IllegalArgumentException(e);}
        return j;
    }
    void tint(View v,int color,int r){
        GradientDrawable d=new GradientDrawable();d.setCornerRadius(dp(r));d.setColor(color);v.setBackground(d);v.setClipToOutline(true);
    }
    TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setLineSpacing(dp(2),1.04f);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return t;
    }
    Button button(String title,Runnable tap){
        Button b=new Button(this);b.setAllCaps(false);b.setStateListAnimator(null);b.setElevation(0);
        b.setText(title);b.setTextSize(15);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        b.setTextColor(INK);b.setMinimumWidth(0);b.setMinWidth(0);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        b.setPadding(dp(10),dp(9),dp(10),dp(9));b.setGravity(Gravity.CENTER);
        GradientDrawable d=new GradientDrawable();d.setColor(GOLD);d.setCornerRadius(dp(25));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x220e2510),d,null));
        b.setOnClickListener(v->tap.run());return b;
    }
    LinearLayout card(){LinearLayout c=col();tint(c,0xfffffef9,19);c.setPadding(dp(16),dp(16),dp(16),dp(16));return c;}
    void add(LinearLayout p,View v,int top){
        LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(-1,-2);l.topMargin=dp(top);p.addView(v,l);
    }
    void grow(LinearLayout p,View v){p.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    private void hideIme(){
        View f=getCurrentFocus();
        if(f!=null)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(f.getWindowToken(),0);
    }
    LinearLayout page(String title,int current,boolean back){
        return page(title,current,back,null);
    }
    LinearLayout page(String title,int current,boolean back,LinearLayout footer){
        if(spoolPage!=null){spoolPage.close();spoolPage=null;}
        hardware.cancelScan();hideIme();places.close();revision++;tab=current;
        frame.removeAllViews();
        LinearLayout bar=horizontal();bar.setPadding(dp(16),dp(6),dp(16),dp(4));
        if(back){
            Button b=button("‹ 返回",this::onBackPressed);b.setTextSize(14);tint(b,PAPER,12);bar.addView(b);
        }else{
            ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.cat);tint(mark,GOLD,12);
            bar.addView(mark,dp(34),dp(34));
        }
        TextView brand=text("  楼下猫屋",16,INK,true);grow(bar,brand);
        TextView flag=text("爱心接力  /  试拍",12,MUTED,true);bar.addView(flag);
        frame.addView(bar,-1,dp(58));
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);progress.setVisibility(posting?View.VISIBLE:View.INVISIBLE);frame.addView(progress,-1,dp(2));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content=col();content.setPadding(dp(20),dp(8),dp(20),dp(30));
        scroll.addView(content,new ScrollView.LayoutParams(-1,-2));frame.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(BuildConfig.DEMO)add(content,text("本机体验  ·  资料留在这台手机",13,GREEN,true),0);
        add(content,text(title,27,INK,true),0);
        if(footer!=null){
            footer.setBackgroundColor(0xfffffef9);
            footer.setPadding(dp(20),dp(8),dp(20),dp(8));
            frame.addView(footer,-1,-2);
            return content;
        }
        LinearLayout nav=horizontal();nav.setBackgroundColor(0xfffffef9);nav.setPadding(dp(10),dp(8),dp(10),dp(8));
        String[] labels={"附近","制作","接力","我的"};
        for(int i=0;i<labels.length;i++){
            final int dest=i;
            Button btn=button(labels[i],()->root(dest));btn.setTextSize(15);
            tint(btn,i==current?GOLD:0xfffffef9,22);btn.setSelected(i==current);nav.addView(btn,new LinearLayout.LayoutParams(0,dp(44),1));
        }
        frame.addView(nav,-1,-2);return content;
    }
    void go(Runnable render){history.push(render);render.run();}
    void root(int t){
        history.clear();
        switch(t){
            case 1:go(screens::make);break;
            case 2:go(this::relay);break;
            case 3:go(screens::mine);break;
            default:go(this::nearby);
        }
    }
    @Override public void onBackPressed(){
        if(posting){say("正在提交，请稍等。");return;}
        if(history.size()>1){history.pop();history.peek().run();}
        else if(tab!=0)root(0);else finish();
    }
    void load(ImageView v,String path){
        if(path==null||path.length()==0)return;
        v.setTag(path);
        Bitmap old=cache.get(path);
        if(old!=null){v.setImageBitmap(old);return;}
        images.execute(()->{
            try{
                byte[] buffer;
                if(path.startsWith("data:image/jpeg;base64,")){
                    buffer=Base64.decode(path.substring(path.indexOf(',')+1),Base64.DEFAULT);
                }else if(path.startsWith("/api/"))buffer=api.image(path);
                else buffer=RelayClient.read(getAssets().open(path.replace("/static/","")),6*1024*1024);
                Bitmap bmp=BitmapFactory.decodeByteArray(buffer,0,buffer.length);
                if(bmp==null)throw new IOException();
                if(!path.startsWith("data:")&&!path.startsWith("/api/"))cache.put(path,bmp);
                runOnUiThread(()->{if(!isDestroyed()&&path.equals(v.getTag()))v.setImageBitmap(bmp);});
            }catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&path.equals(v.getTag()))v.setContentDescription("图片暂未加载，请刷新重试");});}
        });
    }
    void post(String path,JSONObject data,Consumer<JSONObject> done){
        if(posting){say("正在提交，请稍等。");return;}
        posting=true;progress.setVisibility(View.VISIBLE);
        api.json(path,data,r->{posting=false;progress.setVisibility(View.INVISIBLE);done.accept(r);},
                    e->{posting=false;progress.setVisibility(View.INVISIBLE);say(e);});
    }
    void get(String path,Consumer<JSONObject> done){api.json(path,null,done,this::say);}
    void refresh(Runnable done){
        get("/api/state",r->{state=r;member=true;done.run();});
    }
    void expired(){getSharedPreferences("pair_resume_v1",MODE_PRIVATE).edit().clear().apply();member=false;state=new JSONObject();cache.evictAll();screens.clearSession();}
    void logout(){
        Runnable local=()->{api.clear();expired();root(0);say("已退出这个账号。");};
        api.json("/api/logout",new JSONObject(),r->local.run(),e->local.run());
    }
    EditText input(String hint,boolean secret){
        EditText field=new EditText(this);field.setHint(hint);field.setContentDescription(hint);field.setTextColor(INK);
        field.setTextSize(16);field.setSingleLine(true);field.setHintTextColor(MUTED);field.setPadding(dp(12),dp(12),dp(12),dp(12));
        if(secret)field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        tint(field,0xffedf1e7,12);return field;
    }
    void login(Runnable done){
        if(member){done.run();return;}
        if(api.signed()){api.json("/api/state",null,r->{member=true;state=r;done.run();},err->{if(!api.signed())login(done);else say(err);});return;}
        if(loginDialog!=null&&loginDialog.isShowing())return;
        ScrollView scroll=new ScrollView(this);LinearLayout form=col();form.setPadding(dp(20),dp(20),dp(20),dp(20));scroll.addView(form);
        add(form,text(BuildConfig.DEMO?"体验楼下猫屋":"参加爱心接力",23,INK,true),0);
        add(form,text(BuildConfig.DEMO?"已填好体验账号 "+BuildConfig.DEMO_USER+" 和密码 "+BuildConfig.DEMO_PASS+"。直接点进入即可，无需邀请。":"已有账号直接登录。第一次参加，请填好新账号、密码和单独收到的试拍邀请。",14,MUTED,false),8);
        EditText user=input("账号",false),pwd=input("密码，至少 8 位",true),invite=input("试拍邀请，仅注册时需要",true);
        add(form,user,16);add(form,pwd,10);if(BuildConfig.DEMO){user.setText(BuildConfig.DEMO_USER);pwd.setText(BuildConfig.DEMO_PASS);
            user.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);pwd.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }else add(form,invite,10);
        TextView feedback=text("",14,0xff993d25,false);add(form,feedback,8);
        AlertDialog d=new AlertDialog.Builder(this).setView(scroll).create();loginDialog=d;
        Button submit=button(BuildConfig.DEMO?"进入体验":"登录或注册",()->{});
        submit.setOnClickListener(v->{
            String name=user.getText().toString().trim(),key=pwd.getText().toString();
            if(name.isEmpty()||key.length()<8){feedback.setText("请输入账号和至少 8 位密码。");return;}
            submit.setEnabled(false);feedback.setText(BuildConfig.DEMO?"正在打开…":"正在连接…");d.setCancelable(false);
            api.json("/api/login",json("username",name,"password",key,"invite",invite.getText().toString().trim()),r->{
                d.dismiss();member=true;refresh(done);
            },error->{feedback.setText(error);submit.setEnabled(true);d.setCancelable(true);});
        });
        add(form,submit,5);d.show();
    }
    void picture(Consumer<String> done){hardware.picture(done);}
    void viewHomePoint(String number){go(()->places.browse(number));}

    // After an acknowledged POST, the only network operation on this page is a GET.
    void saved(SaveReceipt receipt,View submitted){
        say(BuildConfig.DEMO?"已保存到这台手机":receipt.title+" · "+receipt.detail);
        if(!submitted.isAttachedToWindow())return;
        history.clear();
        go(()->showReceipt(receipt));
    }
    private void showReceipt(SaveReceipt receipt){
        LinearLayout p=page(receipt.title,receipt.draft?3:2,false);
        TextView heading=text("猫窝 #"+receipt.number,22,INK,true);
        add(p,heading,22);
        add(p,text(BuildConfig.DEMO?"记录已保存在这台手机。":receipt.detail,16,INK,false),12);
        TextView note=text("",15,MUTED,false);
        add(p,note,16);
        Button retry=button("刷新记录",()->{});
        add(p,retry,14);
        int pageId=revision;
        Runnable read=()->{
            if(pageId!=revision||!receipt.beginRefresh())return;
            retry.setEnabled(false);
            note.setText("正在读取最新记录…");
            api.json("/api/state",null,r->{
                receipt.finishRefresh();
                if(pageId!=revision)return;
                state=r;member=true;
                JSONObject savedHome=home(receipt.number);
                if(receipt.draft)root(3);
                else if(receipt.newlyPlaced && canPair(savedHome)){
                    heading.setText(getString(R.string.paired_home,savedHome.optString("title"),receipt.number));
                    note.setText(BuildConfig.DEMO?"可以模拟配对，不需要实物，也不会写卡。":"现在可以配贴片，也可以稍后从猫窝详情进入。");
                    retry.setVisibility(View.GONE);
                    add(p,button(BuildConfig.DEMO?"模拟配贴片":"给猫窝配贴片",()->writeTag(receipt.number)),16);
                    quiet(p,"查看猫窝",()->homeDetail(receipt.number));
                }
                else if(savedHome!=null)homeDetail(receipt.number);
                else {root(2);say("已保存。现在无法查看这只猫窝。");}
            },error->{
                receipt.finishRefresh();
                if(pageId!=revision)return;
                if(!api.signed()){root(3);say("已保存。请重新登录查看。");return;}
                note.setText("已经保存，暂时读不到最新记录。联网后点下方刷新就好。");
                retry.setEnabled(true);
            });
        };
        retry.setOnClickListener(v->read.run());
        read.run();
    }

    void mapPick(JSONObject initial,Consumer<JSONObject> done){
        go(()->places.choose(initial,point->{
            if(history.size()>1)history.pop();
            done.accept(point);
        }));
    }
    private enum TagAction { COPY, VERIFY }
    private boolean canPair(JSONObject h){
        return member && h!=null && h.optBoolean("mine") && h.optBoolean("placed")
                && !h.optBoolean("archived") && !h.optBoolean("sample");
    }
    void writeTag(String number){
        if(!BuildConfig.DEMO){go(()->spoolGuide(number));return;}
        JSONObject h=home(number);
        if(!canPair(h)){say("请选择自己已放好的猫窝");return;}
        new AlertDialog.Builder(this).setTitle("模拟配对 · 不写实物")
            .setMessage("用本机的虚拟贴片打开「"+h.optString("title")+"」 #"+number+"？只会更新本机模拟记录。")
            .setNegativeButton("取消",null).setPositiveButton("模拟配对",(d,i)->{
                getSharedPreferences("demo",0).edit().putString("tag",number).apply();
                root(2);say("已模拟配对，点模拟碰一下查看。");
            }).show();
    }
    private void demoRelay(LinearLayout p){
        add(p,text("虚拟贴片练习",21,INK,true),18);
        add(p,text("选择自己的猫窝模拟配对，再点模拟碰一下核对编号。全程不会读写实物。",15,MUTED,false),8);
        if(!member){add(p,button("进入体验",()->login(()->root(2))),14);return;}
        String selected=getSharedPreferences("demo",0).getString("tag","");
        if(canPair(home(selected)))add(p,button("模拟碰一下 · #"+selected,()->homeDetail(selected)),14);
        JSONArray homes=state.optJSONArray("homes");
        if(homes!=null)for(int i=0;i<homes.length();i++){
            JSONObject h=homes.optJSONObject(i);
            if(canPair(h)){
                String id=h.optString("number");
                quiet(p,"配对 · "+h.optString("title")+" #"+id,()->writeTag(id));
            }
        }
        quiet(p,"新建猫窝",this::newHomeFromTag);
    }
    void newHomeFromTag(){go(()->screens.create(null));}
    void copyTagUrl(String number){ configureTag(number,TagAction.COPY); }
    void checkTagUrl(String number){ configureTag(number,TagAction.VERIFY); }
    private void configureTag(String number,TagAction action){
        JSONObject h=home(number);
        if(!canPair(h)){
            say("只有创建者能为已放好的猫窝配贴片。");return;
        }
        final int page=revision;
        get("/api/homes/"+number+"/tag",r->{
            if(page!=revision||!member||isFinishing()||isDestroyed())return;
            String url=r.optString("url");
            if(action==TagAction.VERIFY){hardware.verifyAddress(number,url);return;}
            if(RelayTagPolicy.slug(origin,url)==null){say("网址不符合猫窝贴片格式。");return;}
            new AlertDialog.Builder(this).setTitle("复制 "+number+" 号猫窝的网址？")
                .setMessage("剪贴板里只放猫窝网址，不含邀请或坐标。配贴片时会自动取回网址，无需复制。")
                .setNegativeButton("取消",null).setPositiveButton("复制网址",(d,i)->{
                    if(page!=revision||!member)return;
                    ClipboardManager clipboard=getSystemService(ClipboardManager.class);
                    if(clipboard==null){say("无法使用剪贴板。");return;}
                    clipboard.setPrimaryClip(ClipData.newPlainText("猫窝网址",url));
                    say("猫窝网址已复制。");
                }).show();
        });
    }
    // Hints contain no raw tag id, URL, session token or write authorisation.
    String pairHint(String number){
        if(number==null)return null;
        return getSharedPreferences("pair_resume_v1",MODE_PRIVATE).getString(number,null);
    }
    void savePairHint(String number,String value){
        if(number==null)return;
        android.content.SharedPreferences.Editor e=getSharedPreferences("pair_resume_v1",MODE_PRIVATE).edit();
        if(value==null)e.remove(number);else e.putString(number,value);
        e.apply();
    }
    boolean commitPairAttempt(String number,String value){
        return getSharedPreferences("pair_resume_v1",MODE_PRIVATE).edit().putString(number,value).commit();
    }
    void spoolGuide(){spoolGuide(null);}
    void spoolGuide(String number){
        LinearLayout body=page("给猫窝配贴片",tab,true);
        spoolPage=new SpoolSetup(this,hardware,body,number);
    }
    void fetchSpoolAddress(String number,Consumer<JSONObject> success,Consumer<String> error){
        api.json("/api/homes/"+number+"/tag",null,r->{
            String address=r.optString("url"),slug=RelayTagPolicy.slug(origin,address);
            if(slug==null){error.accept("没有取得这个猫窝的有效网址。");return;}
            api.json("/api/resolve/"+slug,null,resolved->{
                if(RelayTagPolicy.bound(origin,number,address,resolved.optString("number"),slug))
                    success.accept(r);
                else error.accept("服务器返回的猫窝编号不一致。请刷新猫窝资料。");
            },error);
        },error);
    }
    void share(String number){
        JSONObject h=home(number);
        if(h==null||!h.optBoolean("placed")||h.optBoolean("archived")||h.optBoolean("sample")){
            say("请在真实、已放好的猫窝里制作分享卡。");return;
        }
        hardware.share(h,state);
    }
    void export(String file){
        if(!Arrays.asList("make/classic.3mf","make/warm.3mf","make/tag.3mf",
                "make/outline.pdf","make/clearance.pdf","make/assembly.pdf",
                "guide/cat-note-a4.pdf").contains(file)){
            say("没有这份文件。");
            return;
        }
        fileToSave=file;
        String[] from={"classic","warm","tag","outline","clearance","assembly","cat-note-a4"};
        String[] as={"X2D-黑白门","H3C-向日葵黄与黑白门-四盘","H3C-扣盖横牌与六颗十字钉","42mm箱壁开孔纸样","六英寸净空圆卡","制作附册","猫窝纸条-A4"};
        String name=file.substring(file.indexOf('/')+1);
        for(int i=0;i<from.length;i++)if(name.startsWith(from[i]+"."))name=as[i]+name.substring(name.lastIndexOf('.'));
        Intent picker=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(file.endsWith(".pdf")?"application/pdf":"application/octet-stream").putExtra(Intent.EXTRA_TITLE,name);
        try{startActivityForResult(picker,EXPORT_FILE);}
        catch(ActivityNotFoundException e){say("没有找到可保存文件的应用。");}
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        if(hardware.result(code,result,data))return;
        if(code!=EXPORT_FILE){super.onActivityResult(code,result,data);return;}
        final String file=fileToSave;fileToSave=null;
        if(result!=RESULT_OK||file==null||data==null||data.getData()==null)return;
        final Uri dest=data.getData();
        if(!"content".equals(dest.getScheme())){say("请选择系统文件夹。");return;}
        images.execute(()->{
            try(InputStream in=getAssets().open(file);OutputStream out=getContentResolver().openOutputStream(dest,"wt")){
                if(out==null)throw new IOException();
                byte[] buffer=new byte[32768];int n;
                while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
            }catch(Exception e){runOnUiThread(()->say("没能保存，请重新选择文件夹。"));return;}
            runOnUiThread(()->say("文件已保存。"));
        });
    }
    JSONObject home(String number){
        JSONArray list=state.optJSONArray("homes");
        if(list!=null)for(int i=0;i<list.length();i++)if(number.equals(list.optJSONObject(i).optString("number")))return list.optJSONObject(i);
        String[] ids={"10364","10365","10366"},names={"幸福家园","花样家园","青禾大学"},cats={"小橘、芝麻","花卷","奶盖"};
        for(int i=0;i<3;i++)if(number.equals(ids[i]))return json("number",number,"title",names[i],"cats",cats[i],
            "sample",true,"placed",true,"photo","/static/guide/shade.webp","description","示例档案，供试拍练习使用。");
        return null;
    }
    void homeDetail(String number){
        if(home(number)==null){say("这只猫窝暂时无法查看。");return;}
        root(2);go(()->screens.detail(number));
    }
    void openNumber(String number){
        if(number==null||!number.matches("[0-9]{1,12}")){say("请填写猫窝编号。");return;}
        login(()->refresh(()->homeDetail(number)));
    }
    private void resolve(String slug){
        final int here=revision;
        if(!api.signed()){
            api.preview(slug,number->{
                if(here!=revision)return;
                go(()->{
                    LinearLayout p=page("猫窝 "+number,2,true);
                    hero(p,"guide/black-cat-nfc.png","猫窝门旁的黑猫标牌",142);
                    add(p,text("这是 "+number+" 号猫窝的接力入口。",19,INK,true),20);
                    add(p,text("只有试拍成员可以看照片和照护记录。碰贴片只查看，不会加入或打卡。",15,MUTED,false),10);
                    add(p,button("成员登录后查看",()->login(()->resolve(slug))),20);
                });
            },error->{if(here==revision)say(error);});
            return;
        }
        get("/api/resolve/"+slug,r->{
            if(here==revision)refresh(()->{if(here==revision)homeDetail(r.optString("number"));});
        });
    }
    void hero(LinearLayout p,String asset,String alt,int height){
        ImageView v=new ImageView(this);
        boolean badge=asset.equals("guide/black-cat-nfc.png");
        v.setScaleType(badge?ImageView.ScaleType.FIT_CENTER:ImageView.ScaleType.CENTER_CROP);
        tint(v,badge?PAPER:0xfff4eacc,22);
        v.setContentDescription(alt);load(v,asset);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(height));lp.topMargin=dp(16);p.addView(v,lp);
    }
    void quiet(LinearLayout p,String label,Runnable run){
        Button b=button(label,run);tint(b,0xffe2ecdf,25);add(p,b,10);
    }
    private void nearby(){
        LinearLayout p=page("附近的猫窝",0,false);
        hero(p,"guide/shade.webp","树荫下的橘猫和暖黄门猫窝，场景插画",184);
        if(BuildConfig.DEMO&&!member){
            add(p,button("进入体验 · 账号已填好",()->login(()->root(0))),14);
        }
        add(p,text("从一只泡沫箱开始",21,INK,true),17);
        add(p,text("找个干净的箱子，装上猫门。等有猫来住，邻居碰一下贴片，就能看到这里最近的照料记录。",15,MUTED,false),6);
        add(p,button("动手做一个猫窝",()->root(1)),15);
        quiet(p,"已经做好了，直接建档",()->go(()->screens.create(null)));
        LinearLayout strip=horizontal();strip.setPadding(0,dp(6),0,0);
        grow(strip,text("社区和校园",19,INK,true));
        Button map=button(BuildConfig.DEMO?"社区列表":"查看地图",()->go(()->places.browse()));tint(map,PAPER,12);map.setTextSize(14);strip.addView(map);
        add(p,strip,14);
        add(p,text(BuildConfig.DEMO?(member?"点开猫窝就能记录照料，切到「接力」可模拟碰贴片。":"登录后可查看示例，也可以自己创建猫窝。"):"只显示试拍组里的社区名。具体位置仅创建者自己可见。",13,MUTED,false),0);
        if(!member){
            if(!BuildConfig.DEMO)quiet(p,"登录后查看同组猫窝",()->login(()->root(0)));
            return;
        }
        listHomes(p);
        quiet(p,"刷新猫窝",()->refresh(()->root(0)));
    }
    void listHomes(LinearLayout p){
        JSONArray list=state.optJSONArray("homes");int count=0;
        if(list!=null)for(int i=0;i<list.length();i++){
            JSONObject h=list.optJSONObject(i);
            if(!h.optBoolean("placed")||h.optBoolean("archived"))continue;
            count++;String number=h.optString("number");
            LinearLayout c=card(),row=horizontal();ImageView v=new ImageView(this);
            tint(v,0xfff5eaca,13);v.setScaleType(ImageView.ScaleType.CENTER_CROP);load(v,h.optString("photo"));
            row.addView(v,dp(72),dp(70));LinearLayout labels=col();labels.setPadding(dp(12),0,dp(4),0);
            add(labels,text(h.optString("title"),17,INK,true),0);
            add(labels,text(h.optString("area")+"  ·  #"+number,13,MUTED,false),5);
            grow(row,labels);row.addView(text("›",24,GREEN,true));c.addView(row);add(p,c,12);
            c.setOnClickListener(view->go(()->screens.detail(number)));
        }
        if(count==0)add(p,text("还没有已放好的猫窝。放好第一只后，这里就会出现照片。",15,MUTED,false),12);
    }
    private void tagEntry(LinearLayout parent,String title,String help,int symbol,boolean visit,Runnable tap){
        LinearLayout row=horizontal();
        row.setPadding(dp(16),dp(17),dp(14),dp(17));
        tint(row,visit?0xffffe6a1:0xffdeecdf,22);
        row.setFocusable(true);
        row.setContentDescription(title+"。"+help);
        android.util.TypedValue feedback=new android.util.TypedValue();
        if(getTheme().resolveAttribute(android.R.attr.selectableItemBackground,feedback,true) && feedback.resourceId!=0)
            row.setForeground(getDrawable(feedback.resourceId));
        ImageView icon=new ImageView(this);
        icon.setImageResource(symbol);
        icon.setColorFilter(INK);
        tint(icon,visit?GOLD:0xffc2dfcb,15);
        icon.setPadding(dp(10),dp(10),dp(10),dp(10));
        row.addView(icon,dp(48),dp(48));
        LinearLayout words=col();words.setPadding(dp(14),0,dp(8),0);
        add(words,text(title,18,INK,true),0);
        add(words,text(help,14,MUTED,false),4);
        grow(row,words);row.addView(text("›",25,GREEN,true));
        row.setOnClickListener(v->tap.run());add(parent,row,12);
    }
    void enterTagNumber(){root(2);}
    private void relay(){
        LinearLayout p=page("爱心接力",2,false);
        hero(p,"guide/black-cat-nfc.png","固定箱壁上的黑猫 NFC 横牌",124);
        if(BuildConfig.DEMO){demoRelay(p);return;}
        tagEntry(p,"碰一下，查看猫窝","查看最近的照料记录，不会自动打卡。",R.drawable.tag_read,true,()->hardware.scan(this::resolve));
        tagEntry(p,"给猫窝配贴片","检查旧料盘或空白贴片，写入猫窝网址。",R.drawable.tag_write,false,()->go(this::spoolGuide));
        LinearLayout c=card();add(p,c,18);
        add(c,text("也可以输入编号",16,INK,true),0);
        EditText number=input("猫窝编号",false);number.setInputType(InputType.TYPE_CLASS_NUMBER);
        add(c,number,9);quiet(c,"查看猫窝",()->openNumber(number.getText().toString().trim()));
        if(member){
            add(p,text("同组的猫窝",19,INK,true),20);
            listHomes(p);quiet(p,"打开示例猫窝 #10364",()->openNumber("10364"));
        }
    }
}
