package cn.catrelay.pilot;

import android.widget.LinearLayout;
import java.util.function.Consumer;
import org.json.JSONObject;

/** No vendor SDK, location permission or online map in the demo package. */
final class PlacePicker {
    private final MainActivity a;
    PlacePicker(MainActivity a){this.a=a;}
    void choose(JSONObject initial,Consumer<JSONObject> done){
        a.say("体验版不采集定位，请填写位置备注");
        a.onBackPressed();
    }
    void browse(){browse(null);}
    void browse(String number){
        LinearLayout p=a.page("社区里的猫窝",0,true);
        a.hero(p,"guide/shade.webp","示例小区的树荫和猫窝",180);
        a.add(p,a.text("这里按社区列出本机猫窝。体验版不采集位置。",15,MainActivity.MUTED,false),12);
        if(a.member)a.listHomes(p);
        else a.quiet(p,"进入体验",()->a.login(()->a.root(0)));
    }
    void permission(){}
    void resume(){}
    void pause(){}
    void close(){}
}
