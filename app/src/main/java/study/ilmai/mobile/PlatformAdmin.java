package study.ilmai.mobile;

import android.widget.*;
import org.json.*;
import static study.ilmai.mobile.MainActivity.val;
import static study.ilmai.mobile.StudyApi.*;

final class PlatformAdmin {
    private final MainActivity a;
    PlatformAdmin(MainActivity a){this.a=a;}

    void home(){
        a.page("Study administration","Platform administrator");
        a.link("Check storage, payments and email",()->a.push(this::integrations));
        a.link("Billing plans",()->a.push(()->catalog("billing-plans","plans","Billing plans","name","tier","cycle","creditsPerPeriod","periodDays","active")));
        a.link("Ad performance",()->a.push(()->catalog("banners","banners","Ad performance","title","impressions","clicks","conversions","orderValueTotal")));
        a.link("Find users",()->a.push(this::users));
        a.link("Institution inquiries",()->a.push(()->catalog("institution-inquiries","inquiries","Inquiries","institution_name","status","contact_name","contact_email","student_count","plan_tier")));
        a.link("Institution usage",()->a.push(()->catalog("institution-usage","institutions","Usage","institution_name","student_count","active_students","total_quizzes","average_quiz_score","total_xp")));
        a.link("Question bank",()->a.push(()->catalog("questions","questions","Questions","text","subject_name","chapter_name","difficulty","correct_answer","explanation")));
        a.link("Lecture library",()->a.push(()->catalog("lectures","lectures","Lectures","title","youtube_url","kind")));
        a.link("Library resources",()->a.push(()->catalog("library-resources","resources","Resources","title","category","resource_type","description")));
        a.link("Past papers",()->a.push(()->catalog("past-papers","papers","Past papers","subject_name","board","grade_level","year","paper_type")));
        a.link("Music playlists",()->a.push(()->catalog("music-playlists","playlists","Playlists","name","description","is_pro")));
        a.link("Curriculum visibility",()->a.push(this::curriculum));
        a.section("Curriculum");
        a.task(()->a.api.get("admin-subjects").getJSONArray("subjects"),subjects->{
            if(subjects.length()==0)a.note("No subjects found.");
            for(int i=0;i<subjects.length();i++){
                JSONObject subject=row(subjects,i);
                a.card(subject.getString("name"),array(subject,"grade_levels").join(" · ").replace("\"",""),
                    ()->a.push(()->chapters(subject)));
            }
        });
    }

    private void integrations(){
        a.page("Service checks","Administrator only");
        a.note("Checks bucket access, Paddle products and the Resend sender domain. No files are changed, payments taken or emails sent.");
        a.note("A restricted key may allow normal service but deny diagnostic access.");
        a.task(()->a.api.get("admin-integrations").getJSONObject("checks"),checks->{
            a.section("B2 storage");
            for(String name:new String[]{"library","secondary","audio","university","chat"})
                a.card(name.substring(0,1).toUpperCase(java.util.Locale.ROOT)+name.substring(1),checks.getString(name),null);
            a.section("Payments and email");
            a.card("Paddle",checks.getString("paddle"),null);
            a.card("Paddle webhook",checks.getString("webhook"),null);
            a.card("Resend",checks.getString("resend"),null);
            a.link("Run checks again",this::integrations);
        });
    }
    private void chapters(JSONObject subject){
        String id=subject.optString("id");
        a.page(subject.optString("name"),"Chapters in teaching order");
        EditText title=a.field("New chapter","",1);
        a.btn("Add chapter",()->{
            String name=val(title);
            if(name.isEmpty()){a.toast("Enter a chapter name.");return;}
            a.confirm("Add "+name+"?","This will appear for all boards and grades supported by this subject.","Add",()->
                a.task(()->a.api.post("admin-chapters",obj("subjectId",id,"name",name)),ok->chapters(subject)));
        });
        a.task(()->a.api.get("admin-chapters?subjectId="+enc(id)).getJSONArray("chapters"),items->{
            if(items.length()==0)a.note("No chapters yet.");
            for(int i=0;i<items.length();i++){
                JSONObject item=row(items,i);
                a.card(item.optInt("order_index")+" · "+item.getString("name"),array(item,"boards").join(", ").replace("\"",""),()->a.push(()->chapter(subject,item)));
            }
        });
    }

    private void catalog(String endpoint,String key,String title,String... fields){
        a.page(title,"Study administration");
        if(endpoint.equals("music-playlists"))a.link("Create playlist",()->a.push(()->playlist(null)));
        a.task(()->a.api.get("admin-"+endpoint).getJSONArray(key),items->{
            if(items.length()==0)a.note("No records available.");
            for(int i=0;i<items.length();i++){
                JSONObject item=row(items,i);
                StringBuilder detail=new StringBuilder();
                for(int j=1;j<fields.length;j++){
                    String field=fields[j];
                    if(!item.isNull(field))detail.append(field.replace('_',' ')).append(" · ").append(item.optString(field)).append('\n');
                }
                Runnable open=null;
                if(key.equals("lectures"))open=()->edit(endpoint,item,"title","youtube_url");
                if(key.equals("resources"))open=()->edit(endpoint,item,"title","description");
                if(key.equals("papers"))open=()->edit(endpoint,item,"year","duration","total_questions");
                if(key.equals("inquiries"))open=()->a.push(()->inquiry(item));
                if(key.equals("playlists"))open=()->a.push(()->playlist(item));
                JSONObject record=key.equals("banners")?item.optJSONObject("banner"):item;
                a.card(str(record,fields[0],title),detail.toString().trim(),open);
            }
        });
    }
    private void edit(String endpoint,JSONObject item,String... keys){
        a.push(()->{
            a.page("Edit "+endpoint.replace('-',' '),str(item,"name",str(item,"title",str(item,"subject_name","Study"))));
            EditText[] inputs=new EditText[keys.length];
            for(int i=0;i<keys.length;i++){
                String key=keys[i];
                inputs[i]=a.field(key.replace('_',' '),str(item,key,""),key.equals("description")?4:1);
            }
            a.btn("Save changes",()->{
                JSONObject changes=new JSONObject();
                for(int i=0;i<keys.length;i++){
                    String key=keys[i],value=val(inputs[i]);
                    if(value.equals(str(item,key,"").trim()))continue;
                    if(value.isEmpty()&&!key.equals("description")){a.toast("Enter "+key.replace('_',' '));return;}
                    try{
                        if(endpoint.equals("past-papers")){
                            int number=Integer.parseInt(value);
                            if(number<1||(key.equals("year")&&(number<1900||number>2100)))throw new NumberFormatException();
                            changes.put(key,number);
                        }else changes.put(key,value);
                    }catch(NumberFormatException invalid){a.toast("Invalid "+key.replace('_',' '));return;}
                    catch(JSONException invalid){a.error(invalid);return;}
                }
                if(changes.length()==0){a.toast("No changes");return;}
                save("PATCH",endpoint+"?id="+enc(item.optString("id")),changes);
            });
        });
    }
    private void inquiry(JSONObject item){
        a.page(item.optString("institution_name"),item.optString("contact_email"));
        a.note(str(item,"message","No message"));
        Spinner status=a.select("Status",new String[]{"new","contacted","closed"},item.optString("status"));
        a.btn("Update status",()->save("PATCH","institution-inquiries",obj("id",item.optString("id"),"status",MainActivity.choose(status))));
    }
    private void playlist(JSONObject item){
        a.page(item==null?"Create playlist":"Edit playlist","Relaxing sounds");
        EditText name=a.field("Name",str(item,"name",""),1),desc=a.field("Description",str(item,"description",""),3);
        CheckBox pro=new CheckBox(a);pro.setTextColor(a.ink);pro.setText("Pro only");pro.setChecked(item==null||item.optBoolean("is_pro"));a.put(pro);
        a.btn("Save playlist",()->{
            if(val(name).isEmpty()){a.toast("Enter a name.");return;}
            save(item==null?"POST":"PATCH","music-playlists",obj("id",item==null?null:item.optString("id"),"name",val(name),"description",val(desc),"is_pro",pro.isChecked()));
        });
        if(item==null)return;
        a.section("Tracks");
        a.link("Add YouTube track",()->a.replace(()->song(item,null)));
        JSONArray songs=array(item,"playlist_songs");
        for(int i=0;i<songs.length();i++){
            JSONObject song=row(songs,i);
            a.card(song.optString("title"),str(song,"artist","")+" · "+(song.optBoolean("is_active")?"Active":"Hidden"),
                ()->a.replace(()->song(item,song)));
        }
    }
    private void song(JSONObject playlist,JSONObject song){
        a.page(song==null?"Add track":"Edit track",playlist.optString("name"));
        EditText title=a.field("Title",str(song,"title",""),1);
        EditText artist=a.field("Artist",str(song,"artist",""),1);
        EditText url=song!=null&&"audio".equals(song.optString("source_type"))?null:a.field("YouTube URL",str(song,"youtube_url",""),1);
        EditText order=a.field("Play order",str(song,"order_index",String.valueOf(array(playlist,"playlist_songs").length())),1);
        CheckBox active=new CheckBox(a);
        active.setText("Active");active.setTextColor(a.ink);active.setChecked(song==null||song.optBoolean("is_active"));a.put(active);
        a.btn("Save track",()->{
            if(val(title).isEmpty()||(url!=null&&val(url).isEmpty())){a.toast("Complete the track details.");return;}
            int index;
            try{index=Integer.parseInt(val(order));if(index<0)throw new NumberFormatException();}
            catch(NumberFormatException invalid){a.toast("Enter a non-negative play order.");return;}
            save(song==null?"POST":"PATCH","music-songs",obj("id",song==null?null:song.optString("id"),
                "playlist_id",playlist.optString("id"),"title",val(title),"artist",val(artist),
                "youtube_url",url==null?null:val(url),"is_active",active.isChecked(),"order_index",index));
        });
    }
    private void save(String method,String endpoint,JSONObject body){
        a.confirm("Save changes?","This updates Study for all affected users.","Save",()->
            a.task(()->a.api.action(method,"admin-"+endpoint,body),ok->{a.toast("Saved");a.back();}));
    }
    private void curriculum(){
        a.page("Curriculum visibility","Platform-wide setting");
        a.task(()->a.api.get("admin-curriculum-feature").getBoolean("enabled"),enabled->{
            a.note(enabled?"Curriculum is enabled.":"Curriculum is disabled.");
            a.btn(enabled?"Disable curriculum":"Enable curriculum",()->save("POST","curriculum-feature",obj("enabled",!enabled)));
        });
    }
    private void chapter(JSONObject subject,JSONObject chapter){
        String id=chapter.optString("id");
        a.page(chapter.optString("name"),subject.optString("name"));
        a.link("Edit chapter",()->edit("chapters",chapter,"name"));
        a.link("Add lecture",()->a.push(()->resource("lectures",subject,chapter)));
        a.link("Add library book",()->a.push(()->resource("library-resources",subject,chapter)));
        a.link("Add past paper",()->a.push(()->resource("past-papers",subject,chapter)));
        a.link("Add question",()->a.push(()->question(subject,chapter,null)));
        a.section("Topics");
        a.link("Add topic",()->a.push(()->{
            a.page("New topic",chapter.optString("name"));
            EditText name=a.field("Topic","",1),content=a.field("Content","",5);
            a.btn("Publish topic",()->{
                if(val(name).isEmpty()){a.toast("Enter a topic name.");return;}
                save("POST","topics",obj("chapterId",id,"name",val(name),"content",val(content)));
            });
        }));
        a.task(()->a.api.get("admin-topics?chapterId="+enc(id)).getJSONArray("topics"),items->{
            for(int i=0;i<items.length();i++){
                JSONObject topic=row(items,i);
                a.link("Rename "+topic.optString("name"),()->edit("topics",topic,"name"));
                a.card(topic.getString("name"),str(topic,"content","")+"\nAdd question",()->a.push(()->question(subject,chapter,topic)));
            }
        });
    }
    private void question(JSONObject subject,JSONObject chapter,JSONObject topic){
        a.page("New question",str(topic,"name",chapter.optString("name")));
        Spinner type=a.select("Type",new String[]{"MCQ","SHORT","LONG"},"MCQ");
        Spinner difficulty=a.select("Difficulty",new String[]{"EASY","MEDIUM","HARD","EXPERT"},"MEDIUM");
        EditText text=a.field("Question","",4);
        EditText options=a.field("MCQ options · one per line","",4);
        EditText answer=a.field("Correct letter (a–d) or written answer","",2);
        EditText why=a.field("Explanation","",4);
        a.btn("Publish verified question",()->{
            String kind=MainActivity.choose(type),correct=val(answer);
            if(val(text).isEmpty()||correct.isEmpty()){a.toast("Enter a question and answer.");return;}
            JSONArray choices=new JSONArray();
            if(kind.equals("MCQ")){
                String[] lines=val(options).split("\\n");
                correct=correct.toLowerCase(java.util.Locale.ROOT);
                if(lines.length!=4||!correct.matches("[a-d]")){a.toast("Provide four options and a letter from a to d.");return;}
                for(int i=0;i<4;i++){
                    if(lines[i].trim().isEmpty()){a.toast("Options cannot be empty.");return;}
                    choices.put(obj("id",String.valueOf((char)('a'+i)),"text",lines[i].trim()));
                }
            }
            save("POST","questions",obj("subject_id",subject.optString("id"),"chapter_id",chapter.optString("id"),
                "topic_id",topic==null?null:topic.optString("id"),"type",kind,"difficulty",MainActivity.choose(difficulty),
                "text",val(text),"options",choices,"correct_answer",correct,"explanation",val(why)));
        });
    }
    private void resource(String endpoint,JSONObject subject,JSONObject chapter){
        boolean video=endpoint.equals("lectures"),paper=endpoint.equals("past-papers");
        a.page("New "+(video?"lecture":paper?"past paper":"book"),chapter.optString("name"));
        EditText title=a.field(paper?"Exam year":"Title","",1);
        EditText file=a.field(video?"YouTube URL":"PDF URL","",2);
        EditText companion=video?null:a.field("Companion TXT URL","",2);
        EditText board=paper?a.field("Board code","",1):null;
        a.btn("Publish",()->{
            if(val(title).isEmpty()||!val(file).startsWith("https://")||(!video&&!val(companion).startsWith("https://"))){
                a.toast("Enter all fields with HTTPS links.");return;
            }
            if(paper&&(!val(title).matches("[0-9]{4}")||val(board).isEmpty())){a.toast("Enter a year and board.");return;}
            save("POST",endpoint,obj("subject_id",subject.optString("id"),"chapter_id",chapter.optString("id"),
                paper?"year":"title",val(title),video?"youtube_url":paper?"file_url":"light_file_url",val(file),
                "context_text_url",video?null:val(companion),"board",paper?val(board):null));
        });
    }

    private void users(){
        a.page("Users","Search by name, email, username or institution");
        EditText query=a.field("Search","",1);
        LinearLayout results=a.col();
        a.btn("Search users",()->{
            String term=val(query);
            if(term.length()<2){a.toast("Enter at least two characters.");return;}
            results.removeAllViews();
            a.task(()->a.api.get("admin-users?q="+enc(term)).getJSONArray("users"),items->{
                if(items.length()==0)a.cardInto(results,"No results",term,null);
                for(int i=0;i<items.length();i++){
                    JSONObject user=row(items,i);
                    a.cardInto(results,str(user,"full_name","Study user")+" · "+user.optString("role"),
                        str(user,"email","")+"\n"+str(user,"institution_display","")+"\n"+
                        str(user,"subscription_tier","Free")+" · "+user.optInt("xp")+" XP",null);
                }
            });
        });
        a.put(results);
    }
}
