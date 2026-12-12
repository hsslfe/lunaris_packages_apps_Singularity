// SPDX-License-Identifier: Apache-2.0
package org.lunaris.settings.fragments.preview;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.util.HashMap;
import java.util.Map;

/** Small, local samples. No screen capture, audio session, notification or biometric request. */
public final class EffectView extends View {
    static final String OFF = "screen_off_animation";
    static final String VOLUME = "volume_dialog_type";
    static final String UNLOCK = "lockscreen_unlock_animation";
    static final String SYSTEM = "system_animation_style";
    static final String MEDIA = "media_waveform_seekbar";
    static final String PULSE = "pulse_renderer";
    static final String DROP = "lunaris_heads_up_drop_style";
    static final String ISLAND = "heads_up_liquid_island_style";
    static final String POWER = "power_menu_compose_style";
    static final String CHARGE = "charging_animation_style";
    static final String SPEED = "lunaris_screen_off_speed";
    static final String SHUFFLE = "lunaris_screen_off_shuffle";

    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final ValueAnimator clock = ValueAnimator.ofFloat(0f, 1f);
    private final String kind;
    private final int accent;
    private final String message;
    private final Map<String, Object> values = new HashMap<>();
    private int style;
    private float phase;
    private boolean visible;
    private boolean paused;

    public EffectView(Context context, String key) {
        super(context);
        kind = key;
        message = context.getString(com.android.settings.R.string.lunaris_preview_message);
        accent = context.getColor(android.R.color.system_accent1_200);
        setContentDescription(context.getString(com.android.settings.R.string.lunaris_preview_replay));
        setOnClickListener(v -> replay());
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> {
            phase = a.getAnimatedFraction();
            invalidate();
        });
    }

    public void update(int selected, Map<String, ?> options) {
        style = Math.max(0, selected);
        values.clear();
        values.putAll(options);
        replay();
    }

    private int number(String key, int fallback) {
        Object v = values.get(key);
        if (v instanceof Boolean) return (boolean) v ? 1 : 0;
        if (v instanceof Number) return ((Number) v).intValue();
        if (v instanceof String) {
            try { return Integer.parseInt((String) v); }
            catch (NumberFormatException ignored) { }
        }
        return fallback;
    }

    public void pause(boolean stop) {
        paused = stop;
        if (stop) clock.cancel();
        else replay();
    }

    private void replay() {
        clock.cancel();
        if (paused || !visible || !isAttachedToWindow()) return;
        long duration = 1800;
        if (OFF.equals(kind)) {
            int speed = number(SPEED, 0);
            duration = (speed == 1 ? 300 : speed == 2 ? 540 : 400) + 700;
        } else if (DROP.equals(kind)) {
            duration = 1650L * 75 / Math.max(25, number("lunaris_heads_up_drop_speed", 75));
        }
        clock.setDuration(duration);
        clock.setRepeatCount(ValueAnimator.areAnimatorsEnabled() ? 2 : 0);
        if (ValueAnimator.areAnimatorsEnabled()) clock.start();
        else { phase = .43f; invalidate(); }
    }

    @Override public void onVisibilityAggregated(boolean shown) {
        super.onVisibilityAggregated(shown);
        visible = shown;
        if (shown) replay(); else clock.cancel();
    }

    @Override protected void onDetachedFromWindow() {
        clock.cancel();
        visible = false;
        super.onDetachedFromWindow();
    }

    private void ink(int color, float line) {
        pen.setColor(color);
        pen.setStyle(line == 0 ? Paint.Style.FILL : Paint.Style.STROKE);
        pen.setStrokeWidth(line);
        pen.setStrokeCap(Paint.Cap.ROUND);
    }

    private void box(Canvas c, float x, float y, float w, float h, float r, int color) {
        ink(color, 0);
        c.drawRoundRect(x, y, x+w, y+h, r, r, pen);
    }

    private void label(Canvas c, String text, float x, float y, float size) {
        ink(Color.WHITE, 0);
        pen.setTextSize(size);
        pen.setTextAlign(Paint.Align.CENTER);
        c.drawText(text, x, y, pen);
    }

    private static int fade(int color, float opacity) {
        return (color & 0xffffff) | Math.round(255 * clamp(opacity)) << 24;
    }

    private static float clamp(float f) { return Math.max(0, Math.min(1, f)); }
    private static float sin(float f) { return (float) Math.sin(f); }
    private static float cos(float f) { return (float) Math.cos(f); }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (getHeight() == 0 || getWidth() == 0) return;
        int save = c.save();
        float scale = Math.min(getHeight()/200f, getWidth()/170f);
        c.translate(getWidth()/2f, (getHeight()-200*scale)/2f);
        c.scale(scale, scale);
        float half = getWidth() / (2 * scale) - 6;
        switch (kind) {
            case DROP: case ISLAND: notification(c, half); break;
            case MEDIA: case PULSE: waveform(c, half); break;
            case VOLUME: volume(c, half); break;
            default:
                box(c,-46,3,92,194,13,0xff65656c);
                box(c,-44,5,88,190,11,Color.BLACK);
                box(c,46,73,2,21,1,0xff85858a);
                path.rewind();
                path.addRoundRect(-44,5,44,195,11,11,Path.Direction.CW);
                c.clipPath(path);
                switch (kind) {
                    case OFF: screenOff(c); break;
                    case UNLOCK: unlock(c); break;
                    case POWER: power(c); break;
                    case CHARGE: charge(c); break;
                    case SYSTEM: transition(c); break;
                }
                ink(0xff63636a,0);
                c.drawCircle(0,11,2,pen);
        }
        c.restoreToCount(save);
    }

    private void notification(Canvas c, float w) {
        boolean drop = DROP.equals(kind);
        int origin = number("lunaris_heads_up_drop_origin", 0);
        float x = !drop ? 0 : origin == 3 ? -w*.7f : origin == 5 ? w*.7f :
                origin == 6 ? (number("lunaris_heads_up_drop_custom_x",50)-50)*w*.018f : 0;
        ink(0xff54545e,3);
        c.drawRoundRect(-w,12,w,260,40,40,pen);
        ink(0xff373740,0);
        c.drawCircle(x,35,10,pen);
        ink(Color.BLACK,0);
        c.drawCircle(x,35,7,pen);
        float t = clamp(phase*4);
        if (drop && number("lunaris_heads_up_drop_exit",1) != 0 && phase < 1)
            t = Math.min(t,clamp((1-phase)*5));
        t = t*t*(3-2*t);
        float y = 35+t*(drop ? 82+number("lunaris_heads_up_drop_offset_y",0)
                : 62+number("heads_up_liquid_island_vertical_offset",0)*.6f);
        float b = Math.min(126,w*.84f);
        float center = x*(1-t);
        if (drop) {
            path.rewind();
            path.moveTo(x-8,35);
            path.cubicTo(x-2,55,center-4,y-35,center-36,y-20);
            path.lineTo(center+36,y-20);
            path.cubicTo(center+4,y-35,x+2,55,x+8,35);
            path.close();
            ink(fade(accent, t*.8f),0);
            c.drawPath(path,pen);
        }
        c.translate(center,y);
        c.scale(t,t);
        int fill = drop ? (style==0 ? 0xff292632 : style==1 ? 0xff584673 : 0xff494d5f)
                : (style==0 ? 0xff45495a : style==1 ? 0xff17171b : 0xff285788);
        box(c,-b,-25,2*b,50,25,fill);
        ink(fade(Color.WHITE,style==1 && !drop ? .12f : .5f),1.3f);
        c.drawRoundRect(-b,-25,b,25,25,25,pen);
        if (drop && style==1) c.drawLine(-b*.65f,-20,b*.65f,-20,pen);
        label(c,message,
                0,6,Math.min(19,b/5));
    }

    private void waveform(Canvas c, float w) {
        boolean pulse = PULSE.equals(kind);
        if (pulse) {
            ink(0xff525259,3);
            c.drawRoundRect(-w,-60,w,185,38,38,pen);
            box(c,-w*.27f,160,w*.54f,5,3,Color.WHITE);
        }
        w *= .8f;
        int n = pulse ? Math.max(8,Math.min(64,number("pulse_bar_count",32))) : 96;
        float base = pulse ? 108 : 100;
        float end = pulse ? w : w*.35f;
        float dx = (end+w)/n;
        int color = accent;
        if (pulse && "custom".equals(values.get("pulse_color")))
            color = number("pulse_custom_color",accent);
        if (!pulse) {
            box(c,-w,97,2*w,6,3,0xff46464c);
            if (number("media_squiggle_animation",1)==0) {
                box(c,-w,97,w+end,6,3,color);
                return;
            }
        }
        path.rewind();
        for (int i=0;i<=n;i++) {
            float x = -w+i*dx;
            float wave = sin(i*18f/n-phase*12.566f);
            float h = pulse ? (4+Math.abs(wave)*28)*number("pulse_height_multiplier",100)/100f
                    : 10*wave*(1+style*.09f);
            if (pulse && "lavalamp".equals(values.get("pulse_color")))
                color = Color.rgb(160+(int)(60*sin(i*.11f+phase*6.28f)),160,245);
            if ((pulse && style!=4 && style!=8) || (!pulse && style==8)) {
                h = Math.abs(h);
                ink(style==1 ? fade(color,h/36) : color,dx*.58f);
                if (number("pulse_rounded_bars",0)==0) pen.setStrokeCap(Paint.Cap.BUTT);
                if (style==3 || style==6) {
                    for (float j=0;j<h*2;j+=9) c.drawLine(x,base+h-j,x,base+h-j-4,pen);
                } else if (style==5 || style==7 || style==9) {
                    ink(color,0);
                    c.drawCircle(x,base+(i%2==0 ? h : -h),dx*.32f,pen);
                    if (style!=9) c.drawCircle(x,base-h*(style==5 ? .45f : 1.4f),dx*.18f,pen);
                } else {
                    if (style==2) {
                        ink(fade(color,.23f),dx);
                        c.drawLine(x,base-h,x,base+h,pen);
                        ink(color,dx*.52f);
                    }
                    c.drawLine(x,base-h,x,base+h,pen);
                }
            } else {
                float y = base+(pulse ? wave*(style==4 ? 12 : h) : h);
                if (i==0) path.moveTo(x,y); else path.lineTo(x,y);
            }
        }
        if (!pulse && (style==2 || style==6)) {
            ink(fade(color,.22f),15);
            c.drawPath(path,pen);
        }
        ink(color,pulse ? 4 : 6);
        c.drawPath(path,pen);
        if (!pulse) {
            ink(color,0);
            c.drawCircle(end,base,10,pen);
        }
    }

    private void volume(Canvas c, float half) {
        float r = style==0 ? 29 : style==1 ? 32 : 21;
        float level = 75+22*sin(phase*6.283f);
        float x = number("volume_panel_on_left",0)==1 ? -half*.38f : 0;
        c.translate(x,(number("volume_panel_vertical_position",50)-50)*.31f);
        box(c,-r,17,2*r,166,r,0xff2c2a32);
        box(c,-r+3,180-level,2*r-6,level,r-3,accent);
        if (style==2) box(c,-r+2,176-level,2*r-4,7,3,Color.WHITE);
        for (int i=-1;i<=1;i++) box(c,i*8-2,37,4,4,2,Color.WHITE);
        ink(0xff292334,3);
        c.drawLine(-9,148,-9,156,pen);
        c.drawLine(-6,148,1,142,pen);
        c.drawLine(-6,156,1,162,pen);
        c.drawLine(1,142,1,162,pen);
        c.drawArc(-7,144,10,160,-48,96,false,pen);
        if (style==0) box(c,r+5,60,10,80,5,accent);
    }

    private void unlock(Canvas c) {
        // Veux uses the side power key. Keep the wave origin on the edge.
        box(c,40,73,5,21,2,accent);
        for (int i=0;i<5;i++) {
            float t = (phase+i*.2f)%1;
            int color = style==4 ? Color.rgb(150+(int)(90*cos(t*6)),170,210+(int)(42*sin(t*6))) : accent;
            ink(fade(color,(1-t)*(style==0 ? .4f : .95f)),style==2 ? 8 : style>=3 ? 4 : 1.5f);
            c.drawCircle(44,84,t*(style==0 ? 38 : 108),pen);
        }
    }

    private void transition(Canvas c) {
        float t = sin(phase*3.14159f);
        if (style==4) t += .12f*sin(t*10);
        float x = style==3 ? (1-t)*86 : 0;
        float y = style==1 ? (1-t)*110 : 0;
        float r = style==2 ? t : .58f+.42f*t;
        c.translate(x,100+y);
        c.scale(r,r);
        box(c,-39,-78,78,156,9,fade(accent,t));
        box(c,-30,-65,42,5,2,fade(Color.BLACK,t*.42f));
    }

    private void power(Canvas c) {
        float t = clamp(phase*4);
        c.translate(0,100);
        c.scale(.7f+t*.3f,.7f+t*.3f);
        if (style==2) {
            box(c,-12,-44,24,88,12,0xff37363f);
            box(c,-10,-10,20,20,10,accent);
            return;
        }
        int count = 2+number("actions",2);
        for (int i=0;i<count;i++) {
            float x = style==0 ? 0 : (i%2)*34-17;
            float y = style==0 ? (i-(count-1)*.5f)*17 : 32*(i/2)-16*((count-1)/2);
            box(c,x-(style==0 ? 30 : 14),y-(style==0 ? 7 : 14),
                    style==0 ? 60 : 28,style==0 ? 14 : 28,7,i==0 ? 0xff9f444e : 0xff49455c);
            label(c,i==0 ? "⏻" : i==1 ? "↻" : "•",x,y+4,11);
        }
    }

    private void charge(Canvas c) {
        c.translate(0,100);
        int color = style%2==0 ? 0xff7df3cd : accent;
        float strength = number("charging_glow_intensity",80)/100f;
        int arcs = Math.max(1,Math.min(6,number("charging_arc_count",3)));
        ink(fade(color,.38f),1);
        c.drawCircle(0,0,33,pen);
        for (int i=0;i<arcs;i++) {
            ink(fade(color,.4f+.6f*strength),style==3 ? 3 : 1.5f);
            c.drawArc(-34,-34,34,34,phase*360+360f*i/arcs,210f/arcs,false,pen);
        }
        for (int i=0;i<40;i++) {
            float t = (phase+i*.137f)%1;
            float a = i*2.4f+phase*6.28f;
            float x = 37*sin(a), y = 37*cos(a);
            ink(fade(color,(1-t)*number("charging_ripple_opacity",100)/100f),0);
            switch (style) {
                case 0: c.drawCircle(34*sin(i*7f),88-t*56,1+i%3,pen); break;
                case 1: c.drawCircle(x*(1+t*.3f),y*(1+t*.7f),1.4f,pen); break;
                case 2: c.drawLine(x,y,x*1.2f,y*2,pen); break;
                case 3: c.drawCircle(x+3*sin(5*a),y+3*cos(5*a),2,pen); break;
                case 4: c.drawLine(x,y,x+3,y-4,pen); break;
                case 5: c.drawCircle(x*t,y*t,4*t,pen); break;
                case 6: c.drawRect(i%10*8-38,t*160-80,i%10*8-36,t*160-75,pen); break;
                case 7: c.drawLine(x,y,37*sin(a+2),37*cos(a+2),pen); break;
                case 8: c.drawCircle(x*sin(t*3),82-t*150,2,pen); break;
                case 9: c.drawLine(i%8*10-35,88-t*55,i%8*10-35,78-t*55,pen); break;
            }
        }
        label(c,"82%",0,5,16);
    }

    private void screenOff(Canvas c) {
        float ms = phase * clock.getDuration();
        float t = clamp((ms-300)/(clock.getDuration()-700f));
        if (phase==1) t=0;
        if (t>=1) return;
        c.translate(0,100);
        if (style==1) c.scale(1-clamp((t-.75f)*4),1-clamp(t*1.3f));
        if (style==2) c.scale(1-t,1-t);
        if (style==3) {
            path.rewind();
            path.addCircle(0,0,108*(1-t),Path.Direction.CW);
            c.clipPath(path);
        }
        if (style==5) c.clipRect(-44,-96*(1-t),44,96*(1-t));
        if (style==14) { c.translate(0,190*t); c.rotate(-35*t); }
        if (style==12) c.drawColor(fade(Color.WHITE,.48f*sin(t*3.14f)));
        for (int i=0;i<40;i++) {
            float x = (i%5-2)*16, y=(i/5-3.5f)*19;
            float r = 5;
            int color = accent;
            switch (style) {
                case 4: color = Color.rgb(200,190+(int)(10*t),255-(int)(55*t)); break;
                case 6:
                    float a=t*5;
                    float dx=(x*cos(a)-y*sin(a))*(1-t);
                    y=(x*sin(a)+y*cos(a))*(1-t); x=dx; break;
                case 7: if (y>85-180*t+10*sin(i)) continue;
                    if (y>68-180*t) color=0xffff7537; break;
                case 8: x+=70*t*sin(i); y-=110*t; r*=1-t; break;
                case 9: x*=1+2*t; y+=140*t*t+30*t*cos(i); break;
                case 10: color=0xff5effef; r*=1-t*.8f; break;
                case 11: r*=clamp(1-t*2+i/40f); break;
                case 13: color=Color.rgb(255,210-(int)(170*t),35); break;
                case 15: y+=18*t*sin(x*.1f+y*.1f-t*10); break;
            }
            ink(fade(color,style==0 || style==4 || style==13 || style==15 ? 1-t : 1),0);
            c.drawCircle(x,y,r,pen);
        }
        if (style==1) box(c,-43,-2,86,4,1,Color.WHITE);
    }
}
