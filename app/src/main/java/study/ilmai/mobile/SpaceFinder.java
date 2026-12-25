package study.ilmai.mobile;

import android.widget.*;
import java.util.*;
import org.json.*;
import static study.ilmai.mobile.StudyApi.*;

final class SpaceFinder {
    private final MainActivity a;
    private final List<Entry> entries=new ArrayList<>();
    private String asOf;
    private String pending="",origin="";
    SpaceFinder(MainActivity a){
        this.a=a;
        // Build the offline index while the user is choosing a tool.
        java.util.concurrent.ForkJoinPool.commonPool().execute(()->{
            try{load();}catch(Exception ignored){/* Retry on demand with visible errors. */}
        });
    }
    private static final class Entry {
        final JSONObject item;
        final String name,aliases,terms;
        Entry(JSONObject item){
            this.item=item;
            name=SpaceTopic.normalize(item.optString("title"));
            aliases=SpaceTopic.normalize(array(item,"aliases").toString());
            terms=name+" "+aliases+" "+(item.optString("category")+" "+item.optString("agency")+" "+item.optString("body")+" "+array(item,"facts")).toLowerCase(Locale.ROOT);
        }
    }
    private JSONObject read(String name)throws Exception{
        try(Scanner in=new Scanner(a.getAssets().open(name+".json"),"UTF-8")){
            String text=in.useDelimiter("\\A").next();
            return name.equals("atlas")?new JSONObject(text):obj("items",new JSONArray(text));
        }
    }
    private synchronized void load()throws Exception{
        if(!entries.isEmpty())return;
        JSONObject atlas=read("atlas"),codex=read("codex");
        asOf=atlas.getString("asOf");
        for(JSONObject source:new JSONObject[]{atlas,codex}){
            JSONArray rows=source.getJSONArray("items");
            for(int i=0;i<rows.length();i++)entries.add(new Entry(rows.getJSONObject(i)));
        }
    }
    String restore(String screen){
        String q=origin.equals(screen)?pending:"";
        origin=pending="";
        return q;
    }
    private void open(String screen,String q,Runnable action){
        pending=q;origin=screen;
        a.push(action);
    }
    void results(LinearLayout list,String raw,String screen){
        String q=SpaceTopic.normalize(raw);
        if(q.length()<2)return;
        for(SpaceTopic topic:SpaceTopic.values())if(topic.matches(q))
            a.cardInto(list,topic.title,topic.detail,()->open(screen,raw,()->new Labs(a,false).experiment(topic.index)));
        for(int i=0;i<LessonScene.planets.length;i++){
            int focus=i;
            String planet=LessonScene.planets[i];
            if(planet.toLowerCase(Locale.ROOT).startsWith(q))
                a.cardInto(list,planet,"Solar system · 3D",()->open(screen,raw,()->new LessonScene(a,false).open(focus)));
        }
        try{load();}catch(Exception e){a.error(e);return;}
        // A named spacecraft opens one mission, even if a history article shares its title.
        for(Entry e:entries)if(e.item.has("launch")&&e.name.equals(q)){
            append(list,Collections.singletonList(e),0,screen,raw);
            return;
        }
        List<Entry> exact=new ArrayList<>(),names=new ArrayList<>(),others=new ArrayList<>();
        String[] words=q.split(" ");
        for(Entry e:entries){
            if(e.name.equals(q)||(" "+e.aliases+" ").contains(" "+q+" "))exact.add(e);
            else if(e.name.contains(q)||e.aliases.contains(q))names.add(e);
            else if(q.length()>2){
                boolean match=true;
                for(String word:words)if(!e.terms.contains(word)){match=false;break;}
                if(match)others.add(e);
            }
        }
        exact.addAll(names);exact.addAll(others);
        Set<String> missions=new HashSet<>();
        for(Entry e:exact)if(e.item.has("launch"))missions.add(e.name);
        exact.removeIf(e->!e.item.has("launch")&&missions.contains(e.name));
        append(list,exact,0,screen,raw);
    }
    private void append(LinearLayout list,List<Entry> found,int start,String screen,String q){
        int end=Math.min(start+8,found.size());
        for(int i=start;i<end;i++){
            JSONObject item=found.get(i).item;
            String description=item.has("track")?"Mission map · estimated position":item.has("launch")?
                "Spacecraft · "+item.optString("agency"):"Space guide · "+item.optString("category");
            a.cardInto(list,item.optString("title"),description,()->open(screen,q,()->detail(item)));
        }
        if(end<found.size()){
            TextView more=a.button("More space results ("+(found.size()-end)+")",()->{},false);
            more.setOnClickListener(v->{list.removeView(v);append(list,found,end,screen,q);});
            a.add(list,more,10);
        }
    }
    /** Mission catalogue is distinct from historical codex articles and experiments. */
    private List<Entry> missions() throws Exception {
        load();
        List<Entry> result = new ArrayList<>();
        for (Entry entry : entries) if (entry.item.has("launch")) result.add(entry);
        return result;
    }
    void missionHighlights(){
        try {
            List<Entry> missions = missions();
            for (Entry e : missions) {
                if (!e.item.has("track")) continue;
                a.card(e.item.optString("title"),"Mission trajectory · "+e.item.optString("agency"),
                    ()->a.push(()->detail(e.item)));
            }
            a.card("All spacecraft and missions",missions.size()+" spacecraft · search by mission, name or agency",
                ()->a.push(this::missionCatalogue));
        }catch(Exception error){a.error(error);}
    }
    void missionCatalogue(){
        a.page("Spacecraft and missions","Browse the offline catalogue; trajectories are estimates");
        try {
            List<Entry> missions=missions();
            EditText query=a.field("Search missions","",1);
            LinearLayout results=a.col();
            a.put(results);
            Runnable render=()->{
                results.removeAllViews();
                String q=SpaceTopic.normalize(MainActivity.val(query));
                List<Entry> matches=new ArrayList<>();
                for(Entry entry:missions)if(q.isEmpty()||Rules.matchesQuery(entry.terms,q))matches.add(entry);
                if(matches.isEmpty())a.add(results,a.text("No matching spacecraft.",15,a.muted,false),10);
                else append(results,matches,0,"Missions",MainActivity.val(query));
            };
            query.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){render.run();}
                public void afterTextChanged(android.text.Editable e){}
            });
            query.setText(restore("Missions"));
            render.run();
        }catch(Exception error){a.error(error);}
    }
    void detail(JSONObject item){
        a.page(item.optString("title"),item.optString("agency",item.optString("category")));
        if(item.has("track"))new ProbeMap(a,item);
        if(item.has("launch")){
            a.card(item.optString("location"),"Catalogue · "+asOf+" · "+item.optString("status")+"\nLaunch · "+item.optString("launch"),null);
        }
        a.note(item.optString("body"));
        JSONArray facts=array(item,"facts");
        for(int j=0;j<facts.length();j++)a.note("• "+facts.optString(j));
    }
}
