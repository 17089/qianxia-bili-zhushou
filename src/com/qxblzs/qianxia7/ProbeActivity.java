package com.qxblzs.qianxia7;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;

/** 调试用：验证虚拟屏触摸坐标。放在虚拟屏上，把收到的 MotionEvent 坐标打到 logcat。 */
public class ProbeActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        View v = new View(this);
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent ev) {
                Log.i("DF43PROBE", "action=" + ev.getActionMasked()
                        + " x=" + ev.getX() + " y=" + ev.getY()
                        + " rawx=" + ev.getRawX() + " rawy=" + ev.getRawY()
                        + " cx=" + ev.getX(0) + " cy=" + ev.getY(0));
                return true;
            }
        });
        setContentView(v);
    }
}
