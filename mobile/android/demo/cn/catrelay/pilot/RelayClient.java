package cn.catrelay.pilot;

import android.content.SharedPreferences;
import java.io.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.json.JSONObject;
import org.json.JSONException;

/** No network client is linked into the local demo. */
final class RelayClient {
    private final MainActivity a;
    private final SharedPreferences prefs;
    private final DemoStore store;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    RelayClient(MainActivity a){
        this.a=a;
        prefs=a.getSharedPreferences("demo",0);
        store=new DemoStore(a.getFilesDir().toPath());
    }
    boolean signed(){return prefs.getBoolean("active",false);}
    void clear(){prefs.edit().remove("active").apply();}
    static byte[] read(InputStream source,int limit)throws IOException{
        try(InputStream in=source;ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] bytes=new byte[16384];
            for(int n;(n=in.read(bytes))!=-1;){
                if(out.size()+n>limit)throw new IOException("image size");
                out.write(bytes,0,n);
            }
            return out.toByteArray();
        }
    }
    byte[] image(String path)throws IOException{
        if(!signed())throw new IOException("请先登录");
        return store.photo(path);
    }
    void preview(String slug,Consumer<String> done,Consumer<String> error){
        error.accept("体验版只查看本机猫窝");
    }
    void json(String path,JSONObject data,Consumer<JSONObject> done,Consumer<String> error){
        worker.execute(()->{
            try{
                JSONObject result;
                if(path.equals("/api/login")){
                    if(!DemoStore.validLogin(data))throw new IOException("请使用页面提示的体验账号和密码");
                    prefs.edit().putBoolean("active",true).apply();
                    result=new JSONObject();
                }else if(path.equals("/api/logout")){
                    clear();result=new JSONObject();
                }else{
                    if(!signed())throw new IOException("请先进入本机体验");
                    result=store.request(path,data,System.currentTimeMillis());
                }
                a.runOnUiThread(()->{if(!a.isDestroyed())done.accept(result);});
            }catch(IOException|JSONException e){
                String msg=e instanceof IOException && e.getMessage()!=null && e.getMessage().matches("^[\\p{IsHan}].*")
                    ?e.getMessage():"本机资料读写失败，请检查存储空间";
                a.runOnUiThread(()->{if(!a.isDestroyed())error.accept(msg);});
            }
        });
    }
}
