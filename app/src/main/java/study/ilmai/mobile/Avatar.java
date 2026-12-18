package study.ilmai.mobile;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;
import static study.ilmai.mobile.StudyApi.*;

final class Avatar {
    private final MainActivity a;
    static final String[] slots={"background","base","hair","outfit","accessory"};
    Avatar(MainActivity activity){a=activity;}
    void home(){
        a.page("Avatar customizer","Preview your look before equipping an item");
        String user=enc(a.owner);
        a.task(()->obj("catalog",a.api.rows("avatar_items","select=id,slot,name,coin_price,is_default,svg_asset_url&order=slot,name"),
            "inventory",a.api.rows("student_avatar_inventory","student_id=eq."+user+"&select=item_id,equipped"),
            "coins",row(a.api.rows("profiles","id=eq."+user+"&select=coins"),0).optInt("coins",-1)),this::show,
            e->{a.note("Could not load your avatar.");a.link("Try again",this::home);a.link("Open on Study web",()->a.external("/avatar"));});
    }
    static String asset(JSONObject item){
        String path=item.optString("svg_asset_url");
        if(!path.matches("/avatar/placeholders/(background-(gold|calm)|base(-warm)?|hair-(classic|scholar)|outfit-(hoodie|blazer)|accessory-(glasses|crown))\\.svg"))return "";
        return path.substring(path.lastIndexOf('/')+1,path.length()-4);
    }
    static int price(JSONObject item,Set<String> owned){
        return item.optBoolean("is_default")||owned.contains(item.optString("id"))?0:item.optInt("coin_price",-1);
    }
    void show(JSONObject data){
        JSONArray catalog=array(data,"catalog"),inventory=array(data,"inventory");
        Set<String> owned=new HashSet<>(),equipped=new HashSet<>();
        for(int i=0;i<inventory.length();i++){
            JSONObject item=row(inventory,i);String id=item.optString("item_id");owned.add(id);if(item.optBoolean("equipped"))equipped.add(id);
        }
        Map<String,String> current=new HashMap<>();
        for(int i=0;i<catalog.length();i++){
            JSONObject item=row(catalog,i);String slot=item.optString("slot");
            if(equipped.contains(item.optString("id"))||(!current.containsKey(slot)&&item.optBoolean("is_default")))current.put(slot,asset(item));
        }
        int balance=data.optInt("coins",-1);
        LinearLayout previewBox=a.col();previewBox.setGravity(Gravity.CENTER);a.put(previewBox);
        Figure figure=new Figure(a,current);previewBox.addView(figure,a.dp(176),a.dp(176));
        LinearLayout actions=a.col();a.put(actions);
        a.add(actions,a.text(balance>=0?balance+" coins available":"Choose an item to preview it",16,a.ink,true),6);
        for(String slot:slots){
            a.section(Career.title(slot));
            for(int i=0;i<catalog.length();i++){
                JSONObject item=row(catalog,i);if(!slot.equals(item.optString("slot")))continue;
                String name=item.optString("name"),id=item.optString("id"),key=asset(item);
                int cost=price(item,owned);if(cost<0||key.isEmpty())continue;
                boolean on=key.equals(current.get(slot));
                a.card(name,on?"In use":cost>0?cost+" coins":"Owned",()->{
                    figure.look.clear();figure.look.putAll(current);figure.look.put(slot,key);figure.invalidate();
                    actions.removeAllViews();
                    a.add(actions,a.text(name+(on?" · In use":cost==0?" · Owned":" · "+cost+" coins"),16,a.ink,true),8);
                    Runnable commit=()->a.task(()->a.api.equipAvatar(id,cost),result->{
                        if(!id.equals(result.optString("equipped")))throw new IllegalStateException("Please refresh your inventory.");
                        a.toast("Avatar updated");home();
                    },e->{
                        if(e.getMessage()!=null&&e.getMessage().contains("study_equip_avatar")){
                            a.confirm("Avatar sync unavailable","Refresh your inventory on Study web before trying again.","Open Study",()->a.external("/avatar"));
                        }else a.error(e);
                    });
                    if(!on){
                        if(cost>0&&balance>=0&&balance<cost)a.add(actions,a.text("You need "+(cost-balance)+" more coins.",15,a.muted,false),4);
                        else a.add(actions,a.button(cost>0?"Buy and equip":"Equip item",()->{
                            if(cost==0)commit.run();
                            else a.confirm("Spend "+cost+" coins?","Buy "+name+" with Study coins and equip it on this account.","Buy and equip",commit);
                        },true),4);
                    }
                    a.scroll.smoothScrollTo(0,0);
                });
            }
        }
        a.link("Refresh inventory",this::home);
    }
    // Draw the ten Study catalog layers locally. Unrecognised assets never load remote content.
    static final class Figure extends View {
        final Map<String,String> look;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path coat=new Path(),tie=new Path(),hair=new Path(),crown=new Path();
        Figure(MainActivity a,Map<String,String> layers){super(a);look=new HashMap<>(layers);setContentDescription("Avatar preview");}
        void fill(int c){p.setStyle(Paint.Style.FILL);p.setColor(c);}
        void line(int c,int width){p.setColor(c);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(width);}
        boolean has(String name){return look.containsValue(name);}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);c.save();c.scale(getWidth()/240f,getHeight()/240f);
            boolean gold=has("background-gold"),blazer=has("outfit-blazer");
            fill(gold?0xfffef3c7:0xffdbeafe);c.drawRoundRect(0,0,240,240,40,40,p);
            fill(gold?0xffffd274:0xffa7f3d0);c.drawCircle(55,55,35,p);
            fill(gold?0xffffe39a:0xffbfdbfe);c.drawCircle(190,70,26,p);
            fill(has("base-warm")?0xffc9875f:0xfff3c7a6);c.drawCircle(120,108,62,p);c.drawRoundRect(95,150,145,195,12,12,p);
            fill(blazer?0xff0f172a:0xff7c3aed);coat.rewind();coat.moveTo(54,220);coat.cubicTo(65,148,175,148,186,220);coat.close();c.drawPath(coat,p);
            if(blazer){fill(Color.WHITE);tie.rewind();tie.moveTo(104,168);tie.lineTo(136,168);tie.lineTo(120,203);tie.close();c.drawPath(tie,p);}
            else{line(Color.WHITE,6);c.drawLine(91,183,149,183,p);}
            fill(0xff262032);c.drawCircle(96,111,4,p);c.drawCircle(144,111,4,p);line(0xff874439,4);c.drawArc(105,121,135,145,15,150,false,p);
            hair.rewind();hair.moveTo(56,105);hair.cubicTo(58,22,177,14,184,103);
            if(has("hair-scholar")){fill(0xff4b5563);hair.quadTo(160,64,98,90);hair.lineTo(56,105);}
            else{fill(0xff1f2937);hair.quadTo(124,65,56,105);}hair.close();c.drawPath(hair,p);
            if(has("accessory-glasses")){line(0xff111827,5);c.drawCircle(96,111,18,p);c.drawCircle(144,111,18,p);c.drawLine(114,111,126,111,p);}
            if(has("accessory-crown")){fill(0xfff59e0b);crown.rewind();crown.moveTo(78,27);crown.lineTo(104,50);crown.lineTo(120,16);crown.lineTo(136,50);crown.lineTo(162,27);crown.lineTo(154,72);crown.lineTo(86,72);crown.close();c.drawPath(crown,p);line(0xffb45309,6);c.drawLine(88,72,152,72,p);}
            c.restore();
        }
    }
}
