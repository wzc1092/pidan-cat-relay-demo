package cn.catrelay.pilot;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import java.util.function.IntConsumer;

/** Native, paged gallery. A horizontal swipe moves one panel, scroll remains vertical elsewhere. */
final class ScreenGallery extends HorizontalScrollView {
    private final LinearLayout strip;
    private final IntConsumer onPage;
    private int current, panelWidth;
    private float down;
    private boolean gesture;

    ScreenGallery(MainActivity a, String[] files, String[] descriptions, IntConsumer onPage) {
        super(a);
        this.onPage = onPage;
        strip = new LinearLayout(a);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        addView(strip, new HorizontalScrollView.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(View.OVER_SCROLL_NEVER);
        for (int i=0; i<files.length; i++) {
            ImageView im = new ImageView(a);
            im.setContentDescription(descriptions[i]);
            im.setScaleType(ImageView.ScaleType.CENTER_CROP);
            strip.addView(im, new LinearLayout.LayoutParams(1,1));
            a.load(im, "guide/" + files[i] + ".webp");
        }
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        if (w != panelWidth) {
            panelWidth = w;
            for (int i=0; i<strip.getChildCount(); i++) {
                ViewGroup.LayoutParams lp = strip.getChildAt(i).getLayoutParams();
                lp.width = w;
                lp.height = w;
            }
            strip.forceLayout();
        }
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY));
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w,h,oldW,oldH);
        post(() -> scrollTo(current * panelWidth, 0));
    }

    void select(int index) {
        current = Math.max(0, Math.min(strip.getChildCount()-1,index));
        smoothScrollTo(current * panelWidth,0);
        onPage.accept(current);
    }

    @Override public void fling(int velocity) { /* Release snaps to a panel below. */ }

    @Override public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            down = ev.getX();
            gesture = true;
        }
        boolean result = super.onTouchEvent(ev);
        if (action == MotionEvent.ACTION_UP && gesture) {
            float delta = down - ev.getX();
            select(current+(Math.abs(delta) >= panelWidth*.14f ? (delta>0 ? 1 : -1) : 0));
            gesture = false;
        } else if (action == MotionEvent.ACTION_CANCEL) {
            gesture = false;
            smoothScrollTo(current * panelWidth, 0);
        }
        return result;
    }
}
