package study.ilmai.mobile;

import java.util.Locale;
import static java.lang.Math.*;

/** Deterministic simulation. Positions in metres, speeds in m/s, times in seconds. */
final class Race {
    static final String[] MODES={"Career","Quick race","Time trial","Elimination","Drift challenge","Speed challenge","Knockout","Championship","Daily event","Weekly challenge","Free drive","Training","City Tour","Ocean Run"};
    static final String[] TRACK={"Alpine Run","Pacific Edge","Neon Loop","Red Canyon","Frostline","Skyline Rush","Ocean Drive","Crown Bridge","Voltage Mile","Ocean Express"};
    static final String[] REGION={"Switzerland","California","Tokyo","Arizona","Norway","Dubai","Miami","London","Seoul","Azure Bay"};
    static final int[] LENGTH={1850,2250,2520,2880,3100,3580,2960,3280,3720,4320};
    static final int[] NEED={0,1,3,5,8,11,13,15,18,21};
    static final int[] COLOR={0xff436658,0xffad7258,0xff222653,0xffdd8d54,0xffdae7f0,0xff674059,0xff429ca1,0xff737e91,0xff54269d,0xff24aebe};
    static final int[] SKY={0xffafc5ca,0xfffead6b,0xffbe47ff,0xfffcd197,0xffcbe3fa,0xfffc7694,0xffff9278,0xfff7d6a3,0xfff741e2,0xffc6eaff};
    static final int[] SECONDS={72,60,54,50};
    static final String[] MODEL={"Vortex","Outlaw","Arden","Kuro","Spectre","Flicker","Venom","Summit","Solara","Vector"};
    static final String[] TRIM={"GT","RS","Evo","Pro","V12","XR"};
    static final float[] LANES={0,-.48f,.04f,.52f,-.65f,.28f,-.18f,.62f,-.36f,0};
    static String name(int id){return MODEL[id%10]+" "+TRIM[id/10];}
    static int price(int id){return id==0?0:1800+id*650+(id/10)*(id/10)*400;}
    static int top(int id){return 225+23*(id/10)+new int[]{8,14,5,2,18,-4,10,-6,7,16}[id%10];}
    static int track(int mode,int chosen,int stage,long day){
        switch(mode){
            case 7:return new int[]{1,4,9}[stage];
            case 8:return (int)(day%10);
            case 9:return (int)((day+3)/7%10);
            case 12:return 8-stage;
            case 13:return 9;
            default:return chosen;
        }
    }
    final int mode,track,car,difficulty,kmh;
    final float limit,maxSpeed,accel,grip,power;
    final float[] rivals,pace;
    float speed,position,target,distance,time,nitro=65,impact,drift,peak,air;
    int nextOut=26,items,coins,jumps,boosts;
    boolean finished,boost,brake,sliding,eliminated,turbo,awaitRelease,manual,gas;
    Race(int m,int t,int id,int d,int[] mods){
        mode=m;track=t;car=id;difficulty=d;
        kmh=top(id)+8*mods[0];
        maxSpeed=kmh/3.6f;
        accel=(51+5*(id/10)+(id%10*7+4)%15+5*mods[1])*.15f;
        grip=(54+4*(id/10)+(id%10*11+8)%17+5*mods[2])*.095f;
        power=(46+6*(id/10)+(id%10*5+7)%19+6*mods[3])*.36f;
        limit=m==13?SECONDS[d]:LENGTH[t]/(maxSpeed*(.88f+min(t,5)*.012f))+3;
        rivals=new float[m==2||m==4||m==5||m==10||m==11?0:5];
        pace=new float[rivals.length];
        for(int i=0;i<rivals.length;i++){
            rivals[i]=8+i/3*7;
            pace[i]=m>=12?maxSpeed*(.961f+i*.024f+(d-1)*.052f):
                (kmh*.78f+top((id+7*i+1)%60)*.22f)*(.838f+i*.022f+(d-1)*.045f)/3.6f;
        }
    }
    int place(){int n=1;for(float z:rivals)if(z>distance)n++;return n;}
    int active(){int n=1;for(float z:rivals)if(z>=0)n++;return n;}
    float lane(int i){return (i%3-1)*.64f+(float)sin(time*.8+i)*.1f;}
    float pickupX(int i){return LANES[(i+track*3)%10];}
    int pickupZ(int i){return 93+i*76;}
    int kind(int i){return i%5==2?2:i%3==1?1:0;}
    boolean success(){
        switch(mode){
            case 2:return time<=limit;
            case 4:return drift>=12;
            case 5:return peak>=floor(kmh*.96);
            case 13:return place()<=3&&time<=limit;
            default:return !eliminated&&place()==1;
        }
    }
    String objective(){
        switch(mode){
            case 2:return "Time trial · beat "+(int)limit+" s";
            case 3:case 6:return "Last out in "+max(0,nextOut-(int)time)+" s";
            case 4:return String.format(Locale.ROOT,"Drift %.1f / 12 s",drift);
            case 5:return "Peak "+(int)peak+" / "+(int)floor(kmh*.96)+" km/h";
            case 10:return "Free drive · "+(int)distance+" m";
            case 11:return "Training · try the gold ramps";
            case 13:return "Top 3 within "+(int)limit+" s";
            default:return TRACK[track]+" · "+max(0,LENGTH[track]-(int)distance)+" m left";
        }
    }
    void step(float dt){
        if(finished)return;
        time+=dt;impact-=dt;air-=dt;
        if(!boost)awaitRelease=false;
        if(boost&&(nitro<=0||brake))awaitRelease=true;
        boolean fire=boost&&!awaitRelease&&!brake;
        if(fire&&!turbo)boosts++;
        turbo=fire;
        nitro=max(0,min(100,nitro+dt*(turbo?-14:boost?0:3)));
        position+=(target-position)*min(1,dt*grip*(sliding?.5f:1));
        float cap=abs(position)>.91f?maxSpeed*.55f:maxSpeed+(turbo?power:0);
        if(sliding&&speed>18&&abs(position)>.18f&&air<=0){
            drift+=dt;cap*=.84f;nitro=min(100,nitro+dt*6);
        }
        float change=brake?-45:manual&&!gas&&!turbo?-6:speed>cap?-28:turbo?accel*2:accel;
        speed=max(0,speed+dt*change);
        peak=max(peak,speed*3.6f);
        distance+=speed*dt;
        if(distance>=pickupZ(items)){
            if(abs(position-pickupX(items))<.25f){
                switch(kind(items)){
                    case 2:jumps++;air=.85f;break;
                    case 1:nitro=min(100,nitro+25);break;
                    default:coins+=3;
                }
            }
            items++;
        }
        int last=-1;
        for(int i=0;i<rivals.length;i++){
            if(rivals[i]<0)continue;
            rivals[i]+=min(time*accel,pace[i])*dt;
            if(last<0||rivals[i]<rivals[last])last=i;
            if(air<=0&&impact<=0&&distance>80&&abs(distance-rivals[i])<4&&abs(position-lane(i))<.25f){
                speed*=.68f;impact=1.1f;
            }
        }
        if((mode==3||mode==6)&&last>=0&&time>=nextOut){
            nextOut+=18;
            if(distance<rivals[last])eliminated=true;
            else rivals[last]=-1;
        }
        finished=mode!=10&&(distance>=LENGTH[track]||eliminated||((mode==3||mode==6)&&active()==1));
    }
}
