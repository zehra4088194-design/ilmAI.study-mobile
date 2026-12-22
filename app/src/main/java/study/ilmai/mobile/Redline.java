package study.ilmai.mobile;

import android.content.SharedPreferences;
import android.widget.Spinner;
import java.time.LocalDate;
import java.util.Locale;
import static study.ilmai.mobile.Race.*;

final class Redline {
    private final MainActivity a;
    private final SharedPreferences p;
    private final long day=LocalDate.now().toEpochDay();
    static final int[] PAINT={0xffef344d,0xff4cd8ee,0xfffacb42,0xff9a86ff,0xff51db93,0xffedf4ff};
    private static final String[] PART={"Top speed","Acceleration","Handling","Nitro"};
    Redline(MainActivity a){
        this.a=a;
        p=a.getSharedPreferences("redline."+a.owner,0);
    }
    int get(String k){return p.getInt(k,k.equals("coins")?12500:k.equals("gold")?50:0);}
    int stars(){int n=0;for(int i=0;i<10;i++)n+=get("stars"+i);return n;}
    boolean owned(int id){return id==0||id==1||id==3||p.getBoolean("owned"+id,false);}
    String balance(){return get("coins")+" coins · "+get("gold")+" gold · "+stars()+"/30 stars";}
    int paint(int id){return PAINT[get("paint"+id)];}
    private void settings(){
        a.page("Driving controls","Saved on this device");
        String[] steering={"Drag","Left and right buttons"};
        Spinner style=a.select("Steering",steering,steering[get("steering")]);
        String[] throttle={"Automatic","Hold gas to accelerate"};
        Spinner gas=a.select("Throttle",throttle,throttle[get("manual")]);
        String[] feedback={"Off","On"};
        String[] sound={"On","Off"};
        Spinner mute=a.select("Race sounds",sound,sound[get("mute")]);
        Spinner haptic=a.select("Collision feedback",feedback,feedback[get("haptic")]);
        a.btn("Save controls",()->{
            p.edit().putInt("steering",style.getSelectedItemPosition()).putInt("manual",gas.getSelectedItemPosition())
                .putInt("mute",mute.getSelectedItemPosition()).putInt("haptic",haptic.getSelectedItemPosition()).apply();
            a.back();
        });
    }
    private void records(){
        a.page("Driver records","Level "+(1+get("xp")/500)+" · "+get("xp")+" XP");
        a.card(get("wins")+" wins",get("races")+" races · "+get("podiums")+" podiums · "+get("jumps")+" jumps",null);
        for(int t=0;t<TRACK.length;t++){
            StringBuilder info=new StringBuilder();
            for(int m=0;m<MODES.length;m++){
                int time=get("best"+m+"."+t);
                if(time>0)info.append(MODES[m]).append(" · ").append(time/1000f).append(" s\n");
            }
            if(info.length()>0)a.card(TRACK[t],info.toString().trim(),null);
        }
    }
    void menu(){
        a.page("Redline Rush",balance());
        a.pair("Garage · "+name(get("car")),()->a.push(this::garage),"Missions",()->a.push(this::missions));
        a.pair("Controls",()->a.push(this::settings),"Records",()->a.push(this::records));
        Spinner difficulty=a.select("Difficulty",new String[]{"Easy","Normal","Hard","Expert"},"Normal");
        a.btn("Race Solara XR",()->launch(13,9,difficulty.getSelectedItemPosition()));
        a.section("Race weekend");
        for(int i=0;i<MODES.length;i++){
            int mode=i;
            boolean fixed=i==7||i==8||i==9||i>=12;
            int stage=get("stage"+i);
            String info=fixed?REGION[track(i,0,stage,day)]:"Choose a track";
            if(i==7||i==12)info+=" · Round "+(stage+1)+"/3 · "+get("points"+mode)+" pts";
            a.card(MODES[i],info,()->{
                int d=difficulty.getSelectedItemPosition();
                if(fixed)launch(mode,0,d);else a.push(()->tracks(mode,d));
            });
        }
    }
    void tracks(int mode,int d){
        a.page(MODES[mode],balance());
        for(int i=0;i<10;i++){
            int t=i;
            boolean locked=mode==0&&stars()<NEED[t];
            int best=get("best"+mode+"."+t);
            String detail=REGION[t]+" · "+LENGTH[t]+" m · "+get("stars"+t)+" ★";
            if(best>0)detail+=" · "+best/1000f+" s";
            a.card(TRACK[i],locked?"Requires "+NEED[t]+" career stars":detail,locked?null:()->launch(mode,t,d));
        }
    }
    void launch(int mode,int selected,int d){
        a.push(()->race(mode,selected,d));
    }
    void race(int mode,int selected,int d){
        int stage=get("stage"+mode);
        int id=mode==13?58:mode==12?new int[]{54,46,59}[stage]:get("car");
        int[] mods=new int[4];
        for(int i=0;i<4;i++)mods[i]=get("tune"+id+"."+i);
        Race event=new Race(mode,track(mode,selected,stage,day),id,d,mods);
        event.manual=get("manual")==1;
        new OceanRun(a,this,event).open();
    }
    void garage(){
        a.page("Garage",balance());
        a.pair("250 coins → 1 gold",()->exchange("coins",250,"gold",1),"1 gold → 200 coins",()->exchange("gold",1,"coins",200));
        for(int i=0;i<60;i++){
            int id=i;
            boolean premium=i%10==4||i%10==9;
            int cost=premium?(price(i)+219)/220:price(i);
            String wallet=premium?"gold":"coins";
            a.card(name(i)+(i==get("car")?"   ✓":""),(top(i)+8*get("tune"+id+".0"))+" km/h · "+(owned(i)?"Tune & paint":cost+" "+wallet),()->{
                if(owned(id))a.push(()->tune(id));
                else if(get(wallet)<cost)a.toast("Not enough "+wallet);
                else a.confirm("Buy "+name(id)+"?",cost+" "+wallet,"Buy",()->{
                    p.edit().putInt(wallet,get(wallet)-cost).putBoolean("owned"+id,true).putInt("car",id).apply();
                    garage();
                });
            });
        }
    }
    void exchange(String from,int n,String to,int value){
        if(get(from)<n){a.toast("Not enough "+from);return;}
        p.edit().putInt(from,get(from)-n).putInt(to,get(to)+value).apply();
        garage();
    }
    void tune(int id){
        a.page(name(id),balance());
        a.btn("Drive this car",()->{p.edit().putInt("car",id).apply();a.back();});
        String[] paints={"Crimson","Ice","Sunset","Lilac","Jade","Pearl"};
        Spinner color=a.select("Paint",paints,paints[get("paint"+id)]);
        a.link("Apply colour",()->{p.edit().putInt("paint"+id,color.getSelectedItemPosition()).apply();a.toast("Paint saved");});
        for(int i=0;i<4;i++){
            String key="tune"+id+"."+i;
            int level=get(key),cost=(level+1)*(600+200*(id/10));
            a.card(PART[i]+" · "+level+"/5",level==5?"Maximum":"Upgrade · "+cost+" coins",level==5?null:()->{
                if(get("coins")<cost){a.toast("Not enough coins");return;}
                p.edit().putInt("coins",get("coins")-cost).putInt(key,level+1).apply();tune(id);
            });
        }
    }
    void missions(){
        a.page("Missions",balance());
        if(get("last")<day)a.btn("Claim daily reward",()->{
            if(get("last")>=day)return;
            int streak=get("last")==day-1?get("streak")%7+1:1;
            p.edit().putInt("streak",streak).putInt("last",(int)day).putInt("coins",get("coins")+500*streak)
                .putInt("gold",get("gold")+(streak==7?25:streak+2)).apply();missions();
        });
        int cars=0;for(int id=0;id<60;id++)if(owned(id))cars++;
        String[] titles={"Races","Podiums","Nitro boosts","Drift seconds","Jumps","Cars","Wins","Career stars"};
        int[] progress={get("races"),get("podiums"),get("boosts"),get("drift"),get("jumps"),cars,get("wins"),stars()};
        int[] goal={1,2,10,20,5,6,5,30},coins={1200,2200,2200,3000,4000,4500,7000,20000},gold={3,6,10,8,10,15,25,100};
        for(int i=0;i<goal.length;i++){
            int n=i;
            boolean done=get("mission"+i)>0;
            a.card(titles[i]+" · "+progress[i]+"/"+goal[i],done?"Claimed":coins[i]+" coins · "+gold[i]+" gold",done||progress[i]<goal[i]?null:()->{
                if(get("mission"+n)>0)return;
                p.edit().putInt("mission"+n,1).putInt("coins",get("coins")+coins[n]).putInt("gold",get("gold")+gold[n]).apply();
                missions();
            });
        }
    }
    void result(Race r){
        if(r.mode==11){a.note("Training complete");return;}
        int place=r.rivals.length==0?(r.success()?1:6):r.eliminated?6:r.place();
        int stars=place==1?3:place<=3?2:1;
        String key="stars"+r.track;
        int gain=r.mode==0?Math.max(0,stars-get(key)):0;
        int coins=600+200*r.track+(place==1?1300:place<=3?700:0)+r.coins*125+r.jumps*85+25*(int)r.drift+500*gain;
        int gold=gain*3+(place==1?4:place<=3?2:1);
        SharedPreferences.Editor e=p.edit();
        if(r.mode==13&&r.success()){coins+=5000;gold+=8;}
        if(r.mode==7||r.mode==12){
            boolean tour=r.mode==12;
            String stageKey="stage"+r.mode,pointKey="points"+r.mode;
            int stage=get(stageKey)+1,points=get(pointKey)+(tour?new int[]{10,7,5,3,2,1}[place-1]:7-place);
            e.putInt(stageKey,stage%3).putInt(pointKey,stage==3?0:points);
            boolean champ=stage==3&&points>=(tour?20:14);
            if(champ){coins+=8000;gold+=tour?12:15;}
            a.note("Round "+stage+"/3 · "+points+" points"+(champ?" · Champion":""));
        }
        if((r.mode==8||r.mode==9)&&place==1){
            boolean daily=r.mode==8;
            int period=(int)(daily?day:(day+3)/7);
            if(get("paid"+r.mode)!=period){
                coins+=daily?3000:10000;gold+=daily?7:25;e.putInt("paid"+r.mode,period);
            }
        }
        int xp=get("xp")+80+45*stars+5*r.jumps;
        if(xp/500>get("xp")/500){coins+=2000;gold+=8;}
        String best="best"+r.mode+"."+r.track;
        int elapsed=Math.round(r.time*1000);
        if(!r.eliminated&&(get(best)==0||elapsed<get(best)))e.putInt(best,elapsed);
        e.putInt("coins",get("coins")+coins).putInt("gold",get("gold")+gold).putInt(key,get(key)+gain)
            .putInt("races",get("races")+1).putInt("xp",xp).putInt("wins",get("wins")+(place==1?1:0))
            .putInt("podiums",get("podiums")+(place<=3?1:0)).putInt("jumps",get("jumps")+r.jumps)
            .putInt("drift",get("drift")+(int)r.drift).putInt("boosts",get("boosts")+r.boosts).apply();
        a.note(String.format(Locale.ROOT,"%.2f s · +%d coins · +%d gold · Level %d",r.time,coins,gold,1+xp/500));
    }
}
