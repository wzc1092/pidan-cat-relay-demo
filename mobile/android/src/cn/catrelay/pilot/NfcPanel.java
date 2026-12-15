package cn.catrelay.pilot;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import static cn.catrelay.pilot.MainActivity.*;

/** One centered, cancellable sheet for real reader sessions. Only I/O locks the controls. */
final class NfcPanel extends Dialog {
    private final TextView title,detail;
    private final ProgressBar progress;
    private final Button cancel;
    private final MainActivity host;

    NfcPanel(MainActivity a,String eyebrow,String heading,String help,String primary,
             Runnable proceed,Runnable stop,boolean listening){
        super(a,android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        host=a;
        setCanceledOnTouchOutside(false);
        setOnCancelListener(d->stop.run());
        Window w=getWindow();
        w.setGravity(Gravity.CENTER);
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setDimAmount(.48f);
        if(listening)w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ScrollView scroller=new ScrollView(a);
        scroller.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroller.setVerticalScrollBarEnabled(false);
        a.tint(scroller,PAPER,28);
        LinearLayout panel=a.col();
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(a.dp(22),a.dp(21),a.dp(22),a.dp(14));
        scroller.addView(panel,-1,-2);
        TextView tag=center(a.text(eyebrow,13,GREEN,true));
        tag.setLetterSpacing(.045f);
        a.add(panel,tag,0);
        if(listening){
            FrameLayout rings=new FrameLayout(a);
            rings.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            circle(a,rings,120,0xffe9efdf);
            circle(a,rings,92,0xffd5e4d2);
            ImageView badge=new ImageView(a);
            badge.setImageResource(R.drawable.cat);
            a.tint(badge,GOLD,34);
            rings.addView(badge,new FrameLayout.LayoutParams(a.dp(66),a.dp(66),Gravity.CENTER));
            LinearLayout.LayoutParams g=new LinearLayout.LayoutParams(a.dp(120),a.dp(120));
            g.topMargin=a.dp(16);
            panel.addView(rings,g);
        }
        title=center(a.text(heading,22,INK,true));
        title.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        a.add(panel,title,16);
        detail=center(a.text(help,15,MUTED,false));
        a.add(panel,detail,9);
        progress=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(ColorStateList.valueOf(GREEN));
        progress.setVisibility(listening?View.VISIBLE:View.GONE);
        a.add(panel,progress,15);
        if(proceed!=null){
            Button action=a.button(primary,()->{dismiss();proceed.run();});
            a.add(panel,action,19);
        }
        cancel=a.button(proceed==null && !listening?"知道了":"取消",this::cancel);
        a.tint(cancel,0x00000000,18);
        cancel.setTextColor(GREEN);
        a.add(panel,cancel,7);
        setContentView(scroller);
    }
    private static TextView center(TextView text){text.setGravity(Gravity.CENTER);return text;}
    private static void circle(MainActivity a,FrameLayout rings,int size,int color){
        View layer=new View(a);
        GradientDrawable d=new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);d.setColor(color);layer.setBackground(d);
        rings.addView(layer,new FrameLayout.LayoutParams(a.dp(size),a.dp(size),Gravity.CENTER));
    }
    @Override public void show(){
        super.show();
        int width=host.getResources().getDisplayMetrics().widthPixels;
        getWindow().setLayout(Math.min(host.dp(370),width-host.dp(32)),WindowManager.LayoutParams.WRAP_CONTENT);
    }
    void busy(String action,boolean writing){
        if(!isShowing())return;
        title.setText(action);
        detail.setText(writing?"先别拿开贴片。等屏幕提示后再移动。":"保持不动，很快就好。");
        if(writing){cancel.setVisibility(View.GONE);setCancelable(false);}
    }
}
