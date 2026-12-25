package study.ilmai.mobile;

import android.widget.*;
import org.json.*;
import java.util.*;
import static study.ilmai.mobile.StudyApi.*;
import static study.ilmai.mobile.MainActivity.val;

final class StudyWorkspace {
    private final MainActivity a;
    private final StudyApi api;

    StudyWorkspace(MainActivity host) {
        a = host;
        api = a.api;
    }

    void diagnostic() {
        a.page("Diagnostic test", "Find chapters to revise");
        a.link("Smart Syllabus", () -> a.push(() -> a.practice.books(false,"smart")));
        a.task(() -> api.get("diagnostic").getJSONObject("data").getJSONArray("questions"), questions -> {
            if (questions.length() < 5) {
                a.note("At least five questions are needed for a diagnostic.");
                return;
            }
            List<RadioGroup> groups = new ArrayList<>();
            for (int i = 0; i < questions.length(); i++) {
                JSONObject question = row(questions, i);
                a.section((i + 1) + ". " + str(question, "subjectName", "Question"));
                a.note(question.optString("text"));
                RadioGroup group = new RadioGroup(a);
                JSONArray choices = array(question, "options");
                for (int j = 0; j < choices.length(); j++) {
                    RadioButton choice = new RadioButton(a);
                    choice.setId(android.view.View.generateViewId());
                    choice.setText(choices.optString(j));
                    choice.setTextColor(a.ink);
                    choice.setMinHeight(a.dp(48));
                    group.addView(choice);
                }
                groups.add(group);
                a.put(group);
            }
            a.btn("Submit test", () -> {
                JSONArray answers = new JSONArray();
                for (int i = 0; i < groups.size(); i++) {
                    RadioGroup group = groups.get(i);
                    int index = group.indexOfChild(group.findViewById(group.getCheckedRadioButtonId()));
                    if (index < 0) {
                        a.toast("Answer question " + (i + 1));
                        a.scroll.smoothScrollTo(0, group.getTop());
                        return;
                    }
                    answers.put(obj("questionId", row(questions,i).optString("id"), "answer", index));
                }
                a.task(() -> api.post("diagnostic", obj("answers",answers)).getJSONObject("data"),
                    result -> a.replace(() -> review(result)));
            });
        });
    }

    private void review(JSONObject result) {
        a.page("Diagnostic results", result.optInt("correct") + " / " + result.optInt("total") + " correct");
        a.section(result.optInt("score") + "%");
        a.btn("Adaptive practice", () -> a.push(a.practice::adaptive));
        JSONArray reviews = array(result,"reviews");
        for (int i = 0; i < reviews.length(); i++) {
            JSONObject item = row(reviews,i);
            JSONArray choices = array(item,"options");
            String detail = "Your answer: " + choices.optString(item.optInt("selected",-1),"—")
                + "\nCorrect answer: " + choices.optString(item.optInt("correct",-1),"—");
            if (!str(item,"explanation","").isEmpty()) detail += "\n" + item.optString("explanation");
            a.card(item.optString("text"),detail,null);
        }
    }

    void portfolio() {
        a.page("Student portfolio", a.profile.optString("full_name"));
        String filter = "student_id=eq." + enc(a.owner);
        a.task(() -> api.rows("portfolio_settings",filter + "&select=headline,bio,is_public,public_slug&limit=1"), rows -> {
            JSONObject settings = row(rows,0);
            a.card(str(settings,"headline","Learning profile"),settings.optString("bio",""),null);
            a.note(a.profile.optInt("xp") + " XP  ·  Level " + a.profile.optInt("level")
                + "  ·  " + a.profile.optInt("streak") + " day streak");
            if (settings.optBoolean("is_public") && !settings.isNull("public_slug"))
                a.note(BuildConfig.STUDY_URL + "/p/" + settings.optString("public_slug"));
            a.pair("Achievements", () -> a.push(a.school::achievements), "Analytics", () -> a.push(a.tools::analytics));
            CheckBox visible = new CheckBox(a);
            visible.setText("Public portfolio");
            visible.setTextColor(a.ink);
            visible.setChecked(settings.optBoolean("is_public"));
            a.put(visible);
            EditText slug = a.field("Public slug",settings.optString("public_slug",""),1);
            EditText headline = a.field("Headline",settings.optString("headline",""),1);
            EditText bio = a.field("Bio",settings.optString("bio",""),5);
            a.btn("Save portfolio", () -> {
                if (val(headline).length()>140 || val(bio).length()>1200) {
                    a.toast("Use up to 140 characters for the headline and 1200 for the bio.");
                    return;
                }
                JSONObject payload = obj("is_public",visible.isChecked(),"public_slug",val(slug),
                    "headline",val(headline),"bio",val(bio));
                a.task(() -> api.post("portfolio",payload), saved -> {
                    a.toast("Portfolio saved");
                    portfolio();
                });
            });
        });
    }

    void avatar() {
        a.page("Avatar Customizer","Choose an item to equip");
        String id = enc(a.owner);
        a.task(() -> new JSONArray[]{
            api.rows("profiles","select=coins&id=eq."+id),
            api.rows("avatar_items","select=id,name,slot,is_default,coin_price&order=slot"),
            api.rows("student_avatar_inventory","select=item_id,equipped&student_id=eq."+id)
        }, data -> {
            a.section(row(data[0],0).optInt("coins")+" coins");
            Map<String,Boolean> inventory = new HashMap<>();
            for (int i=0;i<data[2].length();i++) {
                JSONObject entry = row(data[2],i);
                inventory.put(entry.optString("item_id"),entry.optBoolean("equipped"));
            }
            String slot = "";
            for (int i=0;i<data[1].length();i++) {
                JSONObject item = row(data[1],i);
                if (!slot.equals(item.optString("slot"))) {
                    slot = item.optString("slot");
                    a.section(slot.replace('_',' '));
                }
                String key = item.optString("id");
                boolean equipped = Boolean.TRUE.equals(inventory.get(key));
                boolean owned = inventory.containsKey(key) || item.optBoolean("is_default");
                String price = item.optInt("coin_price")+" coins";
                Runnable apply = () -> a.task(() -> api.post("avatar",obj("itemId",key,
                    "operation",owned?"equip":"purchase")), saved -> avatar());
                a.card(item.optString("name"),equipped?"Equipped":owned?"Equip":price,
                    equipped?null:owned?apply:()->a.confirm("Buy "+item.optString("name")+"?",price,"Buy",apply));
            }
        });
    }

    void report(String title,String tool,JSONObject input) {
        a.page(title,"Uses your current AI allowance");
        a.btn("Generate", () -> a.task(() -> api.post(tool,input), response -> {
            String text = StudyTools.describe(response.opt("data"),0).trim();
            a.push(() -> a.tools.output(title,text));
        }));
    }

    void guessPapers() {
        a.page("Guess papers","Select a subject");
        a.link("Saved papers", () -> a.push(this::history));
        String board = str(a.profile,"board","");
        String grade = str(a.profile,"grade_level","");
        String query = "select=id,name&is_active=eq.true&order=name"
            + (board.isEmpty()?"":"&boards=cs."+enc("{"+board+"}"))
            + (grade.isEmpty()?"":"&grade_levels=cs."+enc("{"+grade+"}"));
        a.task(() -> api.rows("subjects",query), subjects -> {
            if (subjects.length()==0) a.note("No subjects found for your class.");
            for (int i=0;i<subjects.length();i++) {
                JSONObject subject = row(subjects,i);
                a.link(subject.optString("name"), () -> a.push(() -> chapters(subject,board,grade)));
            }
        });
    }

    private void chapters(JSONObject subject,String board,String grade) {
        a.page(subject.optString("name"),"Leave all unchecked to include the whole book");
        String id = subject.optString("id");
        a.task(() -> api.rows("chapters","select=id,name&is_active=eq.true&order=order_index&subject_id=eq."+enc(id)), chapters -> {
            Set<String> selected = new LinkedHashSet<>();
            for (int i=0;i<chapters.length();i++) {
                JSONObject chapter = row(chapters,i);
                CheckBox box = new CheckBox(a);
                box.setText(chapter.optString("name"));
                box.setTextColor(a.ink);
                box.setOnCheckedChangeListener((v,on)->{
                    if (on) selected.add(chapter.optString("id"));
                    else selected.remove(chapter.optString("id"));
                });
                a.put(box);
            }
            a.btn("Continue", () -> a.push(() -> report("Guess paper","guess",
                obj("subjectId",id,"chapterIds",new JSONArray(selected),"board",board,"gradeLevel",grade))));
        });
    }

    private void history() {
        a.page("Saved guess papers","");
        a.task(() -> api.get("guesses").getJSONObject("data").getJSONArray("guessPapers"), papers -> {
            if (papers.length()==0) a.note("No saved papers yet.");
            for (int i=0;i<papers.length();i++) {
                JSONObject paper = row(papers,i);
                String title = paper.optString("title");
                a.card(title,paper.optString("created_at"),()->a.task(
                    () -> api.get("guess?id="+enc(paper.optString("id"))).getJSONObject("data"),
                    data -> a.push(() -> a.tools.output(title,StudyTools.describe(data.opt("result"),0)))));
            }
        });
    }

    void insights() {
        a.page("AI insights","Choose a planning period");
        String[] types = {"daily_plan","weekly_plan","monthly_roadmap"};
        for (String type:types) {
            String title = type.substring(0,1).toUpperCase(Locale.ROOT)+type.substring(1).replace('_',' ');
            a.link(title,()->a.push(()->report(title,"insights",obj("insight_type",type))));
        }
        a.link("My Analytics",()->a.push(a.tools::analytics));
    }

    void career() {
        a.page("Career Counselor","Career profile setup");
        a.btn("Recommendations",()->a.push(()->report("Career recommendations","career",obj())));
        String filter = "student_id=eq."+enc(a.owner)+"&limit=1";
        a.task(()->api.rows("career_profile_inputs",filter),rows->{
            JSONObject saved = row(rows,0);
            List<String> interests = new ArrayList<>();
            JSONArray values = array(saved,"interests");
            for(int i=0;i<values.length();i++) interests.add(values.optString(i));
            EditText topics = a.field("Interests separated by commas",String.join(", ",interests),2);
            JSONObject traits = saved.optJSONObject("personality_traits");
            Map<String,Spinner> scales = new LinkedHashMap<>();
            String[] ratings = {"1","2","3","4","5","6","7","8","9","10"};
            for(String key:new String[]{"analytical","creative","social","practical","leadership","detail_oriented","entrepreneurial","research_minded"}) {
                scales.put(key,a.select(key.replace('_',' '),ratings,str(traits,key,"5")));
            }
            Spinner budget = a.select("Budget",new String[]{"flexible","low","medium","high"},str(saved,"budget_range","flexible"));
            Spinner style = a.select("Learning style",new String[]{"Auto","visual","auditory","reading","kinesthetic"},str(saved,"learning_style_override","Auto"));
            EditText city = a.field("Preferred city",str(saved,"preferred_city",""),1);
            EditText school = a.field("Preferred university",str(saved,"preferred_university",""),1);
            EditText goal = a.field("Long-term goal",str(saved,"long_term_goal",""),3);
            CheckBox abroad = new CheckBox(a);
            abroad.setText("Interested in study abroad");
            abroad.setTextColor(a.ink);
            abroad.setChecked(saved.optBoolean("study_abroad_interest"));
            a.put(abroad);
            a.btn("Save career profile",()->{
                JSONObject payload = obj("interests",val(topics),"budget_range",MainActivity.choose(budget),
                    "learning_style_override",style.getSelectedItemPosition()==0?"":MainActivity.choose(style),
                    "preferred_city",val(city),"preferred_university",val(school),"long_term_goal",val(goal),
                    "study_abroad_interest",abroad.isChecked());
                try {
                    for (Map.Entry<String,Spinner> scale:scales.entrySet())
                        payload.put(scale.getKey(),scale.getValue().getSelectedItemPosition()+1);
                } catch (JSONException invalid) { a.error(invalid); return; }
                a.task(()->api.post("career-profile",payload),ok->a.toast("Career profile saved"));
            });
        });
    }

    void rest() {
        a.page("Rest & Relaxing Sounds","Choose a playlist");
        a.link("My plan",()->a.push(a.services::billing));
        a.task(()->api.get("rest").getJSONArray("playlists"),lists->{
            if (lists.length()==0) a.note("No playlists available yet.");
            for (int i=0;i<lists.length();i++) {
                JSONObject playlist = row(lists,i);
                a.card(playlist.optString("name"),str(playlist,"description",""),()->a.push(()->tracks(playlist)));
            }
        });
    }

    private void tracks(JSONObject playlist) {
        a.page(playlist.optString("name"),"Relaxing sounds");
        JSONArray songs = array(playlist,"songs");
        if (songs.length()==0) a.note("No active tracks.");
        for (int i=0;i<songs.length();i++) {
            int index=i;
            JSONObject track = row(songs,i);
            String url = str(track,"audio","");
            String video = str(track,"youtube","");
            Runnable action = null;
            if (url.startsWith("https://")) action = ()->a.push(()->play(songs,index));
            else if (!video.isEmpty()) action = ()->a.external("https://www.youtube.com/watch?v="+enc(video));
            a.card(track.optString("title"),action==null?"Unavailable":str(track,"artist",""),action);
        }
    }

    private void play(JSONArray songs,int index) {
        JSONObject track=row(songs,index);
        a.page(track.optString("title"),str(track,"artist",""));
        android.media.MediaPlayer player=new android.media.MediaPlayer();
        int generation=a.epoch;
        TextView status=a.note("Loading audio…");
        SeekBar timeline=new SeekBar(a);
        timeline.setContentDescription("Playback position");
        timeline.setEnabled(false);
        a.put(timeline);
        boolean[] playable={false};
        Runnable tick=new Runnable(){
            public void run(){
                if(!a.valid(generation))return;
                if(!playable[0])return;
                if(!timeline.isPressed())timeline.setProgress(player.getCurrentPosition());
                a.ui.postDelayed(this,500);
            }
        };
        a.release=()->{
            a.ui.removeCallbacks(tick);
            playable[0]=false;
            player.release();
        };
        player.setOnErrorListener((p,what,extra)->{
            playable[0]=false;
            a.ui.removeCallbacks(tick);
            timeline.setEnabled(false);
            status.setText("Audio unavailable. Reopen the playlist to retry.");
            return true;
        });
        player.setOnPreparedListener(p->{
            if(!a.valid(generation))return;
            playable[0]=true;
            timeline.setMax(p.getDuration());
            timeline.setEnabled(true);
            timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar bar,int value,boolean user){}
                public void onStartTrackingTouch(SeekBar bar){}
                public void onStopTrackingTouch(SeekBar bar){if(playable[0])p.seekTo(bar.getProgress());}
            });
            int volume=a.getPreferences(0).getInt("restVolume",75);
            p.setVolume(volume/100f,volume/100f);
            p.start();
            status.setText("Playing");
            tick.run();
            a.pair("Play",()->{if(!playable[0])return;p.start();status.setText("Playing");},
                "Pause",()->{if(!playable[0])return;p.pause();status.setText("Paused");});
            a.pair("Previous",()->skip(songs,index,-1),"Next",()->skip(songs,index,1));
            CheckBox loop=new CheckBox(a);
            loop.setText("Repeat track");
            loop.setTextColor(a.ink);
            loop.setOnCheckedChangeListener((button,on)->{if(playable[0])p.setLooping(on);});
            a.put(loop);
            a.section("Volume");
            SeekBar level=new SeekBar(a);
            level.setContentDescription("Volume");
            level.setProgress(volume);
            level.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar bar,int value,boolean user){
                    if(playable[0])p.setVolume(value/100f,value/100f);
                }
                public void onStartTrackingTouch(SeekBar bar){}
                public void onStopTrackingTouch(SeekBar bar){
                    a.getPreferences(0).edit().putInt("restVolume",bar.getProgress()).apply();
                }
            });
            a.put(level);
        });
        player.setOnCompletionListener(p->status.setText("Finished"));
        try {
            player.setDataSource(track.optString("audio"));
            player.prepareAsync();
        } catch (java.io.IOException failure) {
            status.setText("Could not open this track.");
        }
    }

    private void skip(JSONArray songs,int index,int offset){
        for(int n=1;n<=songs.length();n++){
            int next=Math.floorMod(index+n*offset,songs.length());
            if(row(songs,next).optString("audio").startsWith("https://")){
                a.replace(()->play(songs,next));
                return;
            }
        }
    }

    void quran() {
        a.page("Quran classes","My groups");
        a.task(()->api.get("quran-groups").getJSONArray("groups"),groups->{
            if (groups.length()==0) a.note("No active groups.");
            for (int i=0;i<groups.length();i++) {
                JSONObject group = row(groups,i);
                a.card(group.optString("name"),group.optString("session_time")+"  "+str(group,"teacher_name","")
                    +"\n"+str(group,"current_lesson",""),()->a.push(()->new QuranRoom(a,group).open()));
            }

        });
    }

    private String asset(String name) throws java.io.IOException {
        try (Scanner scanner = new Scanner(a.getAssets().open(name),"UTF-8")) {
            return scanner.useDelimiter("\\A").next();
        }
    }

    void legal(String name) {
        try {
            JSONObject document = new JSONObject(asset(name+".json"));
            a.page(document.getString("title"),"");
            a.note(document.getString("description"));
            JSONArray sections = document.getJSONArray("sections");
            for (int i=0;i<sections.length();i++) {
                JSONObject section = row(sections,i);
                a.section(section.getString("title"));
                for (String key:new String[]{"paragraphs","bullets"}) {
                    JSONArray lines = array(section,key);
                    for (int j=0;j<lines.length();j++)
                        a.note((key.equals("bullets")?"• ":"")+lines.getString(j));
                }
                JSONArray links = array(section,"links");
                for (int j=0;j<links.length();j++) {
                    JSONObject link = row(links,j);
                    a.link(link.getString("label"),()->a.external(link.optString("href")));
                }
            }
            a.link("Contact support",()->a.external("/contact"));
            boolean privacy = name.equals("privacy");
            a.link(privacy?"Terms of Service":"Privacy Policy",()->a.replace(()->legal(privacy?"terms":"privacy")));
        } catch (Exception failure) {
            a.error(failure);
        }
    }

    void motivation() {
        a.page("Motivation","");
        JSONArray quotes;
        try {
            quotes = new JSONArray(asset("quotes.json"));
        } catch (Exception failure) {
            a.error(failure);
            return;
        }
        TextView quote = a.text("",22,a.ink,true);
        a.put(quote);
        TextView next = a.note("");
        Runnable rotate = new Runnable() {
            int index = new Random().nextInt(quotes.length());
            public void run() {
                a.ui.removeCallbacks(this);
                quote.setText(quotes.optString(index));
                index = (index+1)%quotes.length();
                next.setText("Up next\n"+quotes.optString(index));
                a.ui.postDelayed(this,6500);
            }
        };
        a.btn("Next quote",rotate);
        a.link("Bookmark",()->a.tools.bookmark(quote.getText().toString()));
        a.release = () -> a.ui.removeCallbacks(rotate);
        rotate.run();
    }
}
