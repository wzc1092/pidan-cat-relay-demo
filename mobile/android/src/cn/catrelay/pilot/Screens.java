package cn.catrelay.pilot;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.AtomicFile;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import static cn.catrelay.pilot.MainActivity.*;

final class Screens {
    private final MainActivity a;
    private final SharedPreferences prefs;
    private final AtomicFile local;
    private static final int SAGE=0xffe4eddf, HONEY=0xffffefba, RED=0xff913d29;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final String[] TYPES={"water","clean","feed","watch","hinge","bedding","rain","repair"};
    private static final String[] LABELS={"换水","清洁","添粮","观察","检查门扇","更换垫料","防雨检查","维修猫箱"};
    private static final String[] NOTES={"换了清水。","打扫了猫窝。","添了一份猫粮。","看见猫咪来过。","检查了猫门。","换了干燥的垫料。","检查了窝底和箱盖。","修好了猫窝。"};
    private static final String NOTE="这是猫窝，有人照料，请勿清走。我们会定期来打扫，谢谢！";
    private static final String GUIDE_SEEN="placement.fixedPager.seen";
    private static final String[] PHOTOS={"note","move","shade","rain","door"};
    private static final String[] HEADINGS={"给泡沫箱贴张纸条","离垃圾站远一点","蹲下来，看看猫往哪儿走","下雨时，水会流到哪儿？","从里面也推一次门"};
    private static final String[] GUIDE={
        "猫不在时，泡沫箱容易被当成空箱收走。把纸条贴在箱子侧面，用透明胶带封好四边。",
        "垃圾桶旁边常有车来清运。就算贴了纸条，猫窝也可能和旧纸箱一起被收走。\n\n先问问物业或保洁师傅，附近哪块空地能放猫窝，又不挡路。",
        "找一处猫常去、午后还有树荫的地方。窝门朝着空地，猫受了惊，能跑进旁边的树丛。\n\n如果猫一出门就是车道、停车位或遛狗的小路，换个位置。",
        "顺着地上的水痕找一块干地，避开落水管和草坪喷头。把窝垫高放平，轻按四角，看会不会晃。\n\n下过第一场雨，再来摸摸窝底。如果湿了，及时换个干爽的地方。",
        "让窝门背风。从里外各推一次，再轻推门扇一侧。松手后，门要能自己落回去。滑到一边会卡住，就先修好再放。"
    };
    private Draft form;
    private Care pending;
    private String justCreated="";
    private final Set<Integer> kit = new HashSet<>();
    private final String[] dimensions={"","",""};

    Screens(MainActivity activity) {
        a=activity;
        prefs=a.getSharedPreferences("catrelay.guide", Context.MODE_PRIVATE);
        local=new AtomicFile(new File(a.getNoBackupFilesDir(),"home-pending.json"));
    }
    void clearSession() { form=null; pending=null; justCreated=""; }

    private static JSONObject json(Object... args) {
        JSONObject obj=new JSONObject();
        try {
            for(int i=0;i<args.length;i+=2) obj.put((String)args[i],args[i+1]);
        } catch (JSONException e) { throw new IllegalArgumentException(e); }
        return obj;
    }
    private static String value(JSONObject o,String k) {
        return o==null || o.isNull(k) ? "" : o.optString(k);
    }
    private static String uid() { return UUID.randomUUID().toString(); }
    private JSONArray rows(String name) {
        JSONArray arr=a.state==null?null:a.state.optJSONArray(name);
        return arr==null ? new JSONArray() : arr;
    }
    private TextView line(LinearLayout p,String str,int size,int color,boolean bold,int margin) {
        TextView t=a.text(str,size,color,bold);
        t.setLineSpacing(a.dp(size>=20?1:3),1);
        a.add(p,t,margin);
        return t;
    }
    private void head(LinearLayout p,String s){ line(p,s,20,INK,true,20); }
    private TextView sub(LinearLayout p,String s){ return line(p,s,14,MUTED,false,7); }
    private void paragraph(LinearLayout p,String s){line(p,s,16,INK,false,9);}
    private LinearLayout panel(LinearLayout p,int gap) {
        LinearLayout c=a.card(); a.add(p,c,gap);return c;
    }
    private LinearLayout row(LinearLayout p,int margin) {
        LinearLayout r=new LinearLayout(a);
        r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);
        a.add(p,r,margin);
        return r;
    }
    private void cell(LinearLayout row,View child,int weight,int left) {
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,weight);
        lp.leftMargin=a.dp(left);row.addView(child,lp);
    }
    private void surface(View v,int color,int radius) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(color);g.setCornerRadius(a.dp(radius));v.setBackground(g);
        v.setClipToOutline(true);
    }
    private Button pill(String title,Runnable task,int color) {
        Button b=a.button(title,task);
        b.setTextSize(14);b.setAllCaps(false);
        b.setTextColor(color==GREEN ? Color.WHITE : INK);
        b.setPadding(a.dp(8),a.dp(9),a.dp(8),a.dp(9));
        b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(a.dp(44));b.setMinimumHeight(a.dp(44));
        surface(b,color,22);return b;
    }
    private void primary(LinearLayout p,String title,Runnable task){a.add(p,a.button(title,task),14);}
    private void quiet(LinearLayout p,String title,Runnable task){a.add(p,pill(title,task,SAGE),10);}
    private void pair(LinearLayout p,String left,Runnable l,String right,Runnable r) {
        LinearLayout band=row(p,11);
        cell(band,pill(left,l,SAGE),1,0);cell(band,pill(right,r,GOLD),1,8);
    }
    private ImageView art(LinearLayout p,String path,String alt,int height,boolean center,int top) {
        ImageView v=new ImageView(a);v.setContentDescription(alt);
        v.setScaleType(center?ImageView.ScaleType.FIT_CENTER:ImageView.ScaleType.CENTER_CROP);
        surface(v,center?PAPER:SAGE,17);a.add(p,v,top);
        v.getLayoutParams().height=a.dp(height);
        if(!path.isEmpty()) a.load(v,path);
        return v;
    }
    private EditText field(LinearLayout p,String label,String hint,String initial,int limit,int lines,Consumer<String> changed) {
        if(!label.isEmpty()) line(p,label,15,INK,true,16);
        EditText e=new EditText(a);e.setHint(hint);e.setContentDescription(label.isEmpty()?hint:label);
        e.setTextColor(INK);e.setHintTextColor(MUTED);e.setTextSize(16);
        e.setPadding(a.dp(13),a.dp(11),a.dp(13),a.dp(11));
        e.setGravity(Gravity.TOP|Gravity.START);
        e.setSingleLine(lines==1);e.setMinLines(lines);
        e.setInputType(InputType.TYPE_CLASS_TEXT|(lines==1?0:InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        e.setText(initial);
        GradientDrawable g=new GradientDrawable();g.setColor(0xfffffef9);g.setStroke(a.dp(1),0xffbdceb9);
        g.setCornerRadius(a.dp(12));e.setBackground(g);
        e.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable value){changed.accept(value.toString());}
        });
        a.add(p,e,7);return e;
    }
    private void confirm(String title,String body,String ok,Runnable task) {
        new AlertDialog.Builder(a).setTitle(title).setMessage(body)
            .setNegativeButton("取消",null).setPositiveButton(ok,(d,w)->task.run()).show();
    }

    // A maker can start with measurements or skip directly to an existing shelter.
    void make() {
        LinearLayout p=a.page("制作猫窝",1,false);
        art(p,"guide/shade.webp","橘猫从树荫下的猫窝旁走过，场景插画",176,false,0);
        line(p,"家里有个泡沫箱",25,INK,true,16);
        sub(p,"先量一量箱壁，再选猫门。已经做好了，可以直接拍照。");
        primary(p,"我已做好，去建档",()->a.go(()->create(null)));
        if(local.getBaseFile().isFile()) quiet(p,"继续填写本机草稿",this::resume);
        LinearLayout c=panel(p,18);
        line(c,"01   先量一下箱壁",19,INK,true,0);
        sub(c,"量准备开门的那一块，避开箱盖和圆角。三个尺寸都填毫米。");
        LinearLayout dims=row(c,0);
        EditText[] f=new EditText[3];
        String[] tags={"壁厚","平面宽","平面高"};
        for(int i=0;i<3;i++) {
            LinearLayout col=new LinearLayout(a);col.setOrientation(LinearLayout.VERTICAL);
            cell(dims,col,1,i==0?0:6);
            int index=i;
            f[i]=field(col,tags[i],new String[]{"如 42","如 455","如 275"}[i],dimensions[i],5,1,s->dimensions[index]=s);
            f[i].setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        }
        TextView result=sub(c,"一号门框宽 194、高 214 毫米。请先检查门框和箱壁是否贴合。");
        quiet(c,"看看能不能装",()-> {
            try {
                float t=Float.parseFloat(f[0].getText().toString()),w=Float.parseFloat(f[1].getText().toString()),h=Float.parseFloat(f[2].getText().toString());
                if(t<=0 || w<=0 || h<=0) throw new NumberFormatException();
                if(w<194 || h<214)result.setText("这面墙放不下门框。换到更宽、更高的平面重新量。");
                else if(t<40 || t>42)result.setText("超出本款门框的参考壁厚，请先实物比对，不要直接套用 42 毫米纸样。");
                else result.setText("尺寸初筛合适。"+(t==42?"可先试贴 42 毫米纸样。":"请用打印定位板比对，纸样只按 42 毫米制作。")+"再检查门两边各有 175 毫米活动空间，四个钉位都落在完整箱壁上。");
            } catch(NumberFormatException ex) { result.setText("请填完整的壁厚、平面宽和平面高，单位是毫米。"); }
        });
        LinearLayout parts=panel(p,12);
        line(parts,"02   备齐材料",19,INK,true,0);
        String[] items={"干净、能盖紧的泡沫箱","猫门、定位板和四颗门钉","直尺、记号笔、小刀和剪刀","布基胶带或透明胶带、保暖材料和纸条"};
        for(int i=0;i<items.length;i++) {
            final int n=i;
            android.widget.CheckBox chk=new android.widget.CheckBox(a);
            chk.setText(items[i]);chk.setTextSize(15);chk.setTextColor(INK);chk.setChecked(kit.contains(i));
            chk.setMinHeight(a.dp(43));
            chk.setOnCheckedChangeListener((v,checked)->{if(checked)kit.add(n);else kit.remove(n);});
            a.add(parts,chk,4);
        }
        sub(parts,"选装猫牌时，再带上面盖、底板、两颗钉和一枚 NFC 贴片。");
        quiet(parts,"检查旧料盘或空白贴片",()->a.go(a::spoolGuide));
        LinearLayout print=panel(p,12);
        line(print,"03   选一款打印",19,INK,true,0);
        art(print,"make/box.jpg","一号猫门参考图",166,true,12);
        paragraph(print,"H3C 选第 1 盘黄门或第 2 盘黑白门，再印第 3 盘定位板和六颗十字钉。四颗装门，另两颗供第 4 盘猫牌使用。只装门时留两颗备用。");
        sub(print,"按 0.4 毫米喷嘴、0.20 毫米层高估算，H3C 黄门套件约 93 克、2 小时 34 分，黑白约 91 克、2 小时 33 分。选印猫牌约 22 克、53 分。X2D 黑白款用原双盘和四颗配套钉，约 91 克、2 小时 56 分。安装另计。");
        quiet(print,"黄门或黑白门  ·  H3C 四盘 / PLA",()->a.export("make/warm.3mf"));
        quiet(print,"黑白版  ·  X2D / PETG",()->a.export("make/classic.3mf"));
        sub(print,"导出 3MF 后用 Bambu Studio 打开。保持原尺寸，核对材料、颜色和盘号后切片。下方补件含猫牌和六颗十字钉，已印齐的不用重复印。");
        quiet(print,"H3C 补件  ·  黑猫牌和六颗十字钉",()->a.export("make/tag.3mf"));
        LinearLayout install=panel(p,12);
        line(install,"04   装上猫门",19,INK,true,0);
        art(install,"guide/door.webp","手动检查猫门，场景插画",150,false,12);
        quiet(install,"看图安装",()->a.go(()->{
            LinearLayout body=a.page("开孔和安装",1,true);
            ImageView chart=new ImageView(a);
            chart.setAdjustViewBounds(true);
            chart.setContentDescription("一号四盘清单、开孔安装、猫牌装配和十字钉试装");
            a.add(body,chart,0);
            a.load(chart,"make/assembly.jpg");
            quiet(body,"导出制作附册",()->a.export("make/assembly.pdf"));
        }));
        paragraph(install,"用定位板描内圈，标出四个钉位。用纸样时按原大打印，先量准 100 毫米标尺。");
        pair(install,"42 毫米纸样",()->a.export("make/outline.pdf"),"制作附册",()->a.export("make/assembly.pdf"));
        paragraph(install,"取下模板，按附册开孔，保留四角。清净泡沫碎屑和毛刺。H3C 十字钉先在同厚边料上试一颗。让四颗钉沿门框孔就位，门框对准箱壁，四角依次按牢。检查内侧没有露尖、松动或裂口。");
        paragraph(install,"内外各留至少 175 毫米。门推到两边都要能自己落回。猫还不敢推门时，先让它熟悉安全的敞口。");
        quiet(install,"导出 6 英寸通行圆卡",()->a.export("make/clearance.pdf"));
        head(p,"05   选个合适的位置");
        sub(p,"先和物业或保洁师傅打声招呼。放好以后，从侧前方拍一张。");
        primary(p,"看摆放指南",()->a.go(this::guide));
        quiet(p,"下载 A4 纸条",()->a.export("guide/cat-note-a4.pdf"));
    }

    void guide() { guideFlow(()->create(null),"去新建猫窝"); }

    private void guideFlow(Runnable after,String cta) {
        Runnable finish=()->{prefs.edit().putBoolean(GUIDE_SEEN,true).apply();after.run();};
        LinearLayout nav=a.horizontal();
        LinearLayout p=a.page("猫窝摆放指南",1,true,nav);
        int[] selected={0};
        Button skip=pill("跳过",finish,SAGE);
        LinearLayout bar=row(p,0);
        TextView count=a.text("",14,MUTED,true);
        cell(bar,count,3,0);cell(bar,skip,1,6);
        LinearLayout caption=new LinearLayout(a);caption.setOrientation(LinearLayout.VERTICAL);
        Button prev=pill("上一张",()->{},SAGE),next=pill("下一张",()->{},GOLD);
        ScreenGallery pager=new ScreenGallery(a,PHOTOS,HEADINGS,index->{
            selected[0]=index;
            count.setText((index==0?"向左滑动   ":"")+(index+1)+" / "+PHOTOS.length);
            skip.setVisibility(index==PHOTOS.length-1?View.INVISIBLE:View.VISIBLE);
            ((android.widget.ScrollView)p.getParent()).scrollTo(0,0);
            next.setText(index==4 ? cta : "下一张");
            prev.setVisibility(index==0 ? View.GONE : View.VISIBLE);
            caption.removeAllViews();
            line(caption,HEADINGS[index],22,INK,true,12);
            paragraph(caption,GUIDE[index]);
            if(index==0) {
                LinearLayout note=panel(caption,12);surface(note,HONEY,15);
                line(note,NOTE,15,INK,true,0);
                pair(note,"复制纸条文字",()->{
                    ClipboardManager cb=(ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE);
                    cb.setPrimaryClip(ClipData.newPlainText("猫窝纸条",NOTE));a.say("纸条已复制");
                },"下载 A4 纸条",()->a.export("guide/cat-note-a4.pdf"));
            } else if(index==4) {
                LinearLayout r=row(caption,12);
                ImageView badge=new ImageView(a);badge.setAdjustViewBounds(true);badge.setContentDescription("新版黑猫 NFC 横牌");
                a.load(badge,"guide/black-cat-nfc.png");cell(r,badge,4,0);
                cell(r,a.text("用另两颗钉把底板按牢在门旁的固定箱壁上，避开门框。放好已配对的贴片，扣上面盖前后各读一次，核对编号。",14,MUTED,false),6,12);
            }
        });
        surface(pager,SAGE,20);a.add(p,pager,12);a.add(p,caption,2);
        cell(nav,prev,2,0);cell(nav,next,3,8);
        prev.setOnClickListener(v->pager.select(selected[0]-1));
        next.setOnClickListener(v->{if(selected[0]==4)finish.run();else pager.select(selected[0]+1);});
        pager.select(0);
    }

    private static final class Draft {
        final String number,existing;
        String op=uid(),title,area,cats,description,directions,photo="";
        JSONObject point;
        final int revision;
        final boolean placed;
        Draft(JSONObject source) {
            number=value(source,"number");existing=value(source,"photo");
            title=value(source,"title");area=value(source,"area");cats=value(source,"cats");
            description=value(source,"description");directions=value(source,"directions");
            point=source==null?null:source.optJSONObject("point");
            revision=source==null?0:source.optInt("revision");
            placed=source!=null && source.optBoolean("placed");
        }
        JSONObject safeCopy() {
            return json("op",op,"photo",photo,"title",title,"area",area,"cats",cats,"description",description);
        }
    }

    private Draft readDraft() throws IOException,JSONException {
        JSONObject saved=new JSONObject(new String(local.readFully(),StandardCharsets.UTF_8));
        Draft d=new Draft(null);
        d.op=saved.getString("op"); d.photo=saved.getString("photo");
        d.title=saved.optString("title");d.area=saved.optString("area");
        d.cats=saved.optString("cats");d.description=saved.optString("description");
        boolean sample=BuildConfig.DEMO && "guide/shade.webp".equals(d.photo);
        if((!sample && !d.photo.startsWith("data:image/jpeg;base64,")) || d.op.isEmpty()) throw new JSONException("Invalid draft");
        return d;
    }
    private void resume() {
        try {
            Draft saved=readDraft();
            form=saved;
            a.go(()->create(null));
        } catch (IOException|JSONException e) {
            confirm("草稿打不开","本机草稿可能损坏。原相册和已上传的猫窝不受影响。","删除草稿",()->{
                local.delete();a.root(1);
            });
        }
    }
    private boolean belongsTo(Draft draft){
        try {return local.getBaseFile().isFile() && readDraft().op.equals(draft.op);}
        catch (IOException|JSONException ex){return false;}
    }
    private void saveLocal(Draft d) {
        if(d.photo.isEmpty()){a.say("先拍一张猫窝照片，或从相册里选一张。");return;}
        Runnable save=()->{
            FileOutputStream out=null;
            try {
                out=local.startWrite();
                out.write(d.safeCopy().toString().getBytes(StandardCharsets.UTF_8));
                local.finishWrite(out);
                if(!belongsTo(d)) throw new IOException("Cannot confirm draft");
                a.say("已存到本机。下次到“制作”继续填写。");
                create(null);
            } catch(IOException e) {
                if(out!=null)local.failWrite(out);
                a.say("本机没存成功。请保留照片，检查可用空间。");
            }
        };
        if(local.getBaseFile().isFile()&&!belongsTo(d)) {
            confirm("替换本机草稿？","这台设备只能保留一份未上传的猫窝草稿。","替换",save);
        } else save.run();
    }
    void create(JSONObject requested) {
        create(requested,false);
    }
    private void create(JSONObject requested,boolean reopenLocation) {
        // Back-stack closures can outlive edits, an archive or an account change.
        JSONObject home=requested==null?null:a.home(requested.optString("number"));
        if(requested!=null && home==null){missing();return;}
        if(home!=null && (!home.optBoolean("mine")||home.optBoolean("archived"))) {
            a.say("这里只能修改自己还在使用的猫窝。");a.root(3);return;
        }
        if(home==null&&!prefs.getBoolean(GUIDE_SEEN,false)){
            guideFlow(()->create(null),"开始填写猫窝资料");return;
        }
        String id=value(home,"number");
        if(form==null || !form.number.equals(id) || (home!=null && home.optInt("revision")!=form.revision)) form=new Draft(home);
        Draft d=form;
        boolean fresh=id.isEmpty();
        LinearLayout p=a.page(fresh?"新建猫窝":"编辑猫窝",1,true);
        boolean saved=fresh&&belongsTo(d);
        if(saved) {
            LinearLayout bar=row(p,2);
            cell(bar,a.text("本机草稿 · 未上传",14,MUTED,true),3,0);
            cell(bar,pill("删除草稿",()->confirm("删除本机草稿？","原相册和服务器上的内容不受影响。","删除",()->{
                local.delete(); form=null; create(null);
            }),SAGE),2,8);
        } else if(fresh && local.getBaseFile().isFile()) {
            quiet(p,"继续填写本机草稿",()->{
                if(d.photo.isEmpty()&&d.title.isEmpty()&&d.area.isEmpty()&&d.cats.isEmpty()&&d.description.isEmpty()&&d.point==null&&d.directions.isEmpty())resume();
                else confirm("打开本机草稿？","当前尚未保存的修改会丢失。","继续",this::resume);
            });
        }
        quiet(p,"重看摆放指南和纸条",()->a.go(()->guideFlow(a::onBackPressed,"继续填写")));
        String cover=d.photo.isEmpty()?d.existing:d.photo;
        if(BuildConfig.DEMO && cover.isEmpty())quiet(p,"使用示例猫窝图",()->{d.photo="guide/shade.webp";create(home);});
        if(!cover.isEmpty())art(p,cover,"猫窝照片",218,true,15);
        primary(p,cover.isEmpty()?"拍照或从相册选":"更换照片",()->a.picture(data->{
            if(form==d && data!=null && !data.isEmpty()){d.photo=data;create(home);}
        }));
        sub(p,"拍清猫门和纸条，避开人脸、门牌和路标。");
        if(fresh) {
            quiet(p,saved?"更新本机草稿":"先存到本机",()->saveLocal(d));
            sub(p,"只存照片、名字、小区、猫咪档案和留言。同一台设备上的人可以打开。");
        }
        EditText title=field(p,"猫窝名字","例如，桂花树下的小屋",d.title,24,1,s->d.title=s);
        EditText area=field(p,"所在小区或校园","只写社区或学校名",d.area,36,1,s->d.area=s);
        field(p,"来过的猫咪 · 选填","一行一只，例如“小橘，白爪，傍晚常来”",d.cats,120,2,s->d.cats=s);
        LinearLayout site=panel(p,15); surface(site,SAGE,16);
        if(reopenLocation) site.post(()->{
            if(site.isAttachedToWindow()) ((android.widget.ScrollView)p.getParent()).scrollTo(0,Math.max(0,site.getTop()-a.dp(15)));
        });
        line(site,"具体位置  ·  仅创建人可见",16,INK,true,0);
        if(d.point!=null) {
            String pos=String.format(Locale.CHINA,"%.5f，%.5f",d.point.optDouble("lat"),d.point.optDouble("lng"));
            double err=d.point.optDouble("accuracy");
            String crs=d.point.optString("crs","WGS84");
            sub(site,"已选位置   "+pos+"\n"+(err>0 ? "定位精度约 "+Math.round(err)+" 米" : "手动选点")+"  ·  "+crs);
        } else sub(site,(BuildConfig.DEMO?"体验版不采集定位，可填写虚构的位置备注。":"在现场再定位。也可以跳过定位，只填位置备注。"));
        Button map=pill(d.point==null?"选择位置":"重新选点",()->a.mapPick(d.point,loc->{
            if(form==d && loc!=null){d.point=loc;create(home,true);}
        }),Color.WHITE);
        if(!BuildConfig.DEMO)a.add(site,map,10);
        if(d.point!=null) a.add(site,pill("移除定位",()->{d.point=null;create(home,true);},Color.WHITE),8);
        field(site,"位置备注","留个标志物，方便下次找",d.directions,100,2,s->d.directions=s);
        field(p,"给来照料的人留句话 · 选填","例如，雨后帮忙看看窝底有没有湿。",d.description,120,3,s->d.description=s);
        sub(p,(BuildConfig.DEMO?"体验资料只保存在手机上，请使用示例照片和虚构信息。":"上传后，同组伙伴能看到照片、名字、小区、猫咪档案和留言。请别在这些地方留下具体地址。"));
        Consumer<Boolean> submit=placed->{
            if(d.photo.isEmpty()&&d.existing.isEmpty()) {a.say("请先拍一张猫窝照片。");return;}
            if(d.title.trim().isEmpty()) {title.setError("给猫窝取个名字");title.requestFocus();return;}
            if(placed && d.area.trim().isEmpty()) {area.setError("填小区或校园名");area.requestFocus();return;}
            JSONObject body=json("op",d.op,"photo",d.photo,"title",d.title.trim(),"area",d.area.trim(),
                "cats",d.cats.trim(),"description",d.description.trim(),"directions",d.directions.trim(),
                "placed",placed,"point",d.point==null?JSONObject.NULL:d.point);
            if(!fresh) {
                try { body.put("number",id).put("revision",d.revision); }
                catch(JSONException e){throw new IllegalArgumentException(e);}
            }
            a.login(()->a.post("/api/homes",body,result->{
                String number=result.optString("number");
                if(fresh && belongsTo(d)) local.delete();
                if(form==d) form=null;
                if(placed && !d.placed) justCreated=number;
                a.saved(SaveReceipt.home(number,placed,d.placed),p);
            }));
        };
        primary(p,d.placed?"保存修改":(BuildConfig.DEMO?"已放好，保存到本机":"已放好，上传猫窝"),()->submit.accept(true));
        if(!d.placed)quiet(p,"还没放好，存为私人草稿",()->submit.accept(false));
        if(!a.member) sub(p,(BuildConfig.DEMO?"保存时用预填账号进入本机体验。":"上传时再登录。私人草稿会存到你的试拍账号。"));
    }

    private String label(String key) {
        for(int i=0;i<TYPES.length;i++)if(TYPES[i].equals(key))return LABELS[i];
        return "照料";
    }
    private LocalDate date(long millis){return Instant.ofEpochMilli(millis).atZone(ZONE).toLocalDate();}
    private String moment(long t){
        return Instant.ofEpochMilli(t).atZone(ZONE)
            .format(DateTimeFormatter.ofPattern(date(t).equals(LocalDate.now(ZONE))?"'今天' HH:mm":"M 月 d 日  HH:mm",Locale.CHINA));
    }
    private List<JSONObject> actions(String number) {
        List<JSONObject> list=new ArrayList<>();
        JSONArray all=rows("actions");
        for(int i=0;i<all.length();i++) {
            JSONObject r=all.optJSONObject(i);
            if(r!=null && (number==null?r.optBoolean("mine"):number.equals(r.optString("nest")))) list.add(r);
        }
        list.sort((x,y)->Long.compare(y.optLong("at"),x.optLong("at")));
        return list;
    }
    private void note(LinearLayout p,JSONObject r) {
        LinearLayout card=panel(p,11);
        String pic=value(r,"photo");
        LinearLayout band=row(card,0);
        if(!pic.isEmpty()) {
            ImageView im=new ImageView(a);im.setScaleType(ImageView.ScaleType.CENTER_CROP);
            im.setContentDescription("照料照片，点开查看");surface(im,SAGE,12);
            band.addView(im,new LinearLayout.LayoutParams(a.dp(78),a.dp(86)));
            a.load(im,pic); im.setOnClickListener(v->a.go(()->{
                LinearLayout body=a.page("照料照片",2,true);
                art(body,pic,"本次照料照片",348,true,0);paragraph(body,r.optString("note"));
            }));
        }
        LinearLayout copy=new LinearLayout(a);copy.setOrientation(LinearLayout.VERTICAL);
        cell(band,copy,1,pic.isEmpty()?0:12);
        line(copy,r.optString("by")+"  ·  "+label(r.optString("type")),16,INK,true,0);
        line(copy,moment(r.optLong("at")),13,MUTED,false,4);
        if(!r.optString("note").isEmpty()) line(copy,r.optString("note"),15,INK,false,7);
    }
    private boolean closed(JSONObject h){return h.optBoolean("archived") || !h.optBoolean("placed");}
    void detail(String number) {
        JSONObject h=a.home(number);
        if(h==null){missing();return;}
        boolean mine=h.optBoolean("mine"),archived=h.optBoolean("archived");
        LinearLayout p=a.page("爱心接力",2,true);
        String photo=value(h,"photo");
        if(!photo.isEmpty()) art(p,photo,"猫窝照片",196,false,0);
        String status=h.optBoolean("sample")?"示例猫窝":archived?"已停用":h.optBoolean("placed")?value(h,"area"):"私人草稿";
        line(p,status+"   ·   #"+number,14,MUTED,true,15);
        line(p,h.optString("title"),25,INK,true,6);
        if(!value(h,"description").isEmpty()) paragraph(p,h.optString("description"));
        if(!value(h,"cats").isEmpty()){
            LinearLayout cats=panel(p,12);surface(cats,HONEY,16);
            line(cats,"来过的猫咪",15,INK,true,0);paragraph(cats,h.optString("cats"));
        }
        if(!closed(h)){
            if(mine && number.equals(justCreated)){
                LinearLayout next=panel(p,14);surface(next,HONEY,16);
                line(next,"把黑猫贴片配给这只窝",17,INK,true,0);
                sub(next,(BuildConfig.DEMO?"可使用「接力」里的虚拟贴片核对编号。":"写好后再碰一次，核对猫窝编号。以后换水、添粮都不用重写。"));
                a.add(next,pill((BuildConfig.DEMO?"模拟配贴片":"给猫窝配贴片"),()->a.writeTag(number),GREEN),12);
            }
            List<JSONObject> list=actions(number);
            LinearLayout stats=panel(p,14);
            line(stats,"最近一次记录",15,MUTED,true,0);
            String water="还没有换水记录",feed="还没有添粮记录";
            for(int i=list.size()-1;i>=0;i--){
                JSONObject r=list.get(i);String kind=r.optString("type");
                if("water".equals(kind)) water=moment(r.optLong("at"))+" 换水";
                if("feed".equals(kind)) feed=moment(r.optLong("at"))+" 添粮";
            }
            line(stats,water,17,INK,true,6);line(stats,feed,17,INK,true,5);
            sub(stats,"以现场情况为准。没人记录，也可能已经有人来过。");
            primary(p,"我来接力",()->a.go(()->care(number)));
            pair(p,"照料日历",()->a.go(()->timeline(number)),"分享海报",()->a.share(number));
            if(mine){
                if(!number.equals(justCreated))quiet(p,(BuildConfig.DEMO?"模拟配贴片":"给猫窝配贴片"),()->a.writeTag(number));
                if(h.optJSONObject("point")!=null)quiet(p,"在地图上查看这只猫窝",()->a.viewHomePoint(number));
                else quiet(p,(BuildConfig.DEMO?"编辑位置备注":"补充位置 · 仅自己可见"),()->a.go(()->create(h,true)));
                quiet(p,"管理猫窝",()->a.go(()->manage(number)));
            }
            LinearLayout bar=row(p,20);cell(bar,a.text("照料记录   "+list.size(),18,INK,true),3,0);
            cell(bar,pill("刷新",()->a.refresh(()->detail(number)),SAGE),1,5);
            if(list.isEmpty())sub(p,"还没有记录。照料后，留句话给下一位来的人。");
            for(int i=0;i<Math.min(list.size(),5);i++)note(p,list.get(i));
            if(list.size()>5)quiet(p,"按月份看记录",()->a.go(()->timeline(number)));
        } else if(archived){
            sub(p,"这只猫窝已停用。旧贴片不再打开猫窝，也不能再新增照料记录。");
            quiet(p,"查看以前的记录",()->a.go(()->timeline(number)));
        } else if(mine) {
            primary(p,"继续填写",()->a.go(()->create(h)));
            sub(p,BuildConfig.DEMO?"保存为已放好后可模拟配贴片。":"放好猫窝并上传后才能配置 NFC。");
        }
    }
    private void missing(){
        LinearLayout p=a.page("猫窝资料",2,true);
        paragraph(p,"猫窝已停用，或当前账号没有查看权限。");
        quiet(p,"回到附近",()->a.root(0));
    }
    private void manage(String number) {
        JSONObject h=a.home(number);
        if(h==null||!h.optBoolean("mine")||closed(h)){missing();return;}
        LinearLayout p=a.page("管理猫窝",3,true);
        line(p,h.optString("title")+"   #"+number,20,INK,true,0);
        sub(p,"换了地方，记得更新照片、小区和具体位置。原有照料记录会保留。");
        primary(p,"编辑资料或迁址",()->a.go(()->create(h)));
        if(!BuildConfig.DEMO){
        LinearLayout tags=panel(p,16);
        art(tags,"guide/black-cat-nfc.png","猫窝 NFC 横牌",94,true,0);
        sub(tags,"普通贴片和旧料盘都可以在这里检查。写好后再碰一次核对。只有贴片遗失时才需要更换网址。");
        primary(tags,(BuildConfig.DEMO?"模拟配贴片":"给猫窝配贴片"),()->a.writeTag(number));
        quiet(tags,"只核对网址",()->a.checkTagUrl(number));
        quiet(tags,"复制猫窝网址",()->a.copyTagUrl(number));
        quiet(tags,"更换遗失的贴片",()->confirm("让旧贴片失效？","更换后旧贴片立即失效。即使新贴片暂时写入失败，也要用新地址重试。","确认更换",()->{
            a.post("/api/homes/"+number+"/replace-tag",json("revision",h.optInt("revision")),result->
                a.refresh(()->{manage(number);a.writeTag(number);}));
        }));
        }else quiet(p,"模拟配贴片",()->a.writeTag(number));
        Button remove=pill("停用猫窝",()->confirm("确定停用这只猫窝？","旧贴片会失效，伙伴不再能查看或新增记录。请先取下现场贴片。","确认停用",()->{
            a.post("/api/homes/"+number+"/archive",json("revision",h.optInt("revision")),result->{
                form=null;a.refresh(()->a.root(3));
            });
        }),0xfffae4da);
        remove.setTextColor(RED);a.add(p,remove,24);
    }

    private static final class Care {
        final String number;
        int kind;
        String note="", photo="", by="", op=uid(),last="";
        Care(String id){number=id;}
    }
    void care(String number) {
        JSONObject home=a.home(number);
        if(home==null || closed(home)){missing();return;}
        if(pending==null || !number.equals(pending.number)){
            pending=new Care(number);
            pending.by="热心邻居"; // A login name may identify the account owner.
        }
        Care c=pending;
        LinearLayout p=a.page("我来接力",2,true);
        line(p,home.optString("title")+"  ·  #"+number,18,INK,true,0);
        sub(p,"选一件刚刚做过的事。只碰贴片不会自动打卡。");
        Button[] buttons=new Button[TYPES.length];
        EditText noteField=new EditText(a);
        Consumer<Integer> choose=idx->{
            c.kind=idx;
            for(int n=0;n<buttons.length;n++) {
                boolean on=n==idx;
                surface(buttons[n],on?GREEN:SAGE,18);
                buttons[n].setTextColor(on?Color.WHITE:INK);
                buttons[n].setSelected(on);
            }
            noteField.setHint(NOTES[idx]);
        };
        for(int i=0;i<TYPES.length;i+=2) {
            LinearLayout r=row(p,9);
            for(int j=0;j<2;j++){
                int k=i+j;
                buttons[k]=pill(LABELS[k],()->choose.accept(k),SAGE);
                cell(r,buttons[k],1,j*9);
            }
        }
        line(p,"给下一位留句话",15,INK,true,17);
        noteField.setContentDescription("照料留言");noteField.setText(c.note);
        noteField.setHintTextColor(MUTED);noteField.setTextColor(INK);noteField.setTextSize(16);
        noteField.setGravity(Gravity.START|Gravity.TOP);noteField.setMinLines(2);
        noteField.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
        noteField.setPadding(a.dp(12),a.dp(10),a.dp(12),a.dp(10));surface(noteField,Color.WHITE,12);
        noteField.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable s){c.note=s.toString();}
        });
        a.add(p,noteField,7);choose.accept(c.kind);
        sub(p,(BuildConfig.DEMO?"不填时使用默认留言。照片和留言只保存在本机。":"不填时会使用上面的默认留言。照片和留言对试拍组可见，请避开人脸和住址。"));
        if(!c.photo.isEmpty())art(p,c.photo,"即将提交的照片",188,true,9);
        Runnable photo=()->a.picture(data->{if(pending==c&&data!=null&&!data.isEmpty()){c.photo=data;care(number);}});
        if(c.photo.isEmpty())quiet(p,"添加照片",photo);
        else pair(p,"重新选择",photo,"移除照片",()->{c.photo="";care(number);});
        field(p,"显示昵称","热心邻居",c.by,12,1,s->c.by=s);
        primary(p,"保存接力记录",()->{
            String name=c.by.trim().isEmpty()?"热心邻居":c.by.trim();
            String text=c.note.trim().isEmpty()?NOTES[c.kind]:c.note.trim();
            String signature=json("type",TYPES[c.kind],"by",name,"note",text,"photo",c.photo).toString();
            if(!signature.equals(c.last)){c.op=uid();c.last=signature;}
            JSONObject body=json("nest",number,"type",TYPES[c.kind],"by",name,"op",c.op,"note",text,"photo",c.photo);
            a.login(()->a.post("/api/action",body,result->{
                if(pending==c)pending=null;
                a.saved(SaveReceipt.care(number,result.optBoolean("duplicate"),result.optInt("points")),p);
            }));
        });
        sub(p,"同一人给同一只窝做同一件事，十分钟内只计一次分。");
    }

    void timeline(String number) {
        if(a.home(number)==null){missing();return;}
        calendar(number,YearMonth.now(ZONE),null,0);
    }
    private void calendar(String number,YearMonth month,LocalDate chosen,int offset) {
        JSONObject home=a.home(number);
        if(home==null){missing();return;}
        LinearLayout p=a.page("照料日历",2,true);
        line(p,home.optString("title")+"   #"+number,17,INK,true,0);
        List<JSONObject> records=actions(number);
        Map<LocalDate,Integer> counts=new HashMap<>();
        for(JSONObject r:records) {
            LocalDate key=date(r.optLong("at"));
            counts.put(key,counts.getOrDefault(key,0)+1);
        }
        LinearLayout card=panel(p,14);
        LinearLayout bar=row(card,0);
        Button prev=pill("‹",()->calendar(number,month.minusMonths(1),null,0),SAGE);
        prev.setContentDescription("上个月");
        Button next=pill("›",()->calendar(number,month.plusMonths(1),null,0),SAGE);
        next.setEnabled(month.isBefore(YearMonth.now(ZONE)));next.setContentDescription("下个月");
        TextView label=a.text(month.getYear()+" 年 "+month.getMonthValue()+" 月",17,INK,true);
        label.setGravity(Gravity.CENTER); cell(bar,prev,1,0);cell(bar,label,4,0);cell(bar,next,1,0);
        LinearLayout week=row(card,10);
        for(String wd:new String[]{"一","二","三","四","五","六","日"}){
            TextView t=a.text(wd,13,MUTED,false);t.setGravity(Gravity.CENTER);cell(week,t,1,0);
        }
        int first=month.atDay(1).getDayOfWeek().getValue()-1;
        LocalDate today=LocalDate.now(ZONE);
        for(int start=0;start<first+month.lengthOfMonth();start+=7) {
            LinearLayout days=row(card,6);
            for(int j=0;j<7;j++) {
                int n=start+j+1-first;
                if(n<1||n>month.lengthOfMonth()){cell(days,new View(a),1,0);continue;}
                LocalDate d=month.atDay(n);
                boolean active=d.equals(chosen),has=counts.containsKey(d);
                TextView t=a.text(String.valueOf(n),14,active?Color.WHITE:has?INK:MUTED,active||has||today.equals(d));
                t.setGravity(Gravity.CENTER);t.setMinHeight(a.dp(38));
                surface(t,active?GREEN:has?HONEY:today.equals(d)?SAGE:Color.TRANSPARENT,18);
                t.setContentDescription(d+"，"+counts.getOrDefault(d,0)+" 条记录");
                if(!d.isAfter(today))t.setOnClickListener(v->calendar(number,month,active?null:d,0));
                cell(days,t,1,0);
            }
        }
        sub(card,"黄色日期有照料记录。点日期查看，再点一次取消筛选。");
        List<JSONObject> visible=new ArrayList<>();
        for(JSONObject r:records) {
            LocalDate d=date(r.optLong("at"));
            if(chosen==null?month.equals(YearMonth.from(d)):chosen.equals(d))visible.add(r);
        }
        head(p,(chosen==null?"本月":chosen.getMonthValue()+" 月 "+chosen.getDayOfMonth()+" 日")+"  ·  "+visible.size()+" 条");
        if(visible.isEmpty())sub(p,"这段时间还没有照料记录。");
        for(int i=offset;i<Math.min(offset+12,visible.size());i++)note(p,visible.get(i));
        if(offset>0)quiet(p,"较新的记录",()->calendar(number,month,chosen,offset-12));
        if(visible.size()>offset+12)quiet(p,"更早的记录",()->calendar(number,month,chosen,offset+12));
        if(!closed(home)) primary(p,"我来接力",()->a.go(()->care(number)));
    }

    private void homeRow(LinearLayout p,JSONObject h) {
        String number=h.optString("number");
        boolean draft=!h.optBoolean("placed")&&!h.optBoolean("archived");
        LinearLayout c=panel(p,10);
        LinearLayout r=row(c,0);
        ImageView im=new ImageView(a);surface(im,SAGE,13);im.setScaleType(ImageView.ScaleType.CENTER_CROP);
        r.addView(im,new LinearLayout.LayoutParams(a.dp(66),a.dp(66)));
        a.load(im,h.optString("photo"));
        LinearLayout label=new LinearLayout(a);label.setOrientation(LinearLayout.VERTICAL);cell(r,label,1,12);
        line(label,h.optString("title"),16,INK,true,0);
        String desc=h.optBoolean("archived")?"已停用":draft?"私人草稿，继续填写":value(h,"area");
        line(label,desc+"   #"+number,13,MUTED,false,4);
        r.addView(a.text("›",22,MUTED,false));
        c.setOnClickListener(v->{if(draft)a.go(()->create(h));else a.homeDetail(number);});
    }
    void mine() {
        LinearLayout p=a.page("我的猫窝",3,false);
        if(!a.member) {
            art(p,"guide/move.webp","志愿者把猫窝搬到绿篱旁，场景插画",190,false,0);
            line(p,"我做的猫窝，我照料过的猫",21,INK,true,16);
            sub(p,(BuildConfig.DEMO?"点下方按钮即可使用预填账号。数据仅保存在这台手机。":"登录后，可以在不同设备查看同一份记录。还没拿到试拍邀请，也能先制作猫窝、保存本机草稿。"));
            primary(p,(BuildConfig.DEMO?"进入体验":"登录试拍账号"),()->a.login(()->a.refresh(this::mine)));
            quiet(p,"去制作猫窝",()->a.root(1));
            if(local.getBaseFile().isFile())quiet(p,"继续填写本机草稿",this::resume);
            return;
        }
        List<JSONObject> own=actions(null);
        int retained=a.state==null?0:a.state.optInt("archivedPoints"),points=retained;
        Set<String> touched=new HashSet<>(),skills=new HashSet<>();
        for(JSONObject rec:own){
            points+=rec.optInt("points");touched.add(rec.optString("nest"));skills.add(rec.optString("type"));
        }
        String username=value(a.state,"username");
        LinearLayout c=panel(p,0);surface(c,HONEY,20);
        line(c,username.isEmpty()?"试拍成员":username,16,INK,true,0);
        line(c,points+"  积分",32,INK,true,7);
        line(c,"照料过 "+touched.size()+" 处猫窝，留下 "+own.size()+" 条记录",15,INK,false,4);
        line(c,"积分仅用于试拍，不能兑换商品。",13,MUTED,false,8);
        a.add(c,pill("查看积分明细",()->a.go(this::ledger),Color.WHITE),10);
        if(!own.isEmpty()) {
            head(p,"我的徽章");
            StringBuilder badges=new StringBuilder();
            if(skills.contains("water"))badges.append("清水一碗   ");
            if(skills.contains("clean"))badges.append("打扫小屋   ");
            if(skills.contains("rain"))badges.append("雨后回访   ");
            if(skills.contains("repair")||skills.contains("hinge"))badges.append("猫门管家   ");
            if(own.size()>=5)badges.append("常来看看   ");
            if(touched.size()>=3)badges.append("街坊邻居");
            line(p,badges.length()==0?"第一次接力":badges.toString().trim(),15,GREEN,true,8);
        }
        head(p,"我创建的猫窝");
        if(local.getBaseFile().isFile())quiet(p,"继续填写本机草稿",this::resume);
        JSONArray homes=rows("homes");
        int total=0;
        for(int i=0;i<homes.length();i++){
            JSONObject h=homes.optJSONObject(i);
            if(h!=null&&h.optBoolean("mine")){total++;homeRow(p,h);}
        }
        if(total==0) sub(p,"准备好猫窝后，拍一张照片就能开始。");
        primary(p,"新建猫窝",()->a.go(()->create(null)));
        if(!touched.isEmpty()) {
            head(p,"我照料过的猫窝");
            Set<String> shown=new HashSet<>();
            for(JSONObject rec:own){
                String number=rec.optString("nest");JSONObject h=a.home(number);
                if(h!=null && shown.add(number))homeRow(p,h);
            }
        }
        quiet(p,"刷新记录",()->a.refresh(this::mine));
        quiet(p,"退出登录",()->confirm("退出登录？",(BuildConfig.DEMO?"退出后本机的体验记录仍会保留。":"服务器上的记录会保留。本机草稿仍可在这台设备打开。"),"退出",a::logout));
    }
    private void ledger(){
        LinearLayout p=a.page("积分明细",3,true);
        List<JSONObject> list=actions(null);
        int retained=a.state==null?0:a.state.optInt("archivedPoints");
        sub(p,"同一人、同一只窝、同一类照料，十分钟内只计一次。");
        if(retained>0)line(p,"其他已停用的猫窝   +"+retained,15,INK,true,14);
        if(list.isEmpty()&&retained==0)sub(p,"还没有积分记录。");
        for(JSONObject r:list){
            JSONObject h=a.home(r.optString("nest"));
            LinearLayout c=panel(p,9);LinearLayout b=row(c,0);
            cell(b,a.text(label(r.optString("type"))+"  ·  "+(h==null?"猫窝":h.optString("title")),15,INK,true),1,0);
            b.addView(a.text("+"+r.optInt("points"),17,GREEN,true));
            sub(c,moment(r.optLong("at"))+(r.optInt("points")==0?"   本次未重复计分":""));
        }
    }
}
