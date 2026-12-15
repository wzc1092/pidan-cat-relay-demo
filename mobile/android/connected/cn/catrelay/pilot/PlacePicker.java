package cn.catrelay.pilot;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import com.tencent.tencentmap.mapsdk.maps.*;
import com.tencent.tencentmap.mapsdk.maps.model.*;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;
import org.json.*;

final class PlacePicker {
    private final MainActivity a;
    private final LocationManager location;
    private final Handler main=new Handler(Looper.getMainLooper());
    private TextView status;
    private LinearLayout confirmArea;
    private LocationListener listener;
    private MapView view;
    private boolean picking;
    private String selectedNumber;
    private TextView mapNote;
    private boolean running;
    private JSONObject choice;
    private final Runnable timeout=()->{
        noFix("没收到新位置。");
    };
    PlacePicker(MainActivity host) {
        a=host;
        location=(LocationManager)a.getSystemService(Context.LOCATION_SERVICE);
    }
    void choose(JSONObject initial, Consumer<JSONObject> done) {
        LinearLayout p=a.page("标出猫窝的位置",1,true);
        choice=initial;
        a.add(p,a.text("站到猫窝旁再定位。坐标只对你可见，提交猫窝时才会上传。",15,MainActivity.MUTED,false),10);
        LinearLayout panel=a.card();a.add(p,panel,16);
        status=a.text("还没有选位置",16,MainActivity.INK,true);a.add(panel,status,0);
        a.add(panel,a.button("用我现在的位置",this::locate),14);
        confirmArea=a.col();a.add(p,confirmArea,0);
        a.add(confirmArea,a.button("使用这个位置",()->{
            if(listener==null && choice!=null)done.accept(choice);
        }),12);
        a.quiet(confirmArea,"用高德地图核对",()->open(choice));
        confirmArea.setVisibility(View.GONE);
        if(choice!=null)select(choice);
        if(!mapKey().isEmpty())mapControl(p,true);
        a.quiet(p,"手动输入坐标",this::manual);
        a.quiet(p,initial==null?"返回，只填位置备注":"返回，保留原位置",a::onBackPressed);
    }
    private void manual(){
        LinearLayout form=a.col();int pad=a.dp(20);form.setPadding(pad,0,pad,0);
        EditText lat=a.input("纬度，例如 31.23",false),lng=a.input("经度，例如 121.47",false);
        int numeric=InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED;
        lat.setInputType(numeric);lng.setInputType(numeric);
        a.add(form,lat,12);a.add(form,lng,8);
        CheckBox gcj=new CheckBox(a);gcj.setText("来自高德或腾讯地图（GCJ-02）");gcj.setTextColor(MainActivity.INK);
        a.add(form,gcj,6);a.add(form,a.text("手机 GPS 原始坐标使用 WGS84，无需勾选。",13,MainActivity.MUTED,false),6);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("输入坐标").setView(form)
            .setPositiveButton("选好",null).setNegativeButton("取消",null).show();
        dialog.getButton(-1).setOnClickListener(v->{
            try {
                double x=Double.parseDouble(lat.getText().toString()),y=Double.parseDouble(lng.getText().toString());
                if(MapPolicy.mode(gcj.isChecked()?"GCJ02":"WGS84",x,y)==MapPolicy.Mode.SKIP)throw new NumberFormatException();
                select(MainActivity.json("lat",x,"lng",y,"accuracy",0,"crs",gcj.isChecked()?"GCJ02":"WGS84"));
                dialog.dismiss();
            } catch(NumberFormatException e){a.say("请检查纬度和经度，按十进制度数填写。");}
        });
    }
    private void select(JSONObject v){
        cancelFix();choice=v;
        if(status==null)return;
        confirmArea.setVisibility(View.VISIBLE);
        status.setText(coordinates(v));
        if(view!=null && picking)drawPoints();
    }
    private static String coordinates(JSONObject v){
        int err=(int)Math.round(v.optDouble("accuracy",0));
        return String.format(Locale.CHINA,"%.5f，%.5f  ·  %s",v.optDouble("lat"),v.optDouble("lng"),v.optString("crs","WGS84"))
            +(err>0?"\n定位精度约 "+err+" 米":"\n手动选点");
    }
    private boolean permitted(String p){return a.checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
    private void locate(){
        if(!permitted(Manifest.permission.ACCESS_COARSE_LOCATION)&&!permitted(Manifest.permission.ACCESS_FINE_LOCATION)){
            a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},285);
        }else permission();
    }
    void permission(){
        if(status==null)return;
        if(!permitted(Manifest.permission.ACCESS_COARSE_LOCATION)&&!permitted(Manifest.permission.ACCESS_FINE_LOCATION)){
            a.say("没开启定位也能建窝，返回填写位置备注即可。");return;
        }
        cancelFix();
        listener=new LocationListener(){
            @Override public void onLocationChanged(Location fix){
                if(listener!=this||status==null)return;
                if(SystemClock.elapsedRealtimeNanos()-fix.getElapsedRealtimeNanos()>60000000000L)return;
                select(MainActivity.json("lat",fix.getLatitude(),"lng",fix.getLongitude(),"accuracy",fix.getAccuracy(),"crs","WGS84"));
            }
            @Override public void onProviderEnabled(String p){}
            @Override public void onProviderDisabled(String p){}
            @Override public void onStatusChanged(String p,int s,Bundle b){}
        };
        boolean requested=false;
        for(String p:new String[]{LocationManager.GPS_PROVIDER,LocationManager.NETWORK_PROVIDER}){
            if(location==null||!location.isProviderEnabled(p))continue;
            try{location.requestLocationUpdates(p,1000,0,listener,Looper.getMainLooper());requested=true;}
            catch(SecurityException denied){/* A GPS-only provider may reject approximate permission. */}
        }
        if(!requested){noFix("系统定位不可用。");return;}
        confirmArea.setVisibility(View.GONE);
        status.setText("正在定位，最多等 20 秒…");main.postDelayed(timeout,20000);
    }
    private void noFix(String message){
        cancelFix();
        if(status==null)return;
        if(choice==null)status.setText(String.format(Locale.CHINA,"%s可重试，或返回填写位置备注。",message));
        else{
            confirmArea.setVisibility(View.VISIBLE);
            status.setText(String.format(Locale.CHINA,"%s下方仍是上次选的位置。\n%s",message,coordinates(choice)));
        }
    }
    private void cancelFix(){
        main.removeCallbacks(timeout);
        if(listener!=null&&location!=null)location.removeUpdates(listener);
        listener=null;
    }
    private void open(JSONObject point){
        if(point==null){a.say("先选好位置，再用高德核对。");return;}
        new AlertDialog.Builder(a).setTitle("用高德地图打开？")
            .setMessage("将把这一个坐标交给手机上的高德地图。不会附带猫窝名称、照片或备注。")
            .setNegativeButton("取消",null).setPositiveButton("打开高德",(d,i)->{
                Uri u=Uri.parse("androidamap://viewMap").buildUpon().appendQueryParameter("sourceApplication","楼下猫屋")
                    .appendQueryParameter("poiname","我的标记").appendQueryParameter("lat",point.optString("lat"))
                    .appendQueryParameter("lon",point.optString("lng")).appendQueryParameter("dev","GCJ02".equals(point.optString("crs"))?"0":"1").build();
                try{a.startActivity(new Intent(Intent.ACTION_VIEW,u).setPackage("com.autonavi.minimap"));}
                catch(ActivityNotFoundException e){a.say("手机里没有高德地图，仍可直接保存位置。");}
            }).show();
    }
    private String mapKey(){
        try{
            Bundle data=a.getPackageManager().getApplicationInfo(a.getPackageName(),PackageManager.GET_META_DATA).metaData;
            String k=data==null?"":data.getString("TencentMapSDK","");
            return "not_configured".equals(k)?"":k;
        }catch(PackageManager.NameNotFoundException e){return "";}
    }
    void browse(){browse(null);}
    void browse(String number){
        if(!a.member){a.login(()->browse(number));return;}
        LinearLayout p=a.page(number==null?"我的猫窝地图":"猫窝 #"+number+" 的位置",0,true);
        selectedNumber=number;
        if(number!=null){
            JSONObject h=a.home(number);
            if(!showHome(h)){
                a.add(p,a.text("找不到这只猫窝的私人位置。",16,MainActivity.INK,true),16);
                return;
            }
            JSONObject point=h.optJSONObject("point");
            a.add(p,a.text(h.optString("title"),21,MainActivity.INK,true),16);
            a.add(p,a.text("仅自己可见\n"+coordinates(point),15,MainActivity.MUTED,false),8);
            if(!mapKey().isEmpty())mapControl(p,false);
            else a.add(p,a.text("此版本未配置腾讯地图，可用高德核对位置。",14,MainActivity.MUTED,false),12);
            a.quiet(p,"在高德地图上查看",()->open(point));
            return;
        }
        a.add(p,a.text("只有你创建的猫窝才显示具体位置。同组的其他猫窝只显示小区或校园名称。",15,MainActivity.MUTED,false),12);
        if(!mapKey().isEmpty())mapControl(p,false);
        JSONArray all=a.state.optJSONArray("homes");int shown=0;
        if(all!=null)for(int i=0;i<all.length();i++){
            JSONObject h=all.optJSONObject(i);
            if(!showHome(h))continue;
            JSONObject pt=h.optJSONObject("point");
            shown++;a.quiet(p,"高德地图查看  ·  "+h.optString("title"),()->open(pt));
        }
        if(shown==0)a.add(p,a.text("还没有标过位置的猫窝。建窝时可以选择现场定位。",15,MainActivity.INK,true),20);
        a.add(p,a.text("组内猫窝",18,MainActivity.INK,true),22);a.listHomes(p);
    }
    private void mapControl(LinearLayout p,boolean pick){
        Button consent=a.button(pick?"在腾讯地图上选点":"打开腾讯地图",()->{});
        a.add(p,consent,14);
        FrameLayout slot=new FrameLayout(a);p.addView(slot,-1,0);
        mapNote=a.text("",14,MainActivity.MUTED,false);
        mapNote.setVisibility(View.GONE);a.add(p,mapNote,8);
        consent.setOnClickListener(v->new AlertDialog.Builder(a).setTitle("使用腾讯地图")
            .setMessage("腾讯地图会收到网络和设备信息、浏览范围。手机定位在本机估算地图位置。请对照地标点选，不会在这一步上传猫窝照片或备注。")
            .setNegativeButton("暂不使用",null).setNeutralButton("隐私说明",(d,i)->{
                try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://lbs.qq.com/mobile/androidMapSDK/developerGuide/privacy")));}
                catch(ActivityNotFoundException e){a.say("请使用浏览器查看腾讯位置服务隐私说明。");}
            }).setPositiveButton("同意并加载",(d,i)->{
                if(!slot.isAttachedToWindow()||view!=null)return;
                try{
                    TencentMapInitializer.setAgreePrivacy(true);
                    picking=pick;
                    view=new MapView(a,new TencentMapOptions().setMapKey(mapKey()));
                    slot.getLayoutParams().height=a.dp(330);slot.addView(view,-1,-1);
                    view.setOnTouchListener((w,evt)->{w.getParent().requestDisallowInterceptTouchEvent(true);return false;});
                    resume();
                    TencentMap m=view.getMap();
                    final MapView owner=view;
                    mapNote.setVisibility(View.VISIBLE);
                    mapNote.setText("正在加载地图…");
                    m.setOnMapLoadedCallback(()->{
                        if(view!=owner)return;
                        drawPoints();
                    });
                    owner.postDelayed(()->{
                        if(view==owner && "正在加载地图…".contentEquals(mapNote.getText()))
                            mapNote.setText("底图还没加载好。可以先用手机定位或位置备注。");
                    },15000);
                    if(pick){
                        m.setOnMapClickListener(pos->selectPin(owner,pos));
                        m.setOnMapPoiClickListener(poi->{if(poi!=null)selectPin(owner,poi.getPosition());});
                    }else{
                        m.setOnMarkerClickListener(marker->{
                            if(view==owner && marker.getTag() instanceof String){
                                String number=(String)marker.getTag();
                                if(a.member && showHome(a.home(number)))a.openNumber(number);
                            }
                            return true;
                        });
                    }
                    consent.setVisibility(View.GONE);
                }catch(RuntimeException|LinkageError failure){
                    releaseMap();slot.removeAllViews();slot.getLayoutParams().height=0;mapNote.setVisibility(View.GONE);
                    a.say("地图加载失败，仍可使用手机定位或填写位置备注。");
                }
            }).show());
    }
    private boolean showHome(JSONObject h){
        return h!=null && h.optJSONObject("point")!=null && MapPolicy.visiblePin(h.optBoolean("mine"),
                h.optBoolean("placed"),h.optBoolean("archived"),h.optBoolean("sample"),h.optString("number"),selectedNumber);
    }
    private void selectPin(MapView owner,LatLng pos){
        if(view!=owner||status==null||pos==null)return;
        select(MainActivity.json("lat",pos.latitude,"lng",pos.longitude,"accuracy",0,"crs","GCJ02"));
    }
    private void drawPoints(){
        if(view==null)return;
        TencentMap map=view.getMap();
        map.clearAllOverlays();
        ArrayList<LatLng> visible=new ArrayList<>();
        boolean estimated=false;
        int missing=0;
        if(picking){
            if(choice!=null)estimated=mark(map,choice,"选中的位置",null,visible);
        }else if(a.member){
            JSONArray homes=a.state.optJSONArray("homes");
            if(homes!=null)for(int i=0;i<homes.length();i++){
                JSONObject h=homes.optJSONObject(i);
                if(!showHome(h))continue;
                int n=visible.size();
                estimated|=mark(map,h.optJSONObject("point"),h.optString("title"),h.optString("number"),visible);
                if(n==visible.size())missing++;
            }
        }
        fit(map,visible);
        if(picking){
            mapNote.setText(estimated?"手机定位只作参考。请对照周围的路和建筑，在图上点准位置。":
                visible.isEmpty()?"点一下地图，标出猫窝的位置。":"可点地图微调，再选「使用这个位置」。");
        }else{
            String hint=visible.isEmpty()?"还没有能显示的位置。":"点标记就能查看猫窝。";
            if(estimated)hint+="手机定位的标记为估算位置。";
            if(missing>0)hint+=selectedNumber==null?"有 "+missing+" 处坐标不能直接显示，请查看下方列表。":"这个位置无法在底图标注，可用高德核对。";
            mapNote.setText(hint);
        }
    }
    private static boolean mark(TencentMap map,JSONObject pt,String label,String number,ArrayList<LatLng> visible){
        String crs=pt.optString("crs","WGS84");
        double[] coords=MapPolicy.preview(crs,pt.optDouble("lat"),pt.optDouble("lng"));
        if(coords==null)return false;
        LatLng point=new LatLng(coords[0],coords[1]);
        MarkerOptions options=new MarkerOptions(point).title(label);
        if(number!=null)options.tag(number);
        map.addMarker(options);
        visible.add(point);
        return "WGS84".equals(crs);
    }
    private void fit(TencentMap map,ArrayList<LatLng> points){
        if(points.isEmpty())return;
        LatLng first=points.get(0);
        boolean same=true;
        for(LatLng pos:points)if(first.latitude!=pos.latitude||first.longitude!=pos.longitude){same=false;break;}
        if(same)map.moveCamera(CameraUpdateFactory.newLatLngZoom(first,17));
        else map.moveCamera(CameraUpdateFactory.newLatLngBounds(new LatLngBounds.Builder().include(points).build(),a.dp(36)));
    }
    void resume(){if(view!=null&&!running){view.onStart();view.onResume();running=true;}}
    void pause(){
        if(listener!=null&&status!=null)noFix("定位已暂停。");
        if(view!=null&&running){view.onPause();view.onStop();running=false;}
    }
    private void releaseMap(){pause();if(view!=null){view.onDestroy();view=null;}}
    void close(){cancelFix();releaseMap();selectedNumber=null;choice=null;status=null;confirmArea=null;mapNote=null;}
}
