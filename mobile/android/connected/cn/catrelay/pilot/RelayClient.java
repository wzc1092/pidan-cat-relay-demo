package cn.catrelay.pilot;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.util.List;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** App-only session. An NFC URL never authenticates a person. */
final class RelayClient {
    private static final String COOKIE="__Host-catrelay=";
    final MainActivity a;
    final SharedPreferences prefs;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile String session;
    private volatile int generation;
    static class HttpError extends IOException {
        final int status;
        HttpError(int status){ super("HTTP "+status); this.status=status; }
    }
    RelayClient(MainActivity host){
        a=host; prefs=a.getSharedPreferences("relay_private",Context.MODE_PRIVATE);
        session=prefs.getString("session","");
    }
    boolean signed(){return !session.isEmpty();}
    synchronized void clear(){
        generation++; session=""; prefs.edit().remove("session").apply();
    }
    static byte[] read(InputStream stream,int limit) throws IOException {
        try(InputStream in=stream;ByteArrayOutputStream buf=new ByteArrayOutputStream()){
            byte[] bytes=new byte[16384]; int n;
            while((n=in.read(bytes))!=-1){
                if(buf.size()+n>limit) throw new IOException("response size");
                buf.write(bytes,0,n);
            }
            return buf.toByteArray();
        }
    }
    byte[] request(String path,JSONObject post,int gen) throws Exception {
        if(!path.startsWith("/api/")&&!path.startsWith("/static/"))throw new IOException("unknown path");
        if(gen!=generation)throw new IOException("signed out");
        HttpURLConnection con=(HttpURLConnection)URI.create(a.origin+path).toURL().openConnection();
        try {
            con.setConnectTimeout(12000); con.setReadTimeout(23000);
            con.setInstanceFollowRedirects(false); con.setUseCaches(false);
            String current=session;
            if(!current.isEmpty())con.setRequestProperty("Cookie",current);
            if(post!=null){
                byte[] payload=post.toString().getBytes(StandardCharsets.UTF_8);
                con.setRequestMethod("POST");con.setDoOutput(true);
                con.setRequestProperty("Origin",a.origin);
                con.setRequestProperty("Content-Type","application/json");
                con.setFixedLengthStreamingMode(payload.length);
                try(OutputStream out=con.getOutputStream()){out.write(payload);}
            }
            int result=con.getResponseCode();
            if(result<200||result>=300)throw new HttpError(result);
            byte[] data=read(con.getInputStream(),4*1024*1024);
            if(path.equals("/api/login")){
                String fresh="";
                for(Map.Entry<String,List<String>> h:con.getHeaderFields().entrySet()){
                    if("Set-Cookie".equalsIgnoreCase(h.getKey()))for(String v:h.getValue()){
                        if(v.startsWith(COOKIE))fresh=v.split(";",2)[0];
                    }
                }
                if(fresh.length()<=COOKIE.length())throw new IOException("missing session");
                synchronized(this){
                    if(gen!=generation)throw new IOException("signed out");
                    session=fresh;prefs.edit().putString("session",fresh).apply();
                }
            }
            return data;
        }finally{con.disconnect();}
    }
    // Public /n/ already redirects to the numbered guest page. Never follow a
    // redirect, request a member's records, or persist a session on this path.
    void preview(String slug, Consumer<String> done,Consumer<String> error){
        String path=a.origin+"/n/"+slug;
        if(!RelayTagPolicy.sameAddress(slug,RelayTagPolicy.slug(a.origin,path))){
            error.accept("这条网址不属于楼下猫屋。");return;
        }
        final int gen=generation;
        worker.execute(()->{
            try{
                HttpURLConnection c=(HttpURLConnection)URI.create(path).toURL().openConnection();
                try{
                    c.setInstanceFollowRedirects(false);c.setUseCaches(false);
                    c.setConnectTimeout(12000);c.setReadTimeout(15000);
                    int status=c.getResponseCode();
                    String number=RelayTagPolicy.guestNumber(c.getHeaderField("Location"));
                    if(status!=302 || number==null)throw new HttpError(status);
                    a.runOnUiThread(()->{if(!a.isDestroyed() && gen==generation)done.accept(number);});
                }finally{c.disconnect();}
            }catch(IOException ex){
                int status=ex instanceof HttpError?((HttpError)ex).status:0;
                a.runOnUiThread(()->{if(!a.isDestroyed() && gen==generation)
                    error.accept(message("/n/",status));});
            }
        });
    }
    byte[] image(String path) throws Exception {return request(path,null,generation);}
    void json(String path,JSONObject data,Consumer<JSONObject> done,Consumer<String> error){
        final int gen=generation;
        worker.execute(()->{
            try {
                JSONObject result=new JSONObject(new String(request(path,data,gen),StandardCharsets.UTF_8));
                a.runOnUiThread(()->{if(!a.isDestroyed() && generation==gen)done.accept(result);});
            }catch(Exception e){
                final int status=e instanceof HttpError?((HttpError)e).status:0;
                a.runOnUiThread(()->{
                    if(a.isDestroyed()||generation!=gen)return;
                    if(status==401&&!path.equals("/api/login")){clear();a.expired();}
                    error.accept(message(path,status));
                });
            }
        });
    }
    private static String message(String path,int status){
        switch(status){
            case 400:return path.equals("/api/login")?"请检查账号和密码，密码至少 8 位。":"资料不完整，请检查照片、名称和位置。";
            case 401:return path.equals("/api/login")?"账号或密码有误。新账号需要填写试拍邀请。":"登录已过期，请重新登录。";
            case 403:return "没有权限，请核对试拍邀请或账号。";
            case 404:return "没找到这只猫窝，贴片可能已更换。";
            case 409:return "资料已经更新，请返回刷新后重试。";
            case 413:return "照片太大，请重新拍摄。";
            case 429:return "操作太快了，请稍后再试。";
            case 507:return "试拍存储已满，请联系发起人。";
            default:return "没收到服务器回复，请检查网络后重试。";
        }
    }
}
