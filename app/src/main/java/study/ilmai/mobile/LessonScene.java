package study.ilmai.mobile;

import android.graphics.Color;
import android.opengl.GLSurfaceView;
import android.view.MotionEvent;
import android.widget.TextView;
import java.nio.*;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;
import static java.lang.Math.*;

/** Interactive, schematic models. Planet radii and distances are deliberately exaggerated. */
final class LessonScene extends GLSurfaceView implements GLSurfaceView.Renderer {
    private final MainActivity a;
    private final boolean plants;
    private volatile float yaw=15,pitch=12;
    private float x,y,span;
    private volatile float zoom=1;
    private volatile boolean playing;
    private long lastFrame;
    private float seconds;
    private static final float[] YEARS={1,.241f,.615f,1,1.881f,11.86f,29.46f,84.01f,164.8f};
    private final Runnable ticker=new Runnable(){
        public void run(){
            if(!playing||!isAttachedToWindow())return;
            if(a.active&&isShown())requestRender();
            postDelayed(this,40);
        }
    };
    void playback(){
        TextView control=a.button("Play simulation",()->{},false);
        control.setOnClickListener(v->{
            playing=!playing;
            control.setText(playing?"Pause simulation":"Play simulation");
            removeCallbacks(ticker);
            if(playing)post(ticker);
        });
        a.put(control);
    }
    void close(){
        playing=false;removeCallbacks(ticker);
        onPause();
    }
    private volatile int focus;
    private FloatBuffer sphere,ring;
    private static final int[] colors={0xffffbb41,0xff9e9284,0xffffda85,0xff439ae5,0xffff6645,0xffeeae7a,0xffffda98,0xff72e6de,0xff5377ff};
    static final String[] planets={"Sun","Mercury","Venus","Earth","Mars","Jupiter","Saturn","Uranus","Neptune"};
    private static final String[] facts={
        "Hydrogen fusion in the Sun releases the energy that reaches Earth.",
        "The closest planet to the Sun completes an orbit in 88 Earth days.",
        "A dense carbon dioxide atmosphere traps heat on the hottest planet.",
        "Liquid water covers about 71% of Earth's surface.",
        "Iron oxides in the surface dust give Mars its red colour.",
        "The largest planet has a persistent storm called the Great Red Spot.",
        "Its rings are made mostly of pieces of ice.",
        "Uranus rotates almost on its side.",
        "The outermost planet takes about 165 Earth years to orbit the Sun."
    };
    private static final String[] parts={"Roots","Stem","Leaves","Flower"};
    private static final String[] functions={
        "Root hairs increase the surface area for absorbing water and minerals.",
        "Xylem carries water and minerals. Phloem distributes sugars.",
        "Chloroplasts use light to make sugars from water and carbon dioxide.",
        "Pollen carries male reproductive cells. After fertilisation, ovules develop into seeds."
    };

    LessonScene(MainActivity host,boolean plants){
        super(host);this.a=host;this.plants=plants;
        setRenderer(this);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
    }
    void open(){open(0);}
    void open(int selected){
        a.page(plants?"Flowering plant":"Solar system","Drag to rotate · schematic model");
        a.body.addView(this,-1,min(a.dp(370),a.getResources().getDisplayMetrics().widthPixels-a.dp(40)));
        String[] labels=plants?parts:planets;
        String[] notes=plants?functions:facts;
        TextView title=a.text(labels[0],20,a.ink,true),detail=a.text(notes[0],15,a.muted,false);
        a.put(title);a.put(detail);
        java.util.function.IntConsumer select=i->{
            focus=(i+labels.length)%labels.length;
            title.setText(labels[focus]);detail.setText(notes[focus]);requestRender();
        };
        select.accept(selected);
        a.pair("Previous",()->select.accept(focus-1),"Next",()->select.accept(focus+1));
        if(!plants)playback();
        a.link("Reset view",()->{pitch=12;yaw=15;zoom=1;queueEvent(()->seconds=0);requestRender();});
        if(!plants)a.note("Planet sizes and orbits are not to scale. The white marker shows the selected body.");
        a.release=this::close;
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        getParent().requestDisallowInterceptTouchEvent(true);
        if(e.getPointerCount()>1){
            float d=(float)hypot(e.getX(0)-e.getX(1),e.getY(0)-e.getY(1));
            if(span>1&&e.getActionMasked()==MotionEvent.ACTION_MOVE){
                zoom=max(.55f,min(3f,zoom*d/span));requestRender();
            }
            span=d;
            if(e.getActionMasked()==MotionEvent.ACTION_POINTER_UP){
                int i=e.getActionIndex()==0?1:0;x=e.getX(i);y=e.getY(i);span=0;
            }
            return true;
        }
        span=0;
        if(e.getActionMasked()==MotionEvent.ACTION_MOVE){
            yaw+=(e.getX()-x)*.45f;
            pitch=max(-85,min(85,pitch+(e.getY()-y)*.45f));
            requestRender();
        }
        x=e.getX();y=e.getY();return true;
    }
    private static FloatBuffer floats(int length){
        return ByteBuffer.allocateDirect(length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }
    @Override public void onSurfaceCreated(GL10 g,EGLConfig config){
        sphere=floats(16*33*2*3);
        for(int lat=0;lat<16;lat++)for(int lon=0;lon<=32;lon++)for(int k=0;k<2;k++){
            double u=lon*PI/16,v=(lat+k-8)*PI/16;
            sphere.put((float)(cos(v)*cos(u))).put((float)sin(v)).put((float)(cos(v)*sin(u)));
        }
        sphere.position(0);
        ring=floats(96*3);
        for(int i=0;i<96;i++)ring.put((float)cos(i*PI/48)).put(0).put((float)sin(i*PI/48));
        ring.position(0);
        g.glClearColor(.025f,.063f,.126f,1);
        g.glEnable(GL10.GL_DEPTH_TEST);
        g.glEnableClientState(GL10.GL_VERTEX_ARRAY);
        g.glEnable(GL10.GL_NORMALIZE);
        g.glEnable(GL10.GL_COLOR_MATERIAL);
        g.glEnable(GL10.GL_LIGHT0);
        g.glLightfv(GL10.GL_LIGHT0,GL10.GL_POSITION,new float[]{-2,3,4,0},0);
        g.glLightModelfv(GL10.GL_LIGHT_MODEL_AMBIENT,new float[]{.35f,.35f,.42f,1},0);
    }
    @Override public void onSurfaceChanged(GL10 g,int w,int h){
        g.glViewport(0,0,w,h);
        float ratio=w/(float)max(1,h),dx=max(1,ratio)*5,dy=max(1,1/ratio)*5;
        g.glMatrixMode(GL10.GL_PROJECTION);g.glLoadIdentity();
        g.glOrthof(-dx,dx,-dy,dy,-10,10);
        g.glMatrixMode(GL10.GL_MODELVIEW);
    }
    private void color(GL10 g,int c){g.glColor4f(Color.red(c)/255f,Color.green(c)/255f,Color.blue(c)/255f,1);}
    private void oval(GL10 g,int c,float x,float y,float w,float h,float d,float angle){
        g.glPushMatrix();
        g.glTranslatef(x,y,0);g.glRotatef(angle,0,0,1);g.glScalef(w,h,d);
        g.glEnable(GL10.GL_LIGHTING);g.glEnableClientState(GL10.GL_NORMAL_ARRAY);
        color(g,c);
        g.glVertexPointer(3,GL10.GL_FLOAT,0,sphere);
        g.glNormalPointer(GL10.GL_FLOAT,0,sphere);
        g.glDrawArrays(GL10.GL_TRIANGLE_STRIP,0,16*66);
        g.glPopMatrix();
    }
    private void orbit(GL10 g,float radius,int c){
        g.glPushMatrix();g.glScalef(radius,radius,radius);
        g.glDisable(GL10.GL_LIGHTING);g.glDisableClientState(GL10.GL_NORMAL_ARRAY);
        color(g,c);g.glVertexPointer(3,GL10.GL_FLOAT,0,ring);g.glDrawArrays(GL10.GL_LINE_LOOP,0,96);
        g.glPopMatrix();
    }
    private int experiment=-1,tint;
    private float amount,secondary;
    private static final float[] BANDS={7.8f,5.8f,4.8f,3.6f};
    private static final int[] DYES={0xfff59e0b,0xffeab308,0xff0f766e,0xff65a30d};
    void model(int mode,float v,float w,int color){
        queueEvent(()->{experiment=mode;amount=v;secondary=w;tint=color;});
        requestRender();
    }
    private void lab(GL10 g){
        float v=amount;
        switch(experiment){
            case 0:
                oval(g,secondary==5?0xff3b4458:0xffffcf5a,-1.1f-.62f*secondary,0,.55f,.55f,.55f,0);
                oval(g,tint,1,-2,.11f,2,.11f,0);
                for(int i=0;i<7;i++)oval(g,tint,1+(i%2==0?.46f:-.46f),-3.5f+.49f*i,.73f,.19f,.22f,i%2==0?30:-30);
                for(int i=0;i<v;i++)oval(g,0xffa9ebff,1+.65f*(float)sin(4*i),.25f+(3.8f*i/v+seconds*.72f)%3.8f,.068f,.068f,.068f,0);
                break;
            case 1:
                oval(g,0xffb8d7e2,0,0,3.7f,4,.18f,0);
                g.glTranslatef(0,0,.3f);
                oval(g,tint,0,0,1.85f,3.42f,.15f,-27);
                g.glTranslatef(0,0,.17f);
                oval(g,0xff8d9d69,0,0,.04f,3.7f,.04f,-27);
                break;
            case 2:
                for(int i=0;i<5;i++)oval(g,Labs.COLORS[i],(i-2)*1.5f,0,.72f,.5f,.4f,0);
                for(int i=0;i<v;i++)oval(g,0xfffbfaf0,(secondary-2)*1.5f+.68f*(float)cos(i*7),((i%2==0)?1:-1)*(.8f+i*.024f),.045f,.09f,.045f,i*37);
                break;
            case 3:
                oval(g,0xffe7e5c8,0,0,2.2f,4.8f,.1f,0);
                g.glTranslatef(0,0,.15f);
                oval(g,0xff4689bd,0,-3.6f+7.2f*v,1.2f,.05f,.05f,0);
                for(int i=0;i<4;i++)oval(g,DYES[i],0,-3.6f+BANDS[i]*.9f*v,1.24f,.13f,.12f,0);
                break;
            case 4:
                oval(g,tint,0,0,1.8f,3.3f,.4f,32);
                g.glTranslatef(0,0,.6f);
                for(int i=0;i<v;i++)oval(g,0xfffcdd76,1.4f*(float)sin(i*2.2),-2+(i%10)*.42f,.13f,.13f,.13f,0);
                break;
            case 10:case 11:case 15:{
                float radius=experiment==10?1.65f+v/14400f:experiment==11?3.9f*v/max(100f,v):.95f+v*.006f;
                float size=experiment==10?1.35f:experiment==15?.25f+secondary*.001f:min(.3f,radius*.35f);
                oval(g,experiment==10?0xff258bfa:0xffffb949,0,0,size,size,size,0);
                g.glRotatef(30,1,0,0);
                orbit(g,radius,0xff91c7ed);
                if(experiment==11){
                    float earth=390f/max(100f,v);
                    double au=v/100.,fraction=(seconds%12)/12.;
                    double sweep=2*PI*LabPhysics.transferDays(au)/365.256;
                    orbit(g,earth,0xff59bdff);
                    for(int planet=0;planet<2;planet++){
                        double angle=planet==0?sweep*fraction:PI+sweep*(fraction-1)/pow(au,1.5);
                        float distance=planet==0?earth:radius;
                        float scale=min(.13f,distance*.24f);
                        g.glPushMatrix();
                        g.glTranslatef(-distance*(float)cos(angle),0,distance*(float)sin(angle));
                        oval(g,planet==0?0xff4fbafa:0xffff8c60,0,0,scale,scale,scale,0);
                        g.glPopMatrix();
                    }
                    g.glPushMatrix();g.glTranslatef((radius-earth)/2,0,0);
                    g.glScalef((radius+earth)/2,1,(float)sqrt(earth*radius));
                    orbit(g,1,0xffffe9af);g.glPopMatrix();
                    double phase=LabPhysics.transferAngle(au,fraction);
                    g.glTranslatef((radius-earth)/2-(radius+earth)/2*(float)cos(phase),0,(float)(sqrt(radius*earth)*sin(phase)));
                }else{
                    double period=experiment==10?LabPhysics.minutes(v)/10:12*pow(v/100.,1.5);
                    g.glRotatef((float)(360*seconds/period),0,1,0);
                    g.glTranslatef(radius,0,0);
                }
                float marker=experiment==11?.06f:.2f;
                oval(g,0xff6fe5ac,0,0,marker,marker,marker,0);
                break;
            }
            case 12:
                oval(g,0xffd8eaff,0,1,.84f,2.7f,.84f,0);
                oval(g,0xff527ecc,0,-.7f,.97f,1,.97f,0);
                oval(g,0xffff8625,0,-1.6f-secondary/450,.53f,.4f+secondary/380,.53f,0);
                g.glTranslatef(0,0,.83f);
                oval(g,0xff1b4060,0,1,.45f,.45f,.14f,0);
                break;
            case 13:
                oval(g,0xff8fd0fa,0,-1.2f,3,.36f,.36f,0);
                oval(g,0xffffae5e,0,1.2f,3/(float)LabPhysics.gamma(v/100.),.36f,.36f,0);
                break;
            case 14:
                float radius=.4f+v/45;
                oval(g,0xff010206,0,0,radius,radius,radius,0);
                g.glRotatef(15,1,0,0);
                for(int j=0;j<35;j++)orbit(g,radius*1.1f+j*.039f,j%3==0?0xfffecc78:0xffbf5318);
                break;
            case 16:
                float blur=min(1.8f,secondary/v*.09f);
                for(int i=-1;i<=1;i+=2){
                    oval(g,0xffffeecd,i,0,.13f,.13f,.13f,0);
                    g.glPushMatrix();g.glTranslatef(i,0,0);g.glRotatef(90,1,0,0);
                    for(int j=1;j<=4;j++)orbit(g,blur*j*.5f,0xff6493bc);
                    g.glPopMatrix();
                }
                break;
            case 17: galaxy(g);break;
            case 18: fabric(g);break;
        }
    }
    private FloatBuffer stars,grid;
    private float gridMass;
    private void galaxy(GL10 g){
        if(stars==null){
            stars=floats(4800*3);
            java.util.Random random=new java.util.Random(42);
            for(int i=0;i<4800;i++){
                double r=.12+4.35*Math.pow(random.nextDouble(),1.35);
                double angle=(i%4)*PI/2+2.5*log(1+r)+random.nextGaussian()*(.12+.21/r);
                stars.put((float)(r*cos(angle))).put((float)(random.nextGaussian()*.105)).put((float)(r*sin(angle)));
            }
            stars.rewind();
        }
        g.glRotatef(22,1,0,0);
        g.glDisable(GL10.GL_LIGHTING);g.glDisableClientState(GL10.GL_NORMAL_ARRAY);
        g.glVertexPointer(3,GL10.GL_FLOAT,0,stars);
        color(g,0xff7295e8);g.glPointSize(2);g.glDrawArrays(GL10.GL_POINTS,0,3600);
        color(g,0xffcdf4ff);g.glPointSize(3);g.glDrawArrays(GL10.GL_POINTS,3600,900);
        color(g,0xffffd5a0);g.glPointSize(4);g.glDrawArrays(GL10.GL_POINTS,4500,300);
        oval(g,0xffffc97a,0,0,.35f,.21f,.35f,0);
        float r=.085f*amount;
        orbit(g,r,0xffffdf8d);
        g.glRotatef((float)(seconds*35*sqrt(secondary/100)*pow(10/amount,1.5)),0,1,0);
        oval(g,0xffffa52d,r,0,.115f,.115f,.115f,0);
    }
    private float depth(float r){
        return (float)(.6-.55*sqrt(amount)/(1+r*r*2.5));
    }
    private void fabric(GL10 g){
        // Two perpendicular sets of lines share the same radial height function.
        int n=49;
        if(grid==null)grid=floats(2*n*n*3);
        if(gridMass!=amount){
            gridMass=amount;grid.clear();
            for(int axis=0;axis<2;axis++)for(int i=-24;i<=24;i++)for(int j=-24;j<=24;j++){
                float x=i/6f,z=j/6f;
                grid.put(axis==0?x:z).put(depth((float)hypot(x,z))).put(axis==0?z:x);
            }
            grid.rewind();
        }
        g.glDisable(GL10.GL_LIGHTING);g.glDisableClientState(GL10.GL_NORMAL_ARRAY);
        g.glVertexPointer(3,GL10.GL_FLOAT,0,grid);
        for(int i=0;i<n*2;i++){
            color(g,i%n%6==0?0xff59ccd2:0xff285880);
            g.glDrawArrays(GL10.GL_LINE_STRIP,i*n,n);
        }
        float size=.15f+.03f*(float)sqrt(amount);
        oval(g,0xffffbf51,0,depth(0)+size,size,size,size,0);
        float r=secondary/10f;
        g.glTranslatef(0,depth(r)+.045f,0);
        orbit(g,r,0xfff1d892);
        g.glRotatef((float)(seconds*21*sqrt(amount/(r*r*r))),0,1,0);
        oval(g,0xff57afff,r,.09f,.135f,.135f,.135f,0);
    }
    @Override public void onDrawFrame(GL10 g){
        g.glClear(GL10.GL_COLOR_BUFFER_BIT|GL10.GL_DEPTH_BUFFER_BIT);g.glLoadIdentity();
        long now=System.nanoTime();
        if(playing&&lastFrame!=0)seconds+=min(.1f,(now-lastFrame)*1e-9f);
        lastFrame=now;
        g.glScalef(zoom,zoom,zoom);
        g.glRotatef(pitch+(plants?0:28),1,0,0);g.glRotatef(yaw,0,1,0);
        if(experiment>=0){lab(g);return;}
        if(plants){
            int highlight=0xffffdc58;
            oval(g,focus==1?highlight:0xff3dae6c,0,.45f,.14f,2.85f,.14f,0);
            for(int i=0;i<7;i++){
                g.glRotatef(137.5f,0,1,0);
                oval(g,focus==0?highlight:0xffbf8b55,.55f,-3.15f,.095f,1.22f,.1f,31);
                oval(g,focus==2?highlight:0xff49ce85,.93f,i*.51f-1.48f,1.23f,.39f,.1f,22);
            }
            g.glTranslatef(0,3,0);
            for(int i=0;i<9;i++){
                g.glRotatef(40,0,1,0);
                oval(g,focus==3?highlight:0xffed6894,.78f,.18f,.87f,.17f,.42f,20);
            }
            oval(g,0xffffa42b,0,.3f,.55f,.36f,.55f,0);
        }else{
            for(int i=0;i<9;i++){
                float r=i==0?.51f:i<5?.155f:i==5?.32f:.235f;
                float distance=i==0?0:.55f+i*.49f;
                if(i>0)orbit(g,distance,0xff294360);
                float angle=i*137+seconds*30/YEARS[i];
                g.glPushMatrix();g.glRotatef(angle,0,1,0);g.glTranslatef(distance,0,0);
                oval(g,colors[i],0,0,r,r,r,0);
                if(i==6)for(int n=0;n<6;n++)orbit(g,.32f+n*.018f,0xffdfb17b);
                if(i==focus){
                    g.glRotatef(-angle-yaw,0,1,0);g.glRotatef(62-pitch,1,0,0);
                    orbit(g,r+.14f,Color.WHITE);
                }
                g.glPopMatrix();
            }
        }
    }
}
