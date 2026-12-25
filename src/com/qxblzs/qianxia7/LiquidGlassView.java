package com.qxblzs.qianxia7;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;

/**
 * 原生「液态玻璃」背景（移植自 rdev/liquid-glass-react 的思路：边缘位移折射 + RGB 色散 + 模糊 + 饱和 + 高光）。
 * 原理：View 自己画一份全屏背景图（与页面背景对齐），再用 Android 13+ 的 AGSL RuntimeShader
 * 通过 RenderEffect 处理这块像素：边缘向内折射、R/G/B 三通道错位、9 点模糊、提饱和、白色磨砂和边缘高光。
 * API < 33 不支持 RuntimeShader 时由调用方退回普通半透明玻璃。
 */
public class LiquidGlassView extends View {

    private static final String AGSL =
            "uniform shader content;\n"
            + "uniform float2 size;\n"
            + "uniform float radius;\n"
            + "uniform float edge;\n"
            + "uniform float aberration;\n"
            + "half4 main(float2 p) {\n"
            + "  float2 c = size * 0.5;\n"
            + "  float2 q = abs(p - c) - (c - float2(radius, radius));\n"
            + "  float d = length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - radius;\n"
            + "  float e = clamp(1.0 + d / max(edge, 0.001), 0.0, 1.0);\n"
            + "  float2 dir = normalize(c - p + float2(0.0001, 0.0001));\n"
            + "  float disp = e * e * edge * 0.55;\n"
            + "  float2 pR = p + dir * disp * (1.0 + aberration);\n"
            + "  float2 pG = p + dir * disp;\n"
            + "  float2 pB = p + dir * disp * (1.0 - aberration);\n"
            + "  half4 cR = content.eval(pR);\n"
            + "  half4 cG = content.eval(pG);\n"
            + "  half4 cB = content.eval(pB);\n"
            + "  half3 col = half3(cR.r, cG.g, cB.b);\n"
            + "  float o = max(edge, 1.0) * 0.22;\n"
            + "  half3 acc = col;\n"
            + "  acc += content.eval(p + float2(o, 0.0)).rgb;\n"
            + "  acc += content.eval(p - float2(o, 0.0)).rgb;\n"
            + "  acc += content.eval(p + float2(0.0, o)).rgb;\n"
            + "  acc += content.eval(p - float2(0.0, o)).rgb;\n"
            + "  acc += content.eval(p + float2(o, o) * 0.7).rgb;\n"
            + "  acc += content.eval(p + float2(o, -o) * 0.7).rgb;\n"
            + "  acc += content.eval(p + float2(-o, o) * 0.7).rgb;\n"
            + "  acc += content.eval(p + float2(-o, -o) * 0.7).rgb;\n"
            + "  col = acc / 9.0;\n"
            + "  half lum = dot(col, half3(0.299, 0.587, 0.114));\n"
            + "  col = mix(half3(lum, lum, lum), col, 1.4);\n"
            + "  col = mix(col, half3(0.043, 0.059, 0.094), 0.55);\n"
            + "  col = mix(col, half3(1.0, 1.0, 1.0), 0.05);\n"
            + "  return half4(col, 1.0);\n"
            + "}\n";

    private final Bitmap bg;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final float radiusPx;
    private final float edgePx;
    private final float aberration;
    private RuntimeShader shader;

    public LiquidGlassView(Context context, Bitmap bg, float radiusPx, float edgePx, float aberration) {
        super(context);
        this.bg = bg;
        this.radiusPx = radiusPx;
        this.edgePx = edgePx;
        this.aberration = aberration;

        GradientDrawable outline = new GradientDrawable();
        outline.setColor(0x00000000);
        outline.setCornerRadius(radiusPx);
        setBackground(outline);
        setClipToOutline(true);
    }

    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= 33;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (!isSupported() || w <= 0 || h <= 0) return;
        try {
            if (shader == null) shader = new RuntimeShader(AGSL);
            shader.setFloatUniform("size", (float) w, (float) h);
            shader.setFloatUniform("radius", Math.min(radiusPx, Math.min(w, h) / 2f));
            shader.setFloatUniform("edge", Math.min(edgePx, Math.min(w, h) / 3f));
            shader.setFloatUniform("aberration", aberration);
            setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"));
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bg == null) return;
        View root = getRootView();
        if (root == null) return;
        int rw = root.getWidth();
        int rh = root.getHeight();
        if (rw <= 0 || rh <= 0) return;

        int[] rl = new int[2];
        int[] vl = new int[2];
        root.getLocationInWindow(rl);
        getLocationInWindow(vl);

        float scale = Math.max(rw / (float) bg.getWidth(), rh / (float) bg.getHeight());
        float dw = bg.getWidth() * scale;
        float dh = bg.getHeight() * scale;
        float dx = (rw - dw) / 2f - (vl[0] - rl[0]);
        float dy = (rh - dh) / 2f - (vl[1] - rl[1]);
        canvas.drawBitmap(bg, null, new RectF(dx, dy, dx + dw, dy + dh), paint);
    }
}
