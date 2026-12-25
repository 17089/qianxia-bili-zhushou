package com.qxblzs.qianxia7;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import java.util.Random;

/** 图形验证码：4 位随机字符 + 噪点线/点 + 随机旋转，点一下刷新。 */
public class CaptchaView extends View {

    private static final String CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int[] COLORS = {
            0xFF5ED6A6, 0xFFFFB86B, 0xFF7AA2FF, 0xFFFF8FB1, 0xFFE3E8F0, 0xFFFFD166
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random();
    private String code = "";
    private float[] rotations = new float[4];
    private int[] colors = new int[4];

    public CaptchaView(Context context) {
        super(context);
        refresh();
    }

    public String getCode() {
        return code;
    }

    public void refresh() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) sb.append(CHARS.charAt(rnd.nextInt(CHARS.length())));
        setCode(sb.toString());
    }

    /** 显示指定验证码（用于输入弹窗里同步显示同一个码）。 */
    public void setCode(String newCode) {
        code = newCode == null ? "" : newCode;
        for (int i = 0; i < rotations.length; i++) {
            rotations[i] = rnd.nextFloat() * 28f - 14f;
            colors[i] = COLORS[rnd.nextInt(COLORS.length)];
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        // 圆角底
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x22FFFFFF);
        RectF rr = new RectF(0, 0, w, h);
        canvas.drawRoundRect(rr, h * 0.22f, h * 0.22f, paint);

        // 噪点线
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, h * 0.02f));
        for (int i = 0; i < 4; i++) {
            paint.setColor(0x55FFFFFF);
            float x1 = rnd.nextFloat() * w;
            float y1 = rnd.nextFloat() * h;
            float x2 = rnd.nextFloat() * w;
            float y2 = rnd.nextFloat() * h;
            canvas.drawLine(x1, y1, x2, y2, paint);
        }
        // 噪点
        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 18; i++) {
            paint.setColor(0x44FFFFFF);
            canvas.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, Math.max(1f, h * 0.014f), paint);
        }

        // 字符
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(h * 0.60f);
        paint.setTextAlign(Paint.Align.CENTER);
        float cell = w / 4f;
        for (int i = 0; i < code.length(); i++) {
            paint.setColor(colors[i]);
            float cx = cell * i + cell / 2f;
            float cy = h / 2f + paint.getTextSize() * 0.36f;
            canvas.save();
            canvas.rotate(rotations[i], cx, h / 2f);
            canvas.drawText(String.valueOf(code.charAt(i)), cx, cy, paint);
            canvas.restore();
        }
    }
}
