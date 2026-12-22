package study.ilmai.mobile;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import static study.ilmai.mobile.Race.*;

/** Native race controls and perspective renderer. Distances are metres and speeds are metres per second. */
final class OceanRun extends View {
    private final MainActivity a;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] colors={0xffffb335,0xff78e6ed,0xffaf87ff,0xff36dba8,0xffeaeaff};
    private final Redline garage;
    private final Race r;
    private final boolean arrows,haptic;
    private boolean running;
    private android.media.SoundPool sounds;
    private int motor,engine,coin,hit,finish,boost;
    private void loadSounds(){
        if(garage.get("mute")!=0)return;
        sounds=new android.media.SoundPool.Builder().setMaxStreams(5)
            .setAudioAttributes(new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_GAME).build()).build();
        motor=sounds.load(a,R.raw.race_motor,1);
        coin=sounds.load(a,R.raw.race_pickup,1);
        hit=sounds.load(a,R.raw.race_collision,1);
        boost=sounds.load(a,R.raw.race_boost,1);
        finish=sounds.load(a,R.raw.race_finish,1);
    }
    private void silence(){
        if(sounds!=null)sounds.autoPause();
        if(engine!=0){sounds.stop(engine);engine=0;}
    }
    @Override protected void onDetachedFromWindow(){
        running=false;
        if(sounds!=null){sounds.release();sounds=null;engine=0;}
        super.onDetachedFromWindow();
    }
    private long previous;
    private Shader sky;
    private TextView pause;
    OceanRun(MainActivity host,Redline garage,Race r){
        super(host);a=host;this.garage=garage;this.r=r;
        arrows=garage.get("steering")==1;haptic=garage.get("haptic")==1;
    }
    void open(){
        a.page(MODES[r.mode],REGION[r.track]+"   /   "+name(r.car)+"   ·   "+LENGTH[r.track]+" m");
        boolean extra=arrows||r.manual;
        a.body.addView(this,-1,Math.max(a.dp(200),a.getResources().getDisplayMetrics().heightPixels-a.dp(extra?425:365)));
        LinearLayout controls=a.rowLayout();
        a.put(controls);
        hold(controls,"Brake");hold(controls,"Drift");
        pause=a.button("START",()->{
            if(r.finished){a.replace(()->garage.race(r.mode,r.track,r.difficulty));return;}
            running=!running;
            if(!running)silence();
            previous=0;
            pause.setText(running?"PAUSE":"RESUME");
            invalidate();
        },true);
        a.flex(controls,pause);
        hold(controls,"Nitro");
        if(extra){
            LinearLayout wheel=a.rowLayout();
            if(arrows)hold(wheel,"Left");
            if(r.manual)hold(wheel,"Gas");
            if(arrows)hold(wheel,"Right");
            a.put(wheel);
        }
        a.note((arrows?"Hold Left or Right to steer.":"Drag to steer.")+" Hold drift while turning. Collect coins, cyan charges and gold ramps.");
        loadSounds();
        a.release=()->{running=false;silence();};
    }
    private void hold(LinearLayout controls,String label){
        TextView button=a.button(label,()->{},false);
        a.pad(button,2,8);
        button.setOnTouchListener((v,e)->{
            v.getParent().requestDisallowInterceptTouchEvent(true);
            boolean pressed=e.getActionMasked()==MotionEvent.ACTION_DOWN || e.getActionMasked()==MotionEvent.ACTION_MOVE;
            switch(label){
                case "Nitro":r.boost=pressed;break;
                case "Drift":r.sliding=pressed;break;
                case "Brake":r.brake=pressed;break;
                case "Gas":r.gas=pressed;break;
                case "Left":r.target=pressed?-.85f:0;break;
                case "Right":r.target=pressed?.85f:0;break;
            }
            v.setPressed(pressed);
            return true;
        });
        a.flex(controls,button);
    }
    @Override public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(!focus)silence();
        if(!focus&&running){running=r.brake=r.boost=r.gas=r.sliding=false;pause.setText("RESUME");invalidate();}
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        getParent().requestDisallowInterceptTouchEvent(true);
        if(running&&!arrows)r.target=Math.max(-1,Math.min(1,(event.getX()/getWidth()-.5f)*2.5f));
        return true;
    }
    private void advance(float dt){
        float before=r.impact;
        int coins=r.coins;
        boolean turbo=r.turbo;
        r.step(dt);
        if(sounds!=null){
            float pitch=Math.min(2f,.65f+1.1f*r.speed/r.maxSpeed+(r.turbo?.23f:0));
            if(engine==0)engine=sounds.play(motor,.24f,.24f,2,-1,pitch);
            else sounds.setRate(engine,pitch);
            if(r.coins>coins)sounds.play(coin,.65f,.65f,1,0,1);
            if(r.impact>before)sounds.play(hit,.7f,.7f,1,0,1);
            if(r.turbo&&!turbo)sounds.play(boost,.45f,.45f,1,0,1);
            if(r.finished){
                silence();
                sounds.play(finish,.65f,.65f,1,0,r.success()?1f:.65f);
            }
        }
        if(haptic&&r.impact>before)performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if(r.finished){
            running=false;
            pause.setText(r.mode==7||r.mode==12?"NEXT":"RETRY");
            post(()->{
                if(!isAttachedToWindow())return;
                garage.result(r);
                a.scroll.post(()->{if(isAttachedToWindow())a.scroll.fullScroll(FOCUS_DOWN);});
            });
        }
    }
    private void box(Canvas c,int color,float x,float y,float w,float h){
        paint.setColor(color);c.drawRect(x,y,x+w,y+h,paint);
    }
    private void car(Canvas c,float x,float y,float width,int color){
        c.save();c.translate(x,y);c.scale(width/100,width/100);
        paint.setColor(0x87031b2d);c.drawOval(-58,-8,58,6,paint);
        if(r.turbo&&width==70){
            for(int side=-1;side<=1;side+=2){
                paint.setColor(0xaa31dcfd);
                c.drawOval(side*30-6,-8,side*30+6,14+7*(float)Math.sin(r.time*50),paint);
                paint.setColor(0xffebffff);c.drawOval(side*30-3,-7,side*30+3,9,paint);
            }
        }
        box(c,0xff0d1321,-48,-26,19,26);box(c,0xff0d1321,29,-26,19,26);
        paint.setColor(color);c.drawRoundRect(-39,-58,39,-20,13,13,paint);
        box(c,0xff112441,-32,-51,64,17);
        paint.setColor(color);c.drawRoundRect(-50,-34,50,-6,8,8,paint);
        box(c,0xff142136,-45,-27,90,12);box(c,0xffff524e,-43,-25,32,6);box(c,0xffff524e,11,-25,32,6);
        box(c,0xffffedc7,-9,-20,18,7);
        if(width==70&&r.brake)box(c,0xffff2121,-16,-38,32,4);
        if(width==70&&(r.car%10==5||r.car%10==6||r.car%10==8)){
            box(c,0xff151f2d,-31,-44,4,12);box(c,0xff151f2d,27,-44,4,12);
            box(c,0xff142136,-48,-44,96,5);
        }
        c.restore();
    }
    private void label(Canvas c,String value,float y,float size){
        paint.setColor(Color.WHITE);paint.setTextSize(size);paint.setTextAlign(Paint.Align.CENTER);
        c.drawText(value,180,y,paint);
    }
    @Override protected void onDraw(Canvas c){
        long now=System.nanoTime();
        if(running&&previous!=0)advance(Math.min(.06f,(now-previous)*1e-9f));
        previous=now;
        float distance=r.distance;
        c.scale(getWidth()/360f,getHeight()/480f);
        if(sky==null)sky=new LinearGradient(0,0,0,170,0xff143669,SKY[r.track],Shader.TileMode.CLAMP);
        paint.setShader(sky);c.drawRect(0,0,360,170,paint);paint.setShader(null);
        paint.setColor(0xffffe48f);c.drawCircle(258,124,31,paint);
        for(int i=0;i<22;i++){
            float x=i*19-20-(distance/14)%19;
            float h=10+Math.abs((i*719+r.track*47)%61);
            if(r.track==2||r.track>=5&&r.track<=8){
                box(c,COLOR[r.track],x,170-h,18,h);
                for(int k=1;k<4;k++)box(c,SKY[r.track],x+3,170-h+k*4,9,2);
            }else{
                paint.setColor(COLOR[r.track]);c.drawCircle(x,182,h*.75f,paint);
            }
        }
        box(c,COLOR[r.track],0,170,360,310);
        for(int y=0;y<310;y+=2){
            float depth=(y+1)/235f,w=176*depth,z=distance+32/depth;
            float x=180+curve(z-distance);
            boolean stripe=(int)(z/8)%2==0;
            box(c,stripe?0xffff7558:Color.WHITE,x-w-9*depth,y+170,2*w+18*depth,2);
            box(c,0xff29374d,x-w,y+170,2*w,2);
            if(stripe)for(int side=-1;side<=1;side+=2)box(c,0xffcedcef,x+side*w/3,y+170,3*depth,2);
        }
        for(int i=r.items+5;i>=r.items;i--){
            float gap=r.pickupZ(i)-distance;
            float scale=32/(gap+32);
            float x=180+curve(gap+32)+r.pickupX(i)*165*scale,y=170+235*scale;
            if(r.kind(i)==2)box(c,0xffff9133,x-36*scale,y-14*scale,72*scale,14*scale);
            else{
                paint.setColor(r.kind(i)==1?0xff38ecde:0xffffd645);
                c.drawCircle(x,y-18*scale,13*scale,paint);
            }
        }
        for(int i=r.rivals.length-1;i>=0;i--){
            float gap=r.rivals[i]-distance;
            if(gap<0||gap>700)continue;
            float scale=32/(gap+32);
            car(c,180+curve(gap+32)+r.lane(i)*165*scale,170+235*scale,65*scale,colors[i]);
        }
        float height=r.air>0?(float)Math.sin(r.air*Math.PI/.85)*50:0;
        c.save();
        if(r.sliding)c.rotate(r.position*22,180+r.position*165,385-height);
        car(c,180+r.position*165,405-height,70,r.impact>.8?Color.WHITE:garage.paint(r.car));
        c.restore();
        box(c,0xdd091e38,0,0,360,64);
        label(c,Math.round(r.speed*3.6)+" KM/H      "+r.place()+"/"+r.active()+"      "+Math.round(distance)+" M      "+Math.round(r.time)+" S",26,15);
        box(c,0xff374861,16,42,328,7);box(c,0xff38ecde,16,42,3.28f*r.nitro,7);
        box(c,0xdd091e38,0,440,360,40);
        label(c,r.objective(),465,16);
        if(!running){
            box(c,0xdc091b36,0,187,360,91);
            String result=r.eliminated?"ELIMINATED":r.mode==11?"TRAINING COMPLETE":r.success()?"VICTORY":r.rivals.length==0?"TARGET MISSED":"FINISH   #"+r.place();
            label(c,r.finished?result:r.time>0?"PAUSED":MODES[r.mode],228,24);
            label(c,r.objective(),253,13);
        }else postInvalidateOnAnimation();
    }
    private float curve(float depth){
        return (float)(Math.sin(r.distance*(.007+r.track*.0008)+depth*.009)*60*Math.min(1,(depth-32)/180));
    }
}
