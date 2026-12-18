package study.ilmai.mobile;

import android.widget.*;
import java.time.Instant;
import java.util.*;
import org.json.*;
import static study.ilmai.mobile.StudyApi.*;
import static study.ilmai.mobile.MainActivity.*;

final class Career {
    final MainActivity a;
    final StudyApi api;
    static final String[] traits={"analytical","creative","social","practical","leadership","detail_oriented","entrepreneurial","research_minded"};
    static final String[] sections={"recommended_careers","recommended_degrees","recommended_universities","scholarships","merit_estimation","roadmap"};
    static final String[] headings={"Career paths","Degrees","Universities","Scholarships","Merit estimates","Your roadmap"};
    Career(MainActivity host){a=host;api=a.api;}
    void home(){
        a.page("Career Counselor","Explore study options based on your interests");
        String who=a.owner;
        String scope="student_id=eq."+enc(who);
        a.task(()->{
            JSONArray profiles=api.rows("career_profile_inputs",scope+"&select=id,interests,personality_traits,learning_style_override,budget_range,preferred_city,preferred_university,study_abroad_interest,long_term_goal,updated_at&limit=1");
            JSONArray plans=api.rows("career_recommendations",scope+"&select=generated_at,valid_until,"+String.join(",",sections)+"&order=generated_at.desc&limit=5");
            return obj("profile",row(profiles,0),"plans",plans);
        },data->show(data.getJSONObject("profile"),data.getJSONArray("plans")),e->{
            a.note("Your online career profile could not be loaded.");
            a.link("Retry",this::home);a.link("Open Study career page",()->a.external("/career"));
        });
    }
    void show(JSONObject profile,JSONArray plans){
        boolean exists=profile.has("id");
        if(exists)a.card("Your interests",join(array(profile,"interests"))+"\n"+str(profile,"long_term_goal",""),()->a.push(()->edit(profile)));
        a.link(exists?"Edit career profile":"Set up career profile",()->a.push(()->edit(profile)));
        if(exists){
            a.btn(plans.length()==0?"Generate recommendations":"Generate a new plan",()->a.confirm("Use Career AI?",
                "Study will use your saved profile and academic information to make suggestions. This uses your shared AI allowance.","Generate",
                ()->a.task(()->api.post("career",obj("refresh",true)),response->{
                    JSONObject plan=response.getJSONObject("data");
                    a.push(()->details(plan));
                },e->{
                    if(e.getMessage()!=null&&e.getMessage().contains("Unsupported operation"))
                        a.confirm("Open Career AI on Study web?","Your profile stays in sync. You can return here to review generated plans.","Open Study",()->a.external("/career"));
                    else a.error(e);
                })));
        }
        if(plans.length()>0)a.section("Previous plans");
        for(int i=0;i<plans.length();i++){
            JSONObject plan=row(plans,i);String generated=str(plan,"generated_at","");
            String date=generated.substring(0,Math.min(10,generated.length()));
            String name=str(row(array(plan,"recommended_careers"),0),"title","Study plan");
            a.card(name,date+"  ·  View recommendations",()->a.push(()->details(plan)));
        }
        if(!exists)a.note("Choose interests and learning preferences to get started.");
    }
    static String title(String s){
        String clean=s.replace('_',' ').trim();return clean.isEmpty()?"":Character.toUpperCase(clean.charAt(0))+clean.substring(1);
    }
    static String join(JSONArray items){
        ArrayList<String> labels=new ArrayList<>();for(int i=0;i<items.length();i++)labels.add(items.optString(i));return String.join(", ",labels);
    }
    static JSONArray interests(String text){
        LinkedHashSet<String> selected=new LinkedHashSet<>();
        for(String part:text.split("[,،\\n]")){String value=part.trim();if(!value.isEmpty())selected.add(value);}
        if(selected.isEmpty()||selected.size()>30||text.length()>1200)throw new IllegalArgumentException("Add between 1 and 30 interests, up to 1,200 characters.");
        return new JSONArray(selected);
    }
    void edit(JSONObject p){
        a.page("Career profile","Your saved preferences also appear on Study web");
        EditText interests=a.field("Interests, separated by commas",join(array(p,"interests")),2);
        EditText goal=a.field("Long-term goal",str(p,"long_term_goal",""),3);
        a.section("How much does each trait fit you?");
        JSONObject values=p.optJSONObject("personality_traits");
        SeekBar[] ratings=new SeekBar[traits.length];
        for(int i=0;i<traits.length;i++){
            String name=title(traits[i]);
            SeekBar bar=ratings[i]=new SeekBar(a);
            bar.setMin(1);bar.setMax(10);bar.setProgress(values==null?5:values.optInt(traits[i],5));bar.setMinimumHeight(a.dp(48));bar.setContentDescription(name);
            TextView label=a.text(name+"  ·  "+bar.getProgress()+"/10",15,a.ink,true);a.add(a.body,label,0);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar b,int n,boolean user){label.setText(name+"  ·  "+n+"/10");}
                public void onStartTrackingTouch(SeekBar b){}
                public void onStopTrackingTouch(SeekBar b){}
            });a.put(bar);
        }
        a.section("Study preferences");
        Spinner budget=a.select("Budget",new String[]{"flexible","low","medium","high"},str(p,"budget_range","flexible"));
        Spinner style=a.select("Learning style",new String[]{"Auto","visual","auditory","reading","kinesthetic"},str(p,"learning_style_override","Auto"));
        EditText city=a.field("Preferred city",str(p,"preferred_city",""),1);
        EditText uni=a.field("Preferred university",str(p,"preferred_university",""),1);
        CheckBox abroad=new CheckBox(a);abroad.setText("Interested in studying abroad");abroad.setTextColor(a.ink);
        abroad.setChecked(p.optBoolean("study_abroad_interest"));abroad.setMinHeight(a.dp(48));a.put(abroad);
        String who=a.owner;
        a.btn("Save career profile",()->{
            if(val(city).length()>120||val(uni).length()>200||val(goal).length()>2000){a.toast("Shorten your city, university or goal.");return;}
            JSONObject answers=obj();
            try{for(int i=0;i<traits.length;i++)answers.put(traits[i],ratings[i].getProgress());}catch(JSONException ex){a.error(ex);return;}
            JSONObject fields=obj("interests",interests(val(interests)),"personality_traits",answers,
                "preferred_city",nullable(val(city)),"preferred_university",nullable(val(uni)),"long_term_goal",nullable(val(goal)),
                "budget_range",choose(budget),"learning_style_override",style.getSelectedItemPosition()==0?JSONObject.NULL:choose(style),
                "study_abroad_interest",abroad.isChecked(),"updated_at",Instant.now().toString(),"student_id",who);
            String where=p.has("id")?"student_id=eq."+enc(who)+"&id=eq."+enc(p.optString("id"))+"&updated_at=eq."+enc(p.optString("updated_at")):null;
            a.task(()->api.write("career_profile_inputs",where,fields),r->{a.toast("Career profile saved");a.back();});
        });
    }
    static Object nullable(String s){return s.isEmpty()?JSONObject.NULL:s;}
    static String describe(Object v,int depth){
        if(v==null||v==JSONObject.NULL||depth>5)return "";
        ArrayList<String> lines=new ArrayList<>();
        if(v instanceof JSONObject){
            JSONObject o=(JSONObject)v;Iterator<String> keys=o.keys();
            while(keys.hasNext()&&lines.size()<30){String k=keys.next();String s=describe(o.opt(k),depth+1);if(!s.isEmpty())lines.add(title(k)+": "+s);}
        }else if(v instanceof JSONArray){
            JSONArray ar=(JSONArray)v;for(int i=0;i<Math.min(30,ar.length());i++){String s=describe(ar.opt(i),depth+1);if(!s.isEmpty())lines.add(s);}
        }else return v.toString().trim();
        return String.join("\n",lines);
    }
    void details(JSONObject plan){
        a.page("Your career plan","AI suggestions · verify admissions, costs and deadlines independently");
        boolean any=false;
        for(int i=0;i<sections.length;i++){
            Object value=plan.opt(sections[i]);String s=describe(value,0);if(s.isEmpty())continue;
            any=true;a.section(headings[i]);
            if(value instanceof JSONArray){JSONArray list=(JSONArray)value;
                for(int k=0;k<Math.min(30,list.length());k++){
                    String item=describe(list.opt(k),0);if(!item.isEmpty())a.note(item);
                }
            }else a.note(s);
        }
        if(!any)a.note("This plan contains no suggestions. Review your interests and try again.");
        a.link("Find opportunities",()->a.push(()->a.tools.opportunities(false)));
    }
}
