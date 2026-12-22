package study.ilmai.mobile;

import android.graphics.Color;
import android.widget.*;
import java.util.*;
import java.util.function.IntConsumer;
import org.json.*;
import static study.ilmai.mobile.StudyApi.*;
import static study.ilmai.mobile.LabPhysics.*;

final class Labs {
    static final String[] PLANT={"Ingenhousz · oxygen from Hydrilla","Sachs · starch test","Engelmann · action spectrum","Paper chromatography","Blackman · limiting factors"};
    static final String[] BANDS={"violet","blue","green","yellow","red"};
    static final int[] COLORS={0xff7c3aed,0xff2563eb,0xff22c55e,0xffeab308,0xffdc2626};
    final MainActivity a;
    final boolean plants;
    JSONObject data;
    JSONArray codex;
    Labs(MainActivity a,boolean plants){this.a=a;this.plants=plants;}
    private String read(String file)throws Exception{
        try(Scanner reader=new Scanner(a.getAssets().open(file+".json"),"UTF-8")){
            return reader.useDelimiter("\\A").next();
        }
    }
    void home(){
        a.page(plants?"Plant laboratory":"Space laboratory","Offline experiments · drag to rotate, pinch to zoom");
        try{
            if(plants)data=new JSONObject(read("plant"));
            else{
                a.tools.spaceSearch("Labs");
                codex=new JSONArray(read("codex"));
                a.btn("Space codex · "+codex.length()+" entries",()->a.push(this::library));
            }
        }catch(Exception e){a.error(e);return;}
        if(!plants){
            for(SpaceTopic topic:SpaceTopic.values())a.link(topic.title,()->a.push(()->experiment(topic.index)));
            return;
        }
        String[] titles=PLANT;
        for(int i=0;i<titles.length;i++){
            int index=i;
            a.link(titles[i],()->a.push(()->experiment(index)));
        }
    }
    void library(){
        a.page("Space codex","Search by topic, object or category");
        EditText query=a.field("Search","",1);
        LinearLayout results=a.col();int[] offset={0};
        Runnable more=()->{
            String q=MainActivity.val(query);
            int count=0;
            while(offset[0]<codex.length()&&count<25){
                JSONObject item=row(codex,offset[0]++);
                if(!Rules.matchesQuery(item.optString("title")+" "+item.optString("category")+" "+item.optString("body"),q))continue;
                count++;
                a.cardInto(results,item.optString("title"),item.optString("category"),()->a.push(()->{
                    a.page(item.optString("title"),item.optString("category"));
                    a.note(item.optString("body"));
                    JSONArray facts=array(item,"facts");
                    for(int j=0;j<facts.length();j++)a.note("• "+facts.optString(j));
                }));
            }
            if(count==0)a.toast("No more matches");
        };
        a.btn("Search",()->{results.removeAllViews();offset[0]=0;more.run();});
        a.put(results);a.link("More entries",more);more.run();
    }
    void slider(String label,int low,int high,int initial,IntConsumer update){
        TextView title=a.note(label+" · "+initial);
        SeekBar bar=new SeekBar(a);bar.setMax(high-low);bar.setProgress(initial-low);bar.setContentDescription(label);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int value,boolean touch){title.setText(label+" · "+(value+low));update.accept(value+low);}
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        a.put(bar);
    }
    void experiment(int index){
        String title=plants?PLANT[index]:SpaceTopic.at(index).title;
        a.page(title,"Interactive model · sizes and motion are illustrative");
        LessonScene scene=new LessonScene(a,plants);
        a.body.addView(scene,-1,a.dp(plants?235:285));
        TextView result=a.text("",17,a.ink,true);a.put(result);
        if(plants)plant(index,scene,result);
        else if(index==SpaceTopic.FABRIC.index)fabric(scene,result);
        else space(index,scene,result);
        if(plants?index==0:index==0||index==1||index==5||index==7||index==8)scene.playback();
        LinearLayout records=a.col();
        a.link("Record observation",()->a.add(records,a.text(result.getText().toString(),14,a.muted,false),8));
        a.put(records);
        if(plants)a.pair("Viva · English",()->a.push(()->viva(index,"en")),"اردو",()->a.push(()->viva(index,"ur")));
        a.release=scene::close;
    }
    void viva(int index,String lang){
        a.page(PLANT[index],"Viva · 5 questions");
        JSONArray questions=data.optJSONArray("viva").optJSONArray(index);
        for(int i=0;i<questions.length();i++){
            JSONObject q=row(questions,i);
            a.section(q.optJSONObject("q").optString(lang));
            JSONArray options=array(q,"options");
            TextView feedback=a.text("",15,a.ink,true);
            for(int j=0;j<options.length();j++){
                int answer=j;
                a.link(row(options,j).optString(lang),()->feedback.setText((q.optInt("correct")==answer?"✓ ":"✗ ")+q.optJSONObject("why").optString(lang)));
            }
            a.put(feedback);
        }
    }
    void plant(int index,LessonScene scene,TextView result){
        int[] pos={0};
        CheckBox alternate=new CheckBox(a);alternate.setTextColor(a.ink);
        String[] options={"Add sodium bicarbonate","Leaf contains chlorophyll","Compare all wavelength bands","Show Rf values","Relax the second limiting factor"};
        alternate.setText(options[index]);alternate.setChecked(index==1);
        Spinner factor=index==4?a.select("Variable",new String[]{"Light (%)","CO₂ (ppm)","Temperature (°C)","Water (%)"},"Light (%)"):null;
        Runnable render=()->{
            int i=pos[0];boolean on=alternate.isChecked();
            switch(index){
                case 0:{
                    JSONArray d=data.optJSONArray("distances").optJSONArray(Math.min(i,4));
                    int rate=i==5?0:d.optInt(on?2:1);
                    result.setText((i==5?"Dark":d.optInt(0)+" cm")+" · "+rate+" oxygen bubbles/min"+(on?" · NaHCO₃":" · tap water"));
                    scene.model(index,rate,i,0xff51deae);break;
                }
                case 1:{
                    boolean starch=i==1&&on;
                    result.setText((i==1?"Exposed":"Covered")+(on?" · green":" · pale")+" · "+(starch?"Blue-black · starch present":"Yellow-brown · no starch"));
                    scene.model(index,i,0,starch?0xff14173f:0xffb8791f);break;
                }
                case 2:{
                    JSONObject counts=data.optJSONObject("counts");
                    StringBuilder text=new StringBuilder("Aerobic bacteria near the filament");
                    for(int k=0;k<5;k++)if(on||k==i)text.append("\n").append(BANDS[k]).append(" · ").append(counts.optInt(BANDS[k]));
                    result.setText(text);scene.model(index,counts.optInt(BANDS[i]),i,COLORS[i]);break;
                }
                case 3:{
                    JSONArray pigments=array(data,"pigments");StringBuilder text=new StringBuilder("Solvent front · "+i/10f+" cm");
                    for(int k=0;k<4;k++){
                        JSONObject pigment=row(pigments,k);double rf=pigment.optDouble("dist")/8;
                        text.append(format("\n%s · %.2f cm",pigment.optString("id"),rf*i/10));
                        if(on&&i>0)text.append(format(" · Rf %.2f",rf));
                    }
                    result.setText(text);scene.model(index,i/80f,0,0);break;
                }
                default:{
                    JSONObject series=row(array(data,"curves"),factor.getSelectedItemPosition());
                    int n=Math.min(i,array(series,"levels").length()-1);
                    double rate=array(series,on?"changed":"base").optDouble(n);
                    result.setText(format("%s = %d · %s\nNet CO₂ uptake %.2f µmol m⁻² s⁻¹",series.optString("key"),array(series,"levels").optInt(n),on?series.optString("relax"):"baseline",rate));
                    scene.model(index,(float)rate,0,0xff49cc74);
                }
            }
        };
        if(factor!=null)factor.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,android.view.View v,int p,long id){render.run();}
            public void onNothingSelected(AdapterView<?> parent){}
        });
        slider(new String[]{"Lamp position (5 = dark)","Light (0 covered, 1 exposed)","Spectrum band","Solvent travel (mm)","Trial index"}[index],0,new int[]{5,1,4,80,8}[index],0,v->{pos[0]=v;render.run();});
        a.put(alternate);alternate.setOnCheckedChangeListener((v,b)->render.run());render.run();
        a.note(new String[]{"Compare the counts at 20 and 40 cm. Doubling distance quarters the light intensity. Other factors can limit oxygen output.","Start with a destarched leaf. Compare green and pale tissue after light exposure and iodine staining.","Bacteria collect where oxygen output is greatest. Compare red and blue light with green.","Rf is the pigment distance divided by the solvent front distance. Measure both from the baseline.","Baseline conditions are 60% light, 420 ppm CO₂, 25 °C and 100% water. Vary one factor and compare the two trials."}[index]);
    }
    static String format(String s,Object...args){return String.format(Locale.ROOT,s,args);}
    void fabric(LessonScene scene,TextView result){
        int[] controls={5,10};
        Runnable draw=()->{
            double mass=controls[0],distance=controls[1]/10.;
            result.setText(format("%.1f AU · orbital speed %.1f km/s · period %.1f days",
                distance,29.7847*Math.sqrt(mass/distance),365.256*Math.sqrt(distance*distance*distance/mass)));
            scene.model(18,controls[0],controls[1],0);
        };
        slider("Star mass (Suns)",1,30,controls[0],v->{controls[0]=v;draw.run();});
        slider("Orbit radius (0.1 AU)",4,30,controls[1],v->{controls[1]=v;draw.run();});
        draw.run();
        a.note("Increase the star’s mass and watch the grid deepen. Move the blue planet farther out and compare its orbital period. Drag to tilt and pinch to zoom.");
        a.note("The grid illustrates gravitational potential with exaggerated depth. The readout uses a Newtonian circular orbit.");
    }
    void space(int i,LessonScene scene,TextView result){
        int[] values={400,152,5,80,10,100,100,10};
        int[] maximum={36000,3000,30,99,100,500,500,50};
        int[] low={100,30,2,0,3,10,5,1};
        int[] other={0,0,320,10,0,100,550,100};
        String[] labels={"Altitude (km)","Destination radius (0.01 AU)","Wet / dry mass","Speed (% of light)","Solar masses","Distance (0.01 AU)","Aperture (mm)","Radius (kpc)"};
        String[] second={"","","Specific impulse (s)","Ship years","","Luminosity (% of Sun)","Wavelength (nm)","Enclosed mass (billion Suns)"};
        Runnable draw=()->{
            int v=values[i],w=other[i];double x=v/100.;
            String s="";
            switch(i){
                case 0:s=format("%d km · %.2f km/s · orbit %.1f min",v,orbitalSpeed(v),minutes(v));break;
                case 1:s=format("%.2f AU · transfer %.1f days · phase %.1f° · Δv %.2f km/s",x,transferDays(x),Math.IEEEremainder(180-360*transferDays(x)/(365.256*Math.pow(x,1.5)),360),transferDeltaV(x));break;
                case 2:s=format("Mass ratio %d · %d s · ideal Δv %.2f km/s",v,w,rocket(v,w)/1000);break;
                case 3:s=format("%.2fc · γ %.3f · %.2f Earth years for %d ship years",x,gamma(x),gamma(x)*w,w);break;
                case 4:s=format("%d Suns · event horizon %.1f km",v,schwarzschild(v));break;
                case 5:s=format("%.2f AU · %.2f Suns · %.3f × Earth flux",x,w/100.,flux(w/100.,x));break;
                case 6:s=format("%d mm · %d nm · diffraction limit %.3f arcsec",v,w,1.22*w*1e-6/v*206265);break;
                case 7:s=format("%d kpc · %d billion Suns · circular speed %.1f km/s",v,w,Math.sqrt(4300.91*w/v));break;
            }
            result.setText(s);scene.model(10+i,v,w,0);
        };
        slider(labels[i],low[i],maximum[i],values[i],v->{values[i]=v;draw.run();});
        if(other[i]>0)slider(second[i],i==6?380:1,i==6?750:500,other[i],v->{other[i]=v;draw.run();});
        draw.run();
        a.note(new String[]{"Circular Earth orbit without atmospheric drag.","Half an ellipse from Earth to a circular coplanar orbit. Blue is Earth, orange is the destination and green is the spacecraft. Phase is measured at departure. Δv includes both burns and excludes planetary gravity.","The ideal rocket equation excludes gravity and drag losses.","Constant velocity between inertial frames. Acceleration is ignored.","Schwarzschild radius for a non-rotating black hole.","Flux falls with the square of orbital radius. Atmospheres also affect temperature.","Rayleigh criterion for a circular aperture without atmospheric seeing.","Newtonian circular motion around a spherical mass distribution."}[i]);
    }
}
