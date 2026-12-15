package cn.catrelay.pilot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.ExifInterface;
import android.net.Uri;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.MifareClassic;
import android.nfc.tech.Ndef;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Only the foreground activity can arm NFC. Never stores a URL or tag ID on disk. */
final class Hardware {
    private final MainActivity a;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private boolean destroyed, sharing;
    private static final int CAMERA = 630, ALBUM = 631;
    private Consumer<String> deliver;
    private File capture;

    Hardware(MainActivity activity) { a = activity; }
    private boolean alive() { return !destroyed && !a.isFinishing() && !a.isDestroyed(); }

    void picture(Consumer<String> callback) {
        if (deliver != null) { a.say("正在准备照片，请稍等。"); return; }
        new AlertDialog.Builder(a).setTitle("添加照片")
                .setItems(new String[]{"拍一张", "从相册选"}, (d,i) -> pick(i == 0, callback))
                .setNegativeButton("取消", null).show();
    }

    private void pick(boolean camera, Consumer<String> callback) {
        deliver = callback;
        try {
            if (camera) {
                capture = ShareProvider.create(a, true);
                Uri uri = ShareProvider.uri(capture);
                Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                intent.putExtra(MediaStore.EXTRA_OUTPUT, uri);
                intent.setClipData(ClipData.newRawUri("photo", uri));
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                a.startActivityForResult(intent, CAMERA);
            } else {
                a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), ALBUM);
            }
        } catch (IOException | RuntimeException e) {
            if (capture != null) capture.delete();
            capture = null;
            deliver = null;
            a.say(camera ? "相机没有打开，可以从相册选一张。" : "没有可用的图片选择器。");
        }
    }

    boolean result(int requestCode, int resultCode, Intent data) {
        if (requestCode != CAMERA && requestCode != ALBUM) return false;
        final File cameraFile = capture;
        capture = null;
        if (cameraFile != null) a.revokeUriPermission(ShareProvider.uri(cameraFile),
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if (resultCode != Activity.RESULT_OK || deliver == null) {
            if (cameraFile != null) cameraFile.delete();
            deliver = null;
            return true;
        }
        final Uri picked = requestCode == ALBUM && data != null ? data.getData() : null;
        a.say("正在准备照片…");
        io.execute(() -> {
            File local = cameraFile;
            try {
                if (requestCode == ALBUM) {
                    if (picked == null || !"content".equals(picked.getScheme())
                            || (a.getPackageName()+".files").equals(picked.getAuthority()))
                        throw new IOException("Not a document");
                    local = File.createTempFile("album-", ".tmp", a.getCacheDir());
                    try (InputStream in = a.getContentResolver().openInputStream(picked);
                         FileOutputStream out = new FileOutputStream(local)) {
                        if (in == null) throw new IOException("No stream");
                        int n, count = 0;
                        byte[] buffer = new byte[16384];
                        while ((n = in.read(buffer)) != -1) {
                            count += n;
                            if (count > 48000000) throw new IOException("Image exceeds size limit");
                            out.write(buffer, 0, n);
                        }
                    }
                }
                if (local == null || local.length() <= 0 || local.length() > 48000000)
                    throw new IOException("No photo");
                String image = jpeg(local);
                main.post(() -> {
                    Consumer<String> callback = deliver;
                    deliver = null;
                    if (alive() && callback != null) callback.accept(image);
                });
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                main.post(() -> {
                    deliver = null;
                    if (alive()) a.say("照片打不开或太大了。换一张普通照片试试。");
                });
            } finally {
                if (local != null) local.delete();
            }
        });
        return true;
    }

    /* Android 9+ honours embedded orientation. Use a new JPEG stream so GPS and
       other original EXIF data never accompany either a draft or an upload. */
    private static String jpeg(File input) throws IOException {
        Bitmap image;
        if (Build.VERSION.SDK_INT >= 28) image = Modern.decode(input);
        else image = legacyDecode(input);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            for (int quality : new int[] {85, 71, 55, 40}) {
                out.reset();
                if (image.compress(Bitmap.CompressFormat.JPEG, quality, out) && out.size() < 820000)
                    return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
            }
            throw new IOException("JPEG is too large");
        } finally { image.recycle(); }
    }

    // The caller above selects legacyDecode on Android 8.x.
    @android.annotation.TargetApi(28)
    private static class Modern {
        static Bitmap decode(File file) throws IOException {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file), (decoder, info, source) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                float factor = Math.min(1f, 1000f / Math.max(w, h));
                decoder.setTargetSize(Math.max(1, Math.round(w*factor)), Math.max(1, Math.round(h*factor)));
            });
        }
    }

    private static Bitmap legacyDecode(File file) throws IOException {
        String name = file.getAbsolutePath();
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(name, options);
        int edge = Math.max(options.outWidth, options.outHeight);
        if (options.outWidth < 1 || options.outHeight < 1 || edge > 65535) throw new IOException("Bad dimensions");
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (edge / options.inSampleSize > 2000) options.inSampleSize *= 2;
        int orientation;
        try {
            orientation = new ExifInterface(name).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
        } catch (IOException e) {
            // Some image formats decoded by BitmapFactory do not support EXIF.
            orientation = 1;
        }
        Bitmap raw = BitmapFactory.decodeFile(name, options);
        if (raw == null) throw new IOException("Cannot decode");
        Matrix transform = new Matrix();
        switch (orientation) {
            case 2: transform.setScale(-1,1); break;
            case 3: transform.setRotate(180); break;
            case 4: transform.setScale(1,-1); break;
            case 5: transform.setRotate(90); transform.postScale(-1,1); break;
            case 6: transform.setRotate(90); break;
            case 7: transform.setRotate(-90); transform.postScale(-1,1); break;
            case 8: transform.setRotate(-90); break;
            default: break;
        }
        float factor = Math.min(1f, 1000f / Math.max(raw.getWidth(), raw.getHeight()));
        transform.postScale(factor, factor);
        Bitmap result = Bitmap.createBitmap(raw,0,0,raw.getWidth(),raw.getHeight(),transform,true);
        if (result != raw) raw.recycle();
        return result;
    }

    void share(JSONObject home, JSONObject state) {
        if (sharing || home == null || state == null || !home.optBoolean("placed") || home.optBoolean("archived")) {
            a.say("请先选一个正在使用的猫窝。");
            return;
        }
        // The renderer only receives counts. No user text, GPS, photos or tag URLs.
        Count count = new Count();
        JSONArray actions = state.optJSONArray("actions");
        String number = home.optString("number");
        if (actions != null && !number.isEmpty()) {
            for (int i=0; i<actions.length(); i++) {
                JSONObject row = actions.optJSONObject(i);
                if (row != null && number.equals(row.optString("nest")))
                    count.add(row.optString("type"), row.optLong("at"));
            }
        }
        sharing = true;
        io.execute(() -> {
            try {
                File poster = makePoster(count);
                main.post(() -> {
                    sharing = false;
                    if (!alive()) return;
                    Uri uri = ShareProvider.uri(poster);
                    Intent send = new Intent(Intent.ACTION_SEND).setType("image/png");
                    send.setClipData(ClipData.newRawUri("poster", uri));
                    send.putExtra(Intent.EXTRA_STREAM, uri);
                    send.putExtra(Intent.EXTRA_TEXT,"用一个干净的泡沫箱，给楼下的猫做个家。看看怎么做 " + a.origin + "/create");
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try { a.startActivity(Intent.createChooser(send, "分享猫窝故事")); }
                    catch (RuntimeException e) { a.say("没有找到可用的分享应用。"); }
                });
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                main.post(() -> {
                    sharing = false;
                    if (alive()) a.say("暂时无法生成海报，请稍后再试。");
                });
            }
        });
    }

    private static final class Count {
        final HashSet<String> days = new HashSet<>();
        final SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
        int total, water, care;
        Count() { date.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai")); }
        void add(String type, long at) {
            if (at <= 0) return;
            total++;
            days.add(date.format(new Date(at)));
            if ("water".equals(type)) water++;
            if ("repair".equals(type) || "hinge".equals(type)
                || "rain".equals(type) || "bedding".equals(type) || "clean".equals(type)) care++;
        }
    }

    private static final int INK=0xff103a2e, GOLD=0xffffcc44, PAPER=0xfffff9eb;
    private static void line(Canvas c,Paint pen,String text,int x,int y,int size,int color,boolean bold) {
        pen.setColor(color);
        pen.setTextSize(size);
        pen.setTypeface(bold?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
        pen.setFakeBoldText(bold);
        c.drawText(text,x,y,pen);
    }

    private File makePoster(Count count) throws IOException {
        Bitmap page=Bitmap.createBitmap(1080,1536,Bitmap.Config.ARGB_8888);
        try {
            Canvas c=new Canvas(page);
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            c.drawColor(PAPER);
            line(c,p,"楼下猫屋",62,94,54,INK,true);
            line(c,p,"· 爱心接力",299,90,36,INK,false);
            p.setColor(GOLD);
            c.drawRoundRect(782,43,1018,109,33,33,p);
            line(c,p,"公益试拍",828,89,35,INK,true);
            try (InputStream src=a.getAssets().open("guide/shade.webp")) {
                Bitmap drawing=BitmapFactory.decodeStream(src);
                if (drawing==null) throw new IOException("No artwork");
                int height=Math.min(drawing.getHeight(),Math.round(drawing.getWidth()*0.71f));
                int y=(drawing.getHeight()-height)/2;
                c.drawBitmap(drawing,new Rect(0,y,drawing.getWidth(),y+height),new RectF(0,145,1080,912),null);
                drawing.recycle();
            }
            p.setColor(0xed103a2e);
            c.drawRoundRect(844,827,1024,884,29,29,p);
            line(c,p,"场景示意",876,867,29,PAPER,false);
            line(c,p,count.total==0?"猫窝放好了，等它来住。":"楼下多了一个猫窝。",60,1030,77,INK,true);
            line(c,p,count.total==0?"下次路过，看看有没有猫来过。":
                    "这个猫窝有 "+count.days.size()+" 天留下了照料记录。",62,1104,42,INK,false);
            p.setColor(0xfff4edda);
            c.drawRoundRect(58,1150,1022,1340,38,38,p);
            String[] titles={"照料记录","换水","打扫和维护"};
            int[] values={count.total,count.water,count.care};
            for(int i=0;i<3;i++) {
                int x=104+313*i;
                line(c,p,values[i]+" 次",x,1241,58,INK,true);
                line(c,p,titles[i],x,1301,34,INK,false);
            }
            p.setColor(INK);
            c.drawRoundRect(58,1383,1022,1487,52,52,p);
            line(c,p,"找一个干净的泡沫箱，一起做猫窝。",166,1450,44,GOLD,true);
            File file=ShareProvider.create(a,false);
            try (FileOutputStream out=new FileOutputStream(file)) {
                if (!page.compress(Bitmap.CompressFormat.PNG,100,out)) throw new IOException("Write failed");
            }
            return file;
        } finally { page.recycle(); }
    }

    private NfcAdapter reader;
    private Session active;
    private volatile boolean resumed=true;
    boolean foreground(){return resumed && alive();}

    void scan(Consumer<String> open) {
        if(!available())return;
        active=new Session(null,null,null,open);
        active.listen(Step.VISIT);
    }
    void verifyAddress(String number,String url){
        if(!validAddress(number,url)){a.say("没有取得这个猫窝的网址。");return;}
        if(!available())return;
        active=new Session(null,number,uri(url),null);
        active.listen(Step.COMPARE);
    }
    void inspect(SpoolProof proof,String number,String url){
        if((number!=null||url!=null)&&!validAddress(number,url)){a.say("请重新选择猫窝。");return;}
        if(!available())return;
        active=new Session(proof,number,url==null?null:uri(url),null);
        active.listen(Step.INSPECT);
    }
    private boolean validAddress(String number,String url){
        return number!=null && number.matches("[0-9]{1,12}") && RelayTagPolicy.slug(a.origin,url)!=null;
    }
    private static NdefMessage uri(String url){return new NdefMessage(NdefRecord.createUri(url));}
    private static NdefMessage empty(){
        return new NdefMessage(new NdefRecord(NdefRecord.TNF_EMPTY,null,null,null));
    }
    private String readSlug(NdefMessage msg) {
        if(msg==null||msg.getRecords().length!=1)return null;
        NdefRecord record=msg.getRecords()[0];
        if(record.getTnf()!=NdefRecord.TNF_WELL_KNOWN ||
                !Arrays.equals(record.getType(),NdefRecord.RTD_URI) || record.getId().length!=0)return null;
        Uri url=record.toUri();
        return url==null?null:RelayTagPolicy.slug(a.origin,url.toString());
    }
    private static boolean singlePlainText(NdefMessage msg){
        if(msg==null || msg.getRecords().length!=1)return false;
        NdefRecord record=msg.getRecords()[0];
        return record.getTnf()==NdefRecord.TNF_WELL_KNOWN && record.getId().length==0
            && Arrays.equals(record.getType(),NdefRecord.RTD_TEXT) && RelayTagPolicy.spoolLabel(record.getPayload());
    }
    static int bytesFor(String url){return uri(url).toByteArray().length;}
    void change(SpoolProof proof,SpoolProof.Snapshot approved,SpoolProof.Change change,String number,String url){
        change(proof,approved,change,number,url,null);
    }
    void change(SpoolProof proof,SpoolProof.Snapshot approved,SpoolProof.Change change,String number,String url,PrepareFlow flow){
        boolean preparing=approved!=null && (approved.stage==SpoolProof.Stage.REUSABLE || approved.stage==SpoolProof.Stage.ORIGINAL);
        if(preparing && flow==null){a.say("请先确认旧贴片和猫窝。");return;}
        if(flow!=null && (!flow.matches(number,url) || flow.stage()!=(preparing?PrepareFlow.Stage.PREPARE:PrepareFlow.Stage.WRITE))){
            a.say("核对信息已失效，请重新检查。");return;
        }
        boolean owner=validAddress(number,url);
        if((change!=SpoolProof.Change.CLEAR || (approved!=null && approved.slug!=null)) && !owner){
            a.say("请重新选择自己的猫窝。");return;
        }
        if(!available())return;
        boolean init=change==SpoolProof.Change.INITIALIZE;
        boolean erase=change==SpoolProof.Change.ERASE;
        NdefMessage payload=null;
        if(!init && !erase){
            payload=change==SpoolProof.Change.WRITE?uri(url):empty();
        }
        String slug=owner?RelayTagPolicy.slug(a.origin,url):null;
        if(!proof.consume(approved,change,slug,init?bytesFor(url):payload!=null?payload.toByteArray().length:bytesFor(url))){
            proof.report(proof.retryStage(),"贴片或猫窝信息有变化。请再碰一下检查。");return;
        }
        proof.pinAttempt(number);
        proof.report(SpoolProof.Stage.RECHECK,"还没有核对结果。中途离开时，请先读卡再决定下一步。");
        active=new Session(proof,number,payload,null);
        active.linkBytes=owner?bytesFor(url):0;
        active.flow=flow;
        active.approved=approved;
        active.change=change;
        active.receipt=init?TagReadback.blankFormat():erase?TagReadback.blankErase():new TagReadback(change,payload.toByteArray());

        active.listen(Step.CHANGE);
    }
    void cancelScan(){if(active!=null)active.stop();}
    private boolean available(){
        if(!foreground())return false;
        cancelScan();
        try{
            reader=NfcAdapter.getDefaultAdapter(a);
            if(reader!=null&&reader.isEnabled())return true;
        }catch(UnsupportedOperationException|SecurityException e){reader=null;}
        AlertDialog.Builder info=new AlertDialog.Builder(a).setTitle("碰一碰").setNegativeButton("知道了",null);
        if(reader==null) info.setMessage("这台手机无法使用 NFC。可以在「接力」里输入猫窝编号。");
        else info.setMessage("请先在手机设置里打开 NFC。").setPositiveButton("打开设置",(d,i)->{
            try{a.startActivity(new Intent(Settings.ACTION_NFC_SETTINGS));}
            catch(android.content.ActivityNotFoundException|SecurityException e){a.say("请在系统设置里开启 NFC。");}
        });
        info.show();
        return false;
    }
    void pause(){resumed=false;cancelScan();}
    void resume(){resumed=true;}
    void destroy(){
        destroyed=true;pause();deliver=null;
        main.removeCallbacksAndMessages(null);
        io.shutdownNow();
    }
    private enum Step { VISIT, COMPARE, INSPECT, CHANGE, VERIFY }

    /** Each explicit tap has one purpose. No reader event can initiate a second write. */
    private final class Session {
        final SpoolProof proof;
        final String number;
        final NdefMessage target;
        final Consumer<String> open;
        final Runnable timeout=()->fail("没等到贴片。请先把贴片拿开，再点一次读取。");
        SpoolProof.Snapshot approved;
        SpoolProof.Change change;
        TagReadback receipt;
        PrepareFlow flow;
        NfcPanel panel;
        volatile boolean stopped;
        boolean scanning,busy;
        int generation,linkBytes;
        Session(SpoolProof proof,String number,NdefMessage target,Consumer<String> open){
            this.proof=proof;this.number=number;this.target=target;this.open=open;
        }
        void stop(){
            if(stopped)return;
            stopped=true;generation++;
            if(receipt!=null)receipt.close();
            main.removeCallbacks(timeout);
            if(panel!=null)panel.dismiss();
            if(scanning)try{reader.disableReaderMode(a);}
            catch(IllegalStateException|SecurityException e){/* Already paused by Android. */}
            if(active==this)active=null;
        }
        void result(SpoolProof.Stage state,String message,SpoolProof.Snapshot facts){
            if(stopped)return;
            boolean verified=receipt!=null && receipt.verified();
            stop();
            if(foreground()){
                if(verified && (state==SpoolProof.Stage.WRITTEN||state==SpoolProof.Stage.READY))proof.verifiedOperation(change);
                proof.report(state,message,facts);
            }
        }
        void fail(String reason){
            if(stopped)return;
            if(proof!=null){result(proof.retryStage(),reason,null);return;}
            notice("这次还没读好",reason,false);
        }
        void notice(String title,String body,boolean offerSetup){
            if(stopped||!foreground())return;
            // Keep ownership of the dialog until it is dismissed or the activity pauses.
            if(panel!=null)panel.dismiss();
            main.removeCallbacks(timeout);
            if(scanning){
                try{reader.disableReaderMode(a);}catch(IllegalStateException|SecurityException e){/* Activity left. */}
                scanning=false;
            }
            panel=new NfcPanel(a,"楼下猫屋   /   NFC",title,body,"给猫窝配贴片",
                    offerSetup?()->{stop();a.go(a::spoolGuide);}:null,this::stop,false);
            panel.show();
        }
        String verb(){
            if(change==SpoolProof.Change.INITIALIZE)return "初始化贴片";
            if(change==SpoolProof.Change.ERASE)return approved.raw.hasMaterial?"清除旧耗材并准备贴片":"继续准备贴片";
            if(change==SpoolProof.Change.CLEAR)return "清空贴片";
            return "写入猫窝网址";
        }
        void listen(Step step){
            if(stopped||!foreground())return;
            if(step==Step.VERIFY&&(receipt==null||!receipt.armReadOnly()))return;
            main.removeCallbacks(timeout);
            final int turn=++generation;
            busy=false;
            String eyebrow,title,help;
            switch(step){
                case VISIT:
                    eyebrow="查看猫窝";title="靠近黑猫标牌";
                    help="把手机背面贴近标牌。只查看猫窝，不会自动打卡。";break;
                case INSPECT:
                    eyebrow="检查贴片";title="把贴片靠近手机";
                    help="一次只拿一张。贴近手机背面的 NFC 感应区，这一步只读。";break;
                case COMPARE:
                    eyebrow="核对网址";title="轻碰 "+number+" 号的贴片";
                    help="只比对网址，不会改动贴片。";break;
                case CHANGE:
                    eyebrow=verb();title="再碰刚才那一张";
                    help=change==SpoolProof.Change.WRITE?"将写入 "+number+" 号猫窝的网址。贴稳以后，请等我提示再拿开。"
                        :"请只靠近刚确认过的那张贴片。贴稳以后，等提示再拿开。";break;
                default:
                    eyebrow="核对结果";title="再碰一下";
                    help=change==SpoolProof.Change.WRITE?"核对刚才写入的网址。":"检查是否已变成可用的空白贴片。";break;
            }
            if(panel!=null)panel.dismiss();
            panel=new NfcPanel(a,eyebrow,title,help,null,null,this::stop,true);
            panel.show();
            try{
                int flags=NfcAdapter.FLAG_READER_NFC_A|NfcAdapter.FLAG_READER_NFC_B
                        |NfcAdapter.FLAG_READER_NFC_F|NfcAdapter.FLAG_READER_NFC_V;
                android.os.Bundle settings=new android.os.Bundle();
                settings.putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY,250);
                reader.enableReaderMode(a,tag->main.post(()->{
                    if(stopped||turn!=generation||busy||!foreground())return;
                    busy=true;
                    main.removeCallbacks(timeout);
                    panel.busy(step==Step.CHANGE?"正在"+verb():"正在读取",step==Step.CHANGE);
                    io.execute(()->exchange(tag,step));
                }),flags,settings);
                scanning=true;
                main.postDelayed(timeout,45000);
            }catch(IllegalStateException|SecurityException|UnsupportedOperationException e){
                fail("没有打开读卡功能。请检查 NFC 开关后再试。");
            }
        }
        private void persistAttempt()throws IOException{
            PairCheckpoint cp=proof.checkpoint();
            if(stopped||!foreground()||cp==null||!number.equals(cp.number)
                    ||!a.commitPairAttempt(number,cp.encode()))
                throw new IOException("无法保存本次进度");
        }
        private boolean startChange()throws IOException{
            if(stopped||!foreground()||!receipt.start())return false;
            proof.recordAttempt(number,change);
            persistAttempt();
            return !stopped && foreground();
        }
        private void changed(Tag tag){
            if(stopped||!foreground())return;
            if(flow!=null){
                if(change==SpoolProof.Change.WRITE)flow.wrote(true);
                else flow.prepared(true);
            }
            if(panel!=null)panel.dismiss();
            final int turn=++generation;
            String note=change==SpoolProof.Change.ERASE?
                "已读回贴片格式。拿开后再碰，确认手机能写入。还没写猫窝网址。":
                change==SpoolProof.Change.INITIALIZE?
                "请先拿开，再碰一次检查是否为空。还没写猫窝网址。":
                "刚才读回的内容一致。请移开再碰同一张，核对是否保存。";
            boolean automatic=false;
            try{
                automatic=reader.ignore(tag,300,()->{
                    if(!stopped && generation==turn && foreground())listen(Step.VERIFY);
                },main);
            }catch(IllegalStateException|SecurityException|UnsupportedOperationException unavailable){
                // Android did not accept the removal listener. Require an explicit re-scan.
            }
            if(stopped||generation!=turn)return;
            Runnable manual=()->{if(!stopped && generation==turn)listen(Step.VERIFY);};
            panel=new NfcPanel(a,"核对结果","请拿开贴片",note,
                    "已拿开，开始核对",automatic?null:manual,this::stop,automatic);
            panel.show();
            main.postDelayed(timeout,45000);
        }
        // Hand off a completed read without immediately dispatching the held tag to the OS.
        // No listener and no new reader session. Some phones cannot debounce this tag.
        private void finishRead(Tag tag){
            try{reader.ignore(tag,350,null,main);}
            catch(IllegalStateException|SecurityException|UnsupportedOperationException unavailable){
            }
        }
        private void exchange(Tag tag,Step step){
            if(stopped)return;
            try{
                Runnable outcome=readOrChange(tag,step);
                main.post(()->{
                    if(stopped||!foreground())return;
                    if(step==Step.INSPECT||step==Step.VERIFY)finishRead(tag);
                    outcome.run();
                });
            }catch(android.nfc.TagLostException e){
                main.post(()->fail(step==Step.CHANGE?"贴片中途移开了。请先重新读取，不要重复写入。":"贴片离开了感应区。请拿开，再靠近一点。"));
            }catch(SecurityException|UnsupportedOperationException refused){
                main.post(()->{
                    if(proof==null){fail("手机没有允许这次读取。可以改用猫窝编号。");return;}
                    result(SpoolProof.Stage.BLOCKED,"系统拒绝了本次操作，未能确认结果。请用一张已准备好的可写 NDEF 贴片，或输入猫窝编号。",null);
                });
            }catch(android.nfc.FormatException|IOException|IllegalStateException e){
                if(step==Step.CHANGE && change==SpoolProof.Change.INITIALIZE){
                    // The format call can end without a receipt. Only rediscovery can tell us
                    // whether the same tag now exposes NDEF. Never issue a second format here.
                    main.post(()->{
                        if(stopped||!foreground())return;
                        finishRead(tag);
                        fail("手机没收到初始化结果。先拿开贴片，点下方按钮，再碰刚才那一张。这里只读取，不会再次初始化。");
                    });
                    return;
                }
                String reason=step==Step.CHANGE
                    ?"没有确认写入结果。请先读回贴片，不要重复写。"
                    :"没能读完，请拿开贴片后重新检查。";
                main.post(()->fail(reason));
            }
        }
        /** Port adapter over MifareClassic for the erase/conversion policy. No key search. */
        private static final class ClassicPort implements SpoolErase.Port {
            private final MifareClassic classic;
            ClassicPort(MifareClassic classic){this.classic=classic;}
            public int sectorToBlock(int sector){return classic.sectorToBlock(sector);}
            public int getBlockCountInSector(int sector){return classic.getBlockCountInSector(sector);}
            public boolean authenticateSectorWithKeyA(int sector,byte[] key) throws IOException{
                return classic.authenticateSectorWithKeyA(sector,key);
            }
            public boolean authenticateSectorWithKeyB(int sector,byte[] key) throws IOException{
                return classic.authenticateSectorWithKeyB(sector,key);
            }
            public byte[] readBlock(int block) throws IOException{return classic.readBlock(block);}
            public void writeBlock(int block,byte[] data) throws IOException{classic.writeBlock(block,data);}
        }
        private Runnable spool(Tag tag,MifareClassic classic,boolean inspect)throws IOException{
            byte[] uid=tag.getId();
            byte[][] keysA=BambuKeys.derive(uid,true),keysB=BambuKeys.derive(uid,false);
            try(MifareClassic card=classic){
                card.connect();
                ClassicPort port=new ClassicPort(card);
                if(inspect){
                    SpoolErase.Scan scan=SpoolErase.inspect(port,keysA,keysB,uid);
                    boolean complete=scan.kind==SpoolErase.Kind.MAPPED;
                    SpoolProof.Stage state=complete?SpoolProof.Stage.BLOCKED:SpoolProof.Stage.ORIGINAL;
                    SpoolProof.Snapshot facts=new SpoolProof.Snapshot(state,true,false,scan,false,0,null,null);
                    String info;
                    switch(scan.kind){
                        case RAW: info="读到了材料和型号。先拿开贴片。确认后会清除耗材记录，把它改成可写网址的贴片。";break;
                        case CLEARED: info="已检查全部 47 个数据块，都是空的。先拿开，只需准备网址格式。";break;
                        case PARTIAL: info=scan.hasMaterial?"还剩部分耗材资料。请拿开贴片，确认后只处理剩下的部分。":
                            "耗材区已空，网址格式还没准备好。请拿开，确认后继续。";break;
                        default:info="已读到网址格式，但手机还没认出可写贴片。请完全拿开，再碰一次只读检查，不会重新清除。";
                    }
                    return ()->result(state,info,facts);
                }
                if(approved==null||approved.raw==null||!proof.rawAllowed()||!startChange())
                    return ()->fail("本次确认已失效，请重新检查。");
                boolean[] journalOk={true};
                SpoolErase.prepare(port,keysA,keysB,uid,approved.raw,()->!stopped&&foreground()&&journalOk[0],()->{
                    proof.rawProgress(false);
                    try{persistAttempt();}catch(IOException failed){journalOk[0]=false;}
                    main.post(()->{if(!stopped&&foreground())panel.busy("已核实清空，正在准备网址格式",true);});
                });
                if(stopped||!foreground())return ()->{};
                proof.rawProgress(true);
                persistAttempt();
                return ()->changed(tag);
            }catch(SpoolErase.Refused reason){
                return ()->result(SpoolProof.Stage.BLOCKED,reason.getMessage()+
                    (inspect?" 本次只读。":" 请先拿开，再只读检查同一张。"),null);
            }catch(IOException failure){
                return ()->fail(inspect?"未读完整张贴片。请先拿开，再贴稳检查，没有改写。":
                        "准备中断，尚未写入网址。拿开后只读检查同一张，会按实际内容继续。");
            }finally{
                for(byte[] key:keysA)Arrays.fill(key,(byte)0);
                for(byte[] key:keysB)Arrays.fill(key,(byte)0);
            }
        }
        // A platform formatter alone is not proof of blank media. Only permit verified
        // empty Type 2 user pages with an unprotected, bounded capacity descriptor.
        private int blankType2(Tag tag)throws IOException{
            android.nfc.tech.MifareUltralight tech=android.nfc.tech.MifareUltralight.get(tag);
            if(tech==null)return 0;
            try(android.nfc.tech.MifareUltralight card=tech){
                card.connect();
                byte[] first=card.readPages(0);
                if(first==null||first.length!=16||first[12]!=(byte)0xe1||
                        (first[13]&0xf0)!=0x10||first[15]!=0)return 0;
                int bytes=(first[14]&255)*8;
                if(bytes<16||bytes>992)return 0;
                for(int offset=0;offset<bytes;offset+=16){
                    byte[] pages=card.readPages(4+offset/4);
                    if(pages==null||pages.length!=16)return 0;
                    for(int i=0;i<Math.min(16,bytes-offset);i++)
                        if(pages[i]!=0 && !(offset+i==0 && pages[i]==(byte)0xfe))return 0;
                }
                return bytes-4;
            }
        }
        private Runnable readOrChange(Tag tag,Step step)throws IOException,android.nfc.FormatException{
            Ndef ndef=Ndef.get(tag);
            MifareClassic classic=MifareClassic.get(tag);
            boolean m1=classic!=null && classic.getType()==MifareClassic.TYPE_CLASSIC && classic.getSize()==1024;
            android.nfc.tech.NdefFormatable fmt=ndef==null?android.nfc.tech.NdefFormatable.get(tag):null;
            boolean spoolCandidate=m1 && classic.getSectorCount()==16 && classic.getBlockCount()==64
                    && StandardEntry.classicId(tag.getId());
            if(proof!=null){
                if(!StandardEntry.validId(tag.getId()))
                    return ()->fail("没有可用的贴片标识，无法确认前后是同一张。");
                if(ndef==null && !spoolCandidate && (classic!=null||fmt==null))
                    return ()->result(SpoolProof.Stage.BLOCKED,
                        "没有识别到支持的料盘或可写格式。请检查手机是否支持这种贴片。未继续写入。",
                        new SpoolProof.Snapshot(SpoolProof.Stage.BLOCKED,m1,false,false,0,null,null));
                if((step==Step.VERIFY && (approved==null||approved.classic!=m1)) ||
                        !proof.accept(tag.getId(),m1,ndef!=null,fmt!=null&&!spoolCandidate,step==Step.INSPECT))
                    return ()->fail("不是刚才那张贴片。请拿开，换回最初那张，再只读检查。");
            }
            if(ndef==null){
                if(step==Step.INSPECT){
                    if(spoolCandidate && proof.rawAllowed())return spool(tag,classic,true);
                    int capacity=classic==null && proof.canInitialize(false,fmt!=null)?blankType2(tag):0;
                    if(capacity<=0)return ()->result(SpoolProof.Stage.BLOCKED,
                        "不能确认这是一张可用的空白贴片。已保留内容，请先只读检查。",null);
                    SpoolProof.Snapshot facts=new SpoolProof.Snapshot(SpoolProof.Stage.ORIGINAL,false,true,false,capacity,null,null);
                    return ()->result(SpoolProof.Stage.ORIGINAL,"读到了空白存储区。请先拿开，确认后准备网址格式。",facts);
                }
                if(step==Step.CHANGE && change==SpoolProof.Change.INITIALIZE){
                    if(classic!=null||fmt==null||approved==null||!approved.unchanged(false,true,false,null)||
                            approved.capacity<linkBytes||blankType2(tag)!=approved.capacity)
                        return ()->fail("类型、可用空间或内容已变化，已停止初始化。");
                    try(android.nfc.tech.NdefFormatable channel=fmt){
                        channel.connect();
                        if(!startChange())return ()->{};
                        channel.format(null);
                    }
                    return ()->changed(tag);
                }
                if(step==Step.CHANGE && change==SpoolProof.Change.ERASE){
                    if(!spoolCandidate||approved==null||!approved.eraseable)
                        return ()->fail("贴片类型不同，已停止准备。请换回刚才那张。");
                    return spool(tag,classic,false);
                }
                if(step==Step.VISIT || step==Step.COMPARE)
                    return ()->notice("还没有猫窝网址",fmt!=null||m1
                        ?"这张贴片可以先检查，再确认是否初始化。"
                        :"手机未提供标准转换入口。可换一张可写 NDEF 贴片，或输入猫窝编号。",(fmt!=null||m1)&&step==Step.VISIT);
                if(step==Step.VERIFY&&change==SpoolProof.Change.INITIALIZE)
                    return ()->fail("再碰后仍未识别到标准格式。原耗材信息是否保留未知。没有写入猫窝网址，请勿重复初始化。");
                if(step==Step.VERIFY&&change==SpoolProof.Change.ERASE)
                    return ()->fail("擦除后仍未识别到标准空贴片。请先拿开贴片，再只读检查一次，不要重复擦除。");
                return ()->fail("没有读到标准贴片格式，不能确认成功。请只读检查。");
            }
            try(Ndef channel=ndef){
                channel.connect();
                NdefMessage current=channel.getNdefMessage();
                byte[] bytes=current==null?new byte[0]:current.toByteArray();
                String slug=readSlug(current);
                boolean blank=RelayTagPolicy.blank(bytes)||RelayTagPolicy.emptyText(bytes);
                boolean writable=channel.isWritable();
                int capacity=channel.getMaxSize();
                if(step==Step.VISIT){
                    if(slug!=null)return ()->{stop();open.accept(slug);};
                    String info="容量 "+capacity+" 字节，"+(writable?"可写。":"只读。");
                    if(blank)return ()->notice("还没关联猫窝",info+"如果这是你的贴片，可以现在配置。",writable);
                    return ()->notice("这张贴片里有其他内容","请用猫窝旁的黑猫标牌，或输入猫窝编号。",false);
                }
                if(step==Step.COMPARE){
                    boolean same=RelayTagPolicy.sameAddress(slug,readSlug(target));
                    return ()->notice(same?"已核对 "+number+" 号猫窝":"未匹配 "+number+" 号猫窝",
                            same?"贴片里的网址和这个猫窝一致。":"这次没有读到本窝网址，贴片未改动。",false);
                }
                if(step==Step.INSPECT && proof.expectsMarker() && !TagReadback.isSetupRecord(bytes) && slug==null)
                    return ()->fail("读到的内容和准备时不一致。请核对贴片，已停止写入。");
                if(step==Step.CHANGE){
                    if(change==SpoolProof.Change.INITIALIZE||change==SpoolProof.Change.ERASE||target==null)
                        return ()->fail("贴片类型变化，请先重新检查。");
                    if(!approved.unchanged(m1,false,true,bytes))
                        return ()->fail("两次读到的内容不同，这次没有写入。拿开贴片，点「只读检查同一张」再碰一次。");
                    // Do not erase an existing text record if the final URL would no longer fit.
                    if(!writable || capacity<target.toByteArray().length ||
                       (approved.stage==SpoolProof.Stage.REUSABLE && capacity<linkBytes))
                        return ()->fail("贴片只读或空间不足，已停止写入。");
                    if(!startChange())return ()->{};
                    channel.writeNdefMessage(target);
                    if(stopped)return ()->{};
                    NdefMessage observed=channel.getNdefMessage();
                    if(!receipt.compareOnConnection(observed==null?null:observed.toByteArray()))
                        return ()->fail("刚写入的内容读回不一致。先拿开贴片，再只读检查，不要重复写。");
                    return ()->changed(tag);
                }
                if(step==Step.VERIFY){
                    boolean verified=receipt!=null&&receipt.verifyNewDiscovery(bytes);
                    if(!verified)return ()->fail("读回的内容和预期不一致。请先不要把贴片装进猫窝。");
                    if(change==SpoolProof.Change.WRITE){
                        if(slug==null || !slug.equals(readSlug(target)))return ()->fail("网址未核实，请重新读取。");
                        SpoolProof.Snapshot facts=new SpoolProof.Snapshot(SpoolProof.Stage.WRITTEN,m1,false,writable,capacity,slug,bytes);
                        return ()->result(SpoolProof.Stage.WRITTEN,"同一张贴片已读回，正在核对猫窝编号。",facts);
                    }
                    if(!writable)return ()->fail("读到了空记录，但贴片已只读，不能写入网址。");
                }
                int needed=step==Step.VERIFY && linkBytes>0 ? linkBytes :
                    step==Step.INSPECT && target!=null?target.toByteArray().length:
                    bytesFor(a.origin+"/n/000000000000");
                String requested=step==Step.INSPECT ? readSlug(target):null;
                SpoolProof.Stage state=SpoolProof.classify(requested,slug,bytes,writable,capacity,needed);
                if(step==Step.INSPECT)state=SpoolProof.forInspection(state,m1,writable,singlePlainText(current),
                        slug!=null,capacity,needed);
                final SpoolProof.Stage inspected=state;
                SpoolProof.Snapshot facts=new SpoolProof.Snapshot(inspected,m1,false,writable,capacity,slug,bytes);
                String message;
                switch(state){
                    case MATCH: message="网址与 "+number+" 号猫窝一致，无需重写。";break;
                    case READY:
                        message=step==Step.VERIFY?"重新读到了同一张贴片。现在可以写猫窝网址。"
                            :"贴片是空的，不用清空。先拿开，确认猫窝编号后再碰一次。";
                        break;
                    case REUSABLE:message="读到一条可改写的文字。清空后原文不能恢复。请先确认这是你要再用的那张旧贴片。";break;
                    case ADDRESS: message="选一个自己建的猫窝，就能核对这个网址。";break;
                    case OCCUPIED: message="已保留原有内容。请使用空白贴片，或选回它原来关联的猫窝。";break;
                    default: message=writable?"写入需要 "+needed+" 字节，贴片空间不够。":"手机显示这张贴片只读。";
                }
                return ()->result(inspected,message,facts);
            }
        }
    }
}
