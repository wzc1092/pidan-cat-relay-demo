package cn.catrelay.pilot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.util.Arrays;
import org.json.JSONObject;

public final class DemoChecks {
    private static void check(boolean invariant){
        if(!invariant)throw new AssertionError();
    }
    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory("catrelay-demo-test-");
        try {
            DemoStore d=new DemoStore(root);
            JSONObject login=new JSONObject().put("username","demo").put("password","catrelay");
            check(DemoStore.validLogin(login));
            check(!DemoStore.validLogin(login.put("password","wrong123")));
            check(d.request("/api/state",null,0).getJSONArray("homes").length()==1);
            JSONObject create=new JSONObject().put("op","h").put("title","走廊").put("area","示例社区")
                .put("placed",true).put("photo","data:image/jpeg;base64,AQID");
            String id=d.request("/api/homes",create,0).getString("number");
            check(id.equals("10367")&&id.equals(d.request("/api/homes",create,0).getString("number")));
            JSONObject action=new JSONObject().put("nest",id).put("type","water").put("op","1");
            check(d.request("/api/action",action,1000).getInt("points")==5);
            check(d.request("/api/action",action,1100).getBoolean("duplicate"));
            check(d.request("/api/action",action.put("op","2"),1200).getInt("points")==0);
            check(d.request("/api/action",action.put("op","3"),700000).getInt("points")==5);
            d=new DemoStore(root);
            JSONObject state=d.request("/api/state",null,0);
            check(state.getJSONArray("actions").length()==3);
            JSONObject home=state.getJSONArray("homes").getJSONObject(1);
            check(Arrays.equals(d.photo(home.getString("photo")),new byte[]{1,2,3}));
            try{d.photo("/api/demo-photo/../records.json");throw new AssertionError();}catch(IOException expected){}
            d.request("/api/homes",create.put("number",id).put("revision",1).put("photo","").put("title","新名字"),0);
            check(d.request("/api/state",null,0).getJSONArray("homes").getJSONObject(1).getString("title").equals("新名字"));
            try{d.request("/api/homes",create,0);throw new AssertionError();}catch(IOException expected){}
            d.request("/api/homes/"+id+"/archive",new JSONObject().put("revision",2),0);
            try{d.request("/api/action",action.put("op","4"),800000);throw new AssertionError();}catch(IOException expected){}
            System.out.println("PASS demo login, creation, photos, points, duplicate, reload, edit, stale revision and archive");
        } finally {
            try(java.util.stream.Stream<Path> files=Files.list(root)){
                for(Path f:files.toArray(Path[]::new))Files.delete(f);
            }
            Files.delete(root);
        }
    }
}
