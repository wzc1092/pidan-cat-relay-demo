package cn.catrelay.pilot;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Base64;
import java.util.UUID;

/** On-device data only. Compiled exclusively into the demo edition. */
final class DemoStore {
    private final Path dir, data;
    private static final String PHOTO = "/api/demo-photo/";
    private static final String JPEG = "data:image/jpeg;base64,";
    DemoStore(Path dir) {
        this.dir=dir;
        data=dir.resolve("records.json");
    }
    static boolean validLogin(JSONObject body) {
        return body != null && BuildConfig.DEMO_USER.equals(body.optString("username"))
                && BuildConfig.DEMO_PASS.equals(body.optString("password"));
    }
    private JSONObject read() throws IOException, JSONException {
        if(Files.exists(data)) return new JSONObject(new String(Files.readAllBytes(data),java.nio.charset.StandardCharsets.UTF_8));
        JSONObject nest=new JSONObject().put("number","10364").put("title","树荫下的小屋")
                .put("area","幸福家园").put("cats","小橘 · 橘白，傍晚常来\n芝麻 · 黑白，喜欢晒太阳")
                .put("description","这是本机的示例猫窝。试着换水、写便签，再到日历看看。")
                .put("photo","guide/shade.webp").put("mine",true).put("placed",true).put("revision",1);
        return new JSONObject().put("username",BuildConfig.DEMO_USER)
                .put("homes",new JSONArray().put(nest)).put("actions",new JSONArray());
    }
    private void save(JSONObject state) throws IOException {
        Path tmp=dir.resolve("records.tmp");
        Files.write(tmp,state.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Files.move(tmp,data,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
    byte[] photo(String path) throws IOException {
        if(!path.matches("/api/demo-photo/[a-f0-9-]{36}\\.jpg")) throw new IOException("图片地址有误");
        return Files.readAllBytes(dir.resolve(path.substring(PHOTO.length())));
    }
    private String storePhoto(String value) throws IOException {
        if(value.isEmpty() || value.equals("guide/shade.webp"))return value;
        if(!value.startsWith(JPEG))throw new IOException("请重新选择照片");
        String name=UUID.randomUUID()+".jpg";
        Files.write(dir.resolve(name),Base64.getDecoder().decode(value.substring(JPEG.length())));
        return PHOTO+name;
    }
    private static JSONObject find(JSONArray list,String key,String id) throws JSONException {
        if(id.isEmpty())return null;
        for(int i=0;i<list.length();i++){
            JSONObject row=list.getJSONObject(i);
            if(id.equals(row.optString(key)))return row;
        }
        return null;
    }
    private static int points(String kind) throws IOException {
        switch(kind){
            case "water": case "feed": return 5;
            case "clean": return 8;
            case "watch": return 3;
            case "hinge": case "rain": return 6;
            case "bedding": return 10;
            case "repair": return 15;
            default: throw new IOException("请选择照料项目");
        }
    }
    synchronized JSONObject request(String path,JSONObject body,long now) throws IOException,JSONException {
        JSONObject state=read();
        if(path.equals("/api/state") && body==null)return state;
        if(body==null)throw new IOException("此操作需要联机版");
        JSONArray homes=state.getJSONArray("homes"), actions=state.getJSONArray("actions");
        JSONObject result=new JSONObject();
        if(path.equals("/api/homes")){
            String id=body.optString("number");
            JSONObject h=find(homes,"number",id);
            if(id.isEmpty()){
                JSONObject existing=find(homes,"op",body.getString("op"));
                if(existing!=null)return result.put("number",existing.getString("number"));
                id=Integer.toString(10366+homes.length());
                h=new JSONObject().put("number",id).put("mine",true).put("op",body.getString("op"));
                homes.put(h);
            }else if(h==null||h.optBoolean("archived")||h.getInt("revision")!=body.optInt("revision"))
                throw new IOException("资料已变，请刷新后再试");
            for(String key:new String[]{"title","area","description","directions","cats","placed","point"})
                if(body.has(key))h.put(key,body.get(key));
            if(!body.optString("photo").isEmpty())h.put("photo",storePhoto(body.getString("photo")));
            h.put("revision",h.optInt("revision")+1);
            result.put("number",id);
        }else if(path.equals("/api/action")){
            String id=body.getString("nest"), kind=body.getString("type");
            JSONObject h=find(homes,"number",id);
            if(h==null||!h.optBoolean("placed")||h.optBoolean("archived"))throw new IOException("请选择已放好的猫窝");
            JSONObject prior=find(actions,"op",body.getString("op"));
            if(prior!=null)return result.put("duplicate",true).put("points",prior.getInt("points"));
            int score=points(kind);
            for(int i=actions.length()-1;i>=0;i--){
                JSONObject r=actions.getJSONObject(i);
                if(id.equals(r.optString("nest"))&&kind.equals(r.optString("type"))&&now-r.getLong("at")<600000){
                    score=0;break;
                }
            }
            JSONObject row=new JSONObject(body.toString()).put("at",now).put("mine",true).put("points",score);
            row.put("photo",storePhoto(body.optString("photo")));
            actions.put(row);
            result.put("points",score);
        }else if(path.matches("/api/homes/[0-9]+/archive")){
            JSONObject h=find(homes,"number",path.split("/")[3]);
            if(h==null || h.getInt("revision")!=body.optInt("revision"))throw new IOException("请刷新后再试");
            h.put("archived",true).put("revision",h.getInt("revision")+1);
        }else throw new IOException("此操作需要联机版");
        save(state);
        return result;
    }
}
