package study.ilmai.mobile;

import android.graphics.*;
import android.widget.*;
import android.util.Base64;
import java.io.*;
import java.util.*;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import org.json.*;
import static study.ilmai.mobile.StudyApi.*;
import static study.ilmai.mobile.MainActivity.*;

final class StudyTools {
    final MainActivity a;final StudyApi api;
    final SpaceFinder finder;
    StudyTools(MainActivity a){this.a=a;api=a.api;finder=new SpaceFinder(a);}
    void go(String title,String sub,Runnable target){a.card(title,sub,()->a.push(target));}
    static final class Module {
        final String group,title,detail;final Runnable action;
        Module(String group,String title,String detail,Runnable action){this.group=group;this.title=title;this.detail=detail;this.action=action;}
    }
    private void launch(SpaceTopic topic){
        a.push(()->new Labs(a,false).experiment(topic.index));
    }
    void spaceShortcuts(){
        a.section("Space experiments");
        a.pair("Galaxy View",()->launch(SpaceTopic.GALAXY),"Space Fabric",()->launch(SpaceTopic.FABRIC));
        a.pair("Rocket Design",()->launch(SpaceTopic.ROCKET),"All experiments",()->a.push(()->new Labs(a,false).home()));
    }
    void spaceSearch(String screen){
        EditText query=a.field("Search space, missions and experiments","",1);
        query.setHint("Voyager 1, Mars, gravity…");
        LinearLayout results=a.col();a.put(results);
        query.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                results.removeAllViews();
                if(val(query).isEmpty())return;
                finder.results(results,val(query),screen);
                if(results.getChildCount()==0)a.add(results,a.text("No space results yet.",15,a.muted,false),8);
            }
            public void afterTextChanged(android.text.Editable e){}
        });
        String saved=finder.restore(screen);
        if(!saved.isEmpty())query.setText(saved);
    }
    void explore(){
        a.page("Explore","Find the learning tools you need");
        EditText query=a.field("Search tools and modules",finder.restore("Explore"),1);
        a.pair("My account",()->a.push(a::account),"Downloads",()->a.push(a.vault::offline));
        ArrayList<Module> modules=new ArrayList<>();
        String learn="Learn and prepare",work="Your workspace",community="Connect";
        if(a.teacher())modules.add(new Module(learn,"Test Paper Studio","Teachers • create, edit and print",()->a.practice.books(true)));
        if(!a.parent())modules.add(new Module(learn,"Practice and full tests","MCQ, written questions and numericals",()->a.practice.books(false)));
        modules.add(new Module(learn,"Ask a Teacher","Post an academic question and read replies",this::doubts));
        modules.add(new Module(learn,"Library","Books, reading material and PDFs",()->a.vault.library(0,"")));
        modules.add(new Module(learn,"Past papers","Verified exams by year",()->a.vault.past(0)));
        modules.add(new Module(learn,"Textbooks and lectures","Subjects, chapters and videos",a.vault::subjects));
        modules.add(new Module(learn,"Scan and solve","Choose a photo of a question",this::scan));
        modules.add(new Module(learn,a.teacher()?"Teacher AI assistant":a.university()?"University assistant":a.parent()?"Family learning":"AI Tutor","Use your Study allowance",a::roleTool));
        modules.add(new Module(work,"Writing and creation","Essays, humanizer, images and summaries",this::ai));
        modules.add(new Module(work,"Paper drafts","Write, edit and export a local paper",a.practice::manualPaper));
        modules.add(new Module(work,"Revision cards","Notes, bookmarks and flashcards",this::revision));
        modules.add(new Module(work,"Study planner","Daily checklist and AI routine",this::planner));
        modules.add(new Module(work,"Projects","Space Exploration, Plants and project builder",a.school::projects));
        modules.add(new Module(work,"Age Counter","Calculate years, months and days",this::ageCounter));
        modules.add(new Module(work,"Opportunities","Browse verified opportunities and save them",()->opportunities(false)));
        modules.add(new Module(work,"Progress","Study time, marks and achievements",this::progress));
        if(!a.parent()&&!a.teacher())modules.add(new Module(community,"Study buddies","Invitations and student messages",a.school::chats));
        if(!a.teacher())modules.add(new Module(community,"Family","Link a student account and track goals",a.school::family));
        if(a.teacher()||"student".equals(a.profile.optString("role")))modules.add(new Module(community,"My classes","Assignments, marks and attendance",new Classroom(a)::home));
        if("student".equals(a.profile.optString("role")))modules.add(new Module(community,"Student applications","Write to your school or college",a.school::studentApplications));
        modules.add(new Module(community,"School and college","Memberships, homework, staff and classes",a.school::institution));
        if(a.university())modules.add(new Module(community,"University","Academic tools and research",a.school::university));
        modules.add(new Module(community,"Games and competitions","Practice, rankings and challenges",a.school::games));
        modules.add(new Module(community,"Kids and Quran","Reading and daily practice",a.school::kids));
        modules.add(new Module(community,"Notifications","Your Study inbox",a.school::notifications));
        modules.add(new Module("Study tools","Adaptive practice","",a.practice::adaptive));
        modules.add(new Module("Study tools","Study routine","",this::planner));
        modules.add(new Module("Study tools","Results","",this::quizResults));
        modules.add(new Module("Study tools","Image generator","",()->prompt("image","Image generator","Describe the image","prompt")));
        modules.add(new Module("Study tools","Essay writer","",()->prompt("essay","Essay writer","Topic","topic")));
        modules.add(new Module("Study tools","Humanizer","",()->prompt("rewrite","Humanizer","Text to revise","text")));
        modules.add(new Module("Study tools","Flashcards","",this::decks));
        modules.add(new Module("Study tools","Bookmarks","",this::bookmarks));
        modules.add(new Module("Study tools","Lectures","",a.vault::subjects));
        modules.add(new Module("Study tools","Smart syllabus","",()->a.practice.books(a.teacher())));
        modules.add(new Module("Study tools","Account settings","",a::account));
        modules.add(new Module("Study tools","Achievements","",a.school::achievements));
        modules.add(new Module("Study tools","Leaderboard","",a.school::leaders));
        modules.add(new Module("Study tools","Study notes","",this::notes));
        modules.add(new Module("Study tools","Progress analytics","Weekly study time and quiz scores",this::analytics));
        StudyWorkspace workspace = new StudyWorkspace(a);
        modules.add(new Module(learn,"Diagnostic test","Check your chapter mastery",workspace::diagnostic));
        modules.add(new Module(learn,"AI insights","Personal learning roadmap",
            workspace::insights));
        modules.add(new Module(learn,"Career Counselor","Career recommendations",
            workspace::career));
        modules.add(new Module(learn,"Guess papers","Choose chapters or reopen a saved paper",workspace::guessPapers));
        modules.add(new Module(learn,"MCQ practice","Select a book and chapter",()->a.practice.books(false)));
        modules.add(new Module(work,"Portfolio","Edit your public profile",workspace::portfolio));
        modules.add(new Module(work,"Avatar customizer","Manage equipment and coins",workspace::avatar));
        modules.add(new Module(work,"Motivation","Daily study quotes",workspace::motivation));
        modules.add(new Module(work,"Subscription","Plan and billing",a.services::billing));
        if(a.teacher()) modules.add(new Module(work,"Teacher workspace","Tests and classes",new Classroom(a)::home));
        if(!a.teacher()&&!a.parent()) modules.add(new Module(work,"Join class","Enter your teacher’s code",new Classroom(a)::home));
        modules.add(new Module(work,"Class library","Subjects, resources and practice",new ResourceLibrary(a,false)::home));
        modules.add(new Module(work,"University Hub","Degree programs and subjects",new ResourceLibrary(a,true)::home));
        modules.add(new Module(work,"Rest and breaks","Relaxing sounds and playlists",workspace::rest));
        modules.add(new Module(community,"Quran classes","My groups",workspace::quran));
        modules.sort(Comparator.comparingInt(m->Arrays.asList(learn,work,"Study tools",community).indexOf(m.group)));
        LinearLayout list=a.col();a.put(list);
        Runnable render=()->{
            list.removeAllViews();String previous="";
            if(!val(query).isEmpty())finder.results(list,val(query),"Explore");
            for(Module m:modules){
                if(!Rules.matchesQuery(m.title+" "+m.detail+" "+m.group,val(query)))continue;
                if(!previous.equals(m.group)){TextView heading=a.text(m.group,17,a.ink,true);heading.setPadding(0,a.dp(8),0,0);a.add(list,heading,10);previous=m.group;}
                a.cardInto(list,m.title,m.detail,()->a.push(m.action));
            }
            if(list.getChildCount()==0)a.add(list,a.text("No tools match your search.",15,a.muted,false),8);
        };
        query.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){render.run();}
            public void afterTextChanged(android.text.Editable e){}
        });render.run();
    }
    void ageCounter(){
        a.page("Age Counter","Your date of birth stays on this device");
        EditText dob=a.field("Date of birth (YYYY-MM-DD)","",1);
        a.link("Choose date",()->{
            LocalDate today=LocalDate.now();
            new android.app.DatePickerDialog(a,(view,year,month,day)->dob.setText(String.format(Locale.ROOT,"%04d-%02d-%02d",year,month+1,day)),
                today.getYear()-18,today.getMonthValue()-1,today.getDayOfMonth()).show();
        });
        TextView result=a.note("Enter your birth date to calculate your exact age.");
        a.btn("Calculate",()->{
            try{
                LocalDate birth=LocalDate.parse(val(dob)),today=LocalDate.now();
                if(birth.isAfter(today)){a.toast("Date of birth cannot be in the future.");return;}
                Period age=Period.between(birth,today);
                LocalDate next=birth.plusYears(today.getYear()-birth.getYear());
                if(!next.isAfter(today))next=next.plusYears(1);
                long days=ChronoUnit.DAYS.between(birth,today),until=ChronoUnit.DAYS.between(today,next);
                result.setText(age.getYears()+" years, "+age.getMonths()+" months, "+age.getDays()+" days\nTotal days lived: "+days+"\nNext birthday: "+next+" (in "+until+" days)");
            }catch(java.time.format.DateTimeParseException invalid){a.toast("Enter a real date in YYYY-MM-DD format.");}
        });
    }
    void opportunities(boolean savedOnly){
        a.page(savedOnly?"Saved opportunities":"Opportunities","Verified opportunities from Study");
        a.pair("Browse all",()->opportunities(false),"Saved",()->opportunities(true));
        a.task(()->{
            JSONArray items=api.rows("opportunities","select=id,type,title,description,deadline,external_url&is_verified=eq.true&order=deadline.asc.nullsfirst&limit=100");
            JSONArray marks=api.rows("opportunity_bookmarks","student_id=eq."+enc(a.owner)+"&select=opportunity_id,reminder_date");
            HashSet<String> saved=new HashSet<>();for(int i=0;i<marks.length();i++)saved.add(row(marks,i).optString("opportunity_id"));
            return new Object[]{items,saved};
        },data->{
            JSONArray items=(JSONArray)data[0];@SuppressWarnings("unchecked") HashSet<String> saved=(HashSet<String>)data[1];
            int shown=0;
            for(int i=0;i<items.length();i++){
                JSONObject item=row(items,i);String id=item.optString("id");if(savedOnly&&!saved.contains(id))continue;shown++;
                String deadline=str(item,"deadline","No deadline listed");
                String details=str(item,"type","Opportunity")+"   ·   "+deadline+(saved.contains(id)?"   ·   Saved":"");
                a.card(item.optString("title","Opportunity"),details,()->a.push(()->opportunityDetail(item,saved.contains(id))));
            }
            if(shown==0)a.note(savedOnly?"You have not saved any opportunities yet.":"No verified opportunities are available right now.");
        });
    }
    void opportunityDetail(JSONObject item,boolean saved){
        a.page(item.optString("title","Opportunity"),str(item,"type","Verified opportunity"));
        a.note(str(item,"description","No description is available."));
        String deadline=str(item,"deadline","");if(!deadline.isEmpty())a.note("Deadline   "+deadline);
        String url=str(item,"external_url","");
        if(url.startsWith("https://"))a.link("Open application website",()->a.external(url));
        String id=item.optString("id");
        if(saved)a.btn("Remove from saved",()->a.task(()->api.write("opportunity_bookmarks","student_id=eq."+enc(a.owner)+"&opportunity_id=eq."+enc(id),null),ok->{a.toast("Removed from saved");a.back();}));
        else a.btn("Save opportunity",()->a.task(()->api.write("opportunity_bookmarks",null,obj("student_id",a.owner,"opportunity_id",id,"reminder_date",JSONObject.NULL)),ok->{a.toast("Opportunity saved");a.back();}));
    }
    void chat(){
        a.page("AI Tutor","Uses your existing Study allowance");
        JSONArray h=a.saved("tutor");
        if(h.length()>0)a.link("Clear this conversation",()->a.confirm("Clear local chat?","This removes the messages saved on this device.","Clear",()->{a.save("tutor","[]");chat();}));
        else a.note("Ask about a concept or work through a question step by step.");
        for(int i=0;i<h.length();i++){
            JSONObject m=row(h,i);String answer=m.optString("content");
            a.card("user".equals(m.optString("role"))?"You":"ilmAI",answer,null);
        }
        if(h.length()>0)a.link("Save last reply as a note",()->a.push(()->editNote(null,"AI Tutor",row(h,h.length()-1).optString("content"))));
        EditText box=a.field("Your question","",3);
        a.btn("Send question",()->{
            String question=val(box);if(question.isEmpty()||question.length()>4000){a.toast("Enter up to 4,000 characters.");return;}
            JSONArray history=new JSONArray();int length=0,start=h.length();
            while(start>=2&&start>h.length()-12){
                int next=row(h,start-1).optString("content").length()+row(h,start-2).optString("content").length();
                if(next>12000||length+next>38000)break;length+=next;start-=2;
            }
            for(int i=start;i<h.length();i++)history.put(h.opt(i));
            int epoch=a.epoch;TextView reply=a.note("Thinking…");String uid=a.owner;
            a.task(()->{
                String result=api.chat(question,history,partial->a.ui.post(()->{if(a.valid(epoch))reply.setText(partial);}));
                if(result.trim().isEmpty())throw new IOException("Empty response. Try a shorter question.");
                h.put(obj("role","user","content",question)).put(obj("role","assistant","content",result));
                while(h.length()>60){h.remove(0);h.remove(0);}
                api.store.put(Rules.fileName(uid,"tutor"),h.toString());return true;
            },ok->chat(),e->{reply.setText("Reply interrupted. Check your balance before retrying.");a.error(e);});
        });
        if(h.length()>0)a.scroll.post(()->a.scroll.fullScroll(android.view.View.FOCUS_DOWN));
    }
    void ai(){
        a.page("Creative tools","Choose a tool");
        go("Essay writer","Start with a topic",()->prompt("essay","Essay writer","Topic","topic"));
        go("Humanizer","Improve your wording",()->prompt("rewrite","Humanizer","Text to revise","text"));
        go("Summarize","Turn a passage into notes",()->prompt("summary","Study summary","Text (50+ characters)","text"));
        go("Generate image","Create a diagram or illustration",()->prompt("image","Image generator","Describe the image","prompt"));
        go("AI flashcards","Create a deck for later review",()->prompt("cards","Generate cards","Subject or topic","topic"));
    }
    void prompt(String tool,String title,String hint,String key){
        a.page(title,"Uses your current allowance. Review AI answers for accuracy.");
        EditText input=a.field(hint,"",5);
        EditText words=tool.equals("essay")?a.number("Target word count",300):null;
        Spinner lang=Arrays.asList("essay","rewrite","university").contains(tool)?a.select("Language",new String[]{"English","Urdu","Roman Urdu"},"English"):null;
        Spinner job=tool.equals("teacher")?a.select("Purpose",new String[]{"assignment","worksheet","weak_topics","report_comment"},"assignment"):null;
        Spinner uni=tool.equals("university")?a.select("Tool",new String[]{"essay","assignment","research","presentation"},"essay"):null;
        a.btn("Generate",()->{
            if(val(input).isEmpty()){a.toast("Enter your material first.");return;}
            JSONObject payload=obj(key,val(input),"language",lang==null?null:choose(lang),"operation",job==null?null:choose(job),
                "tool",uni==null?null:choose(uni),"wordCount",words==null?null:Rules.count(val(words),3000),"essayType","expository");
            a.task(()->api.post(tool,payload),r->{
                if(tool.equals("cards")){a.replace(this::decks);return;}
                if(tool.equals("image")){String image=r.getJSONObject("data").getString("image");a.push(()->image(image));return;}
                String content=describe(r.has("data")?r.opt("data"):r.opt("result"),0).trim();
                a.push(()->output(title,content));
            });
        });
    }
    static String describe(Object o,int depth){
        if(o==null||o==JSONObject.NULL||depth>7)return "";
        StringBuilder text=new StringBuilder();
        if(o instanceof JSONArray){JSONArray ar=(JSONArray)o;for(int i=0;i<ar.length();i++)text.append(describe(ar.opt(i),depth+1)).append("\n");}
        else if(o instanceof JSONObject){
            JSONObject j=(JSONObject)o;Iterator<String> fields=j.keys();
            while(fields.hasNext()){
                String key=fields.next();
                if(Arrays.asList("id","provider","routeReason","saved","image_path","user_id","profile_id","ocr_provider","created_by").contains(key)||key.endsWith("_id"))continue;
                String item=describe(j.opt(key),depth+1).trim();if(item.isEmpty())continue;
                String label=key.replace('_',' ').replaceAll("([a-z])([A-Z])","$1 $2");
                if(!Arrays.asList("result","data","content","text").contains(key))text.append(label.toUpperCase(Locale.ROOT)).append("\n");
                text.append(item).append("\n\n");
            }
        }else text.append(o);
        return text.toString();
    }
    void output(String title,String text){
        a.page(title,"Result");
        a.note(text.isEmpty()?"No text returned.":text);
        a.btn("Edit as a note",()->a.push(()->editNote(null,title,text)));
        a.link("Bookmark",()->bookmark(text));
    }
    void image(String raw){
        a.page("Generated image","Review before sharing.");
        if(raw.startsWith("https://")){a.btn("Open image",()->a.external(raw));return;}
        a.task(()->{
            byte[] bytes=Base64.decode(raw.substring(raw.indexOf(',')+1),Base64.DEFAULT);
            BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);
            if(o.outWidth<=0||o.outHeight<=0||(long)o.outWidth*o.outHeight>16000000)throw new IOException("Unsupported image.");
            return BitmapFactory.decodeByteArray(bytes,0,bytes.length);
        },bmp->{if(bmp==null)throw new IOException("Unable to decode image.");
            ImageView v=new ImageView(a);v.setImageBitmap(bmp);v.setAdjustViewBounds(true);a.put(v);
            a.btn("Save image",()->a.createFile("image/png","Study.png",uri->a.task(()->{
                try(OutputStream out=a.getContentResolver().openOutputStream(uri)){if(out==null||!bmp.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("Could not save image.");}
                return true;
            },ok->a.toast("Saved"))));
        });
    }
    byte[] photo(android.net.Uri uri,int limit)throws Exception{
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
        try(InputStream s=a.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(s,null,o);}
        if(o.outWidth<=0)throw new IOException("Select a valid image.");
        o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>limit)o.inSampleSize*=2;
        o.inJustDecodeBounds=false;Bitmap image;
        try(InputStream s=a.getContentResolver().openInputStream(uri)){image=BitmapFactory.decodeStream(s,null,o);}
        if(image==null)throw new IOException("Cannot open image.");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();image.compress(Bitmap.CompressFormat.JPEG,88,bytes);image.recycle();
        if(bytes.size()>7500000)throw new IOException("Image too large.");
        return bytes.toByteArray();
    }
    void scan(){
        a.page("Scan and solve","Send a question image to Study OCR and AI");
        Spinner kind=a.select("Material",new String[]{"textbook_page","handwritten","math","chemistry","biology","diagram"},"textbook_page");
        Spinner lang=a.select("Answer language",new String[]{"en","ur"},"en");
        a.note("Choose a clear page without personal details. Only the selected photo will be sent. Your Study allowance applies.");
        a.btn("Choose question image",()->a.pick("image/*",uri->{
            String k=choose(kind),l=choose(lang);
            a.confirm("Send selected photo?","Study will process the image and generate an explanation.","Scan",()->a.task(()->{
                return api.scan(photo(uri,2400),k,l).getJSONObject("data");
            },data->a.push(()->output("Solution",data.optString("ai_explanation")+"\n\nExtracted text\n"+data.optString("ocr_text")))));
        }));
    }
    void doubts(){
        a.page("Ask a Teacher","Academic questions from the Study community");
        a.btn("Ask a question",()->a.push(this::askDoubt));
        a.link("Refresh questions",this::doubts);
        a.task(()->api.get("doubts"),response->{
            JSONArray questions=array(response,"data");
            if(questions.length()==0)a.note("No questions yet. Be the first to ask.");
            for(int i=0;i<questions.length();i++){
                JSONObject question=row(questions,i),profile=question.optJSONObject("profiles");
                JSONArray replies=array(question,"doubt_replies");
                String status=question.optBoolean("is_resolved")?"Resolved":"Waiting for a reply";
                a.card(question.optString("title"),str(profile,"full_name","Student")+"   ·   "+status+"   ·   "+replies.length()+" replies",
                    ()->a.push(()->openDoubt(question)));
            }
        });
    }
    void askDoubt(){
        a.page("Ask a Teacher","Keep personal details out of your question.");
        EditText title=a.field("Question title","",1),body=a.field("Describe your question","",7);
        a.btn("Post question",()->{
            String t=val(title),b=val(body);
            if(t.isEmpty()||b.isEmpty()||t.length()>160||b.length()>4000){a.toast("Add a title and question (up to 4,000 characters).");return;}
            a.confirm("Post this question?","The Study community can see it. Do not include private information.","Post",()->
                a.task(()->api.post("doubts",obj("title",t,"body",b)),result->{a.toast("Question posted");a.back();}));
        });
    }
    void openDoubt(JSONObject question){
        JSONObject profile=question.optJSONObject("profiles");
        a.page(question.optString("title"),str(profile,"full_name","Student")+"   ·   "+(question.optBoolean("is_resolved")?"Resolved":"Open"));
        a.note(str(question,"body",""));
        JSONArray replies=array(question,"doubt_replies");
        if(replies.length()==0)a.note("No replies yet. Check back later.");
        for(int i=0;i<replies.length();i++){
            JSONObject reply=row(replies,i),author=reply.optJSONObject("profiles");
            a.card(str(author,"full_name","Teacher"),str(reply,"body",""),null);
        }
        a.link("Refresh replies",()->a.replace(()->doubts()));
    }
    void revision(){
        a.page("Revision","Revisit your material");
        go("My notes","Write and edit private notes",this::notes);
        go("Flashcards","Build decks and review answers",this::decks);
        go("Bookmarks","Saved for revision on this device",this::bookmarks);
        go("Test results","Review recent scores",a.practice::results);
        go("Adaptive practice","Start with your weakest recent test selections",a.practice::adaptive);
    }
    void bookmark(String text){
        JSONArray b=a.saved("stars");for(int i=0;i<b.length();i++)if(b.optString(i).equals(text)){a.toast("Already bookmarked");return;}
        b.put(text);a.save("stars",b.toString());a.toast("Saved for revision");
    }
    void bookmarks(){
        a.page("Bookmarks","Private to this account and device");
        JSONArray entries=a.saved("stars");
        for(int i=entries.length()-1;i>=0;i--){int index=i;String v=entries.optString(i);a.note(v);
            a.pair("Edit note",()->a.push(()->editNote(null,"Revision",v)),"Remove",()->{entries.remove(index);a.save("stars",entries.toString());bookmarks();});}
        if(entries.length()==0)a.note("Bookmark an answer or a topic to save it here.");
        a.btn("Open practice",()->a.push(()->a.practice.books(false)));
    }
    void notes(){notes(0);}
    void notes(int start){
        a.page("My notes","Private notes in your Study account");
        a.btn("New note",()->a.push(()->editNote(null,"","")));
        a.task(()->api.rows("notes",a.own()+"&select=id,title,content,updated_at&order=updated_at.desc&limit=41&offset="+start),arr->{
            if(arr.length()==0)a.note("No notes yet.");
            for(int i=0;i<Math.min(40,arr.length());i++){JSONObject j=row(arr,i);String body=j.optString("content");
                a.card(j.optString("title"),body.substring(0,Math.min(body.length(),110)),()->a.push(()->editNote(j.optString("id"),j.optString("title"),body)));}
            if(arr.length()>40)a.link("More notes",()->a.push(()->notes(start+40)));
        });
    }
    void editNote(String id,String title,String body){
        a.page(id==null?"Create note":"Edit note","Saved to your Study account");
        EditText name=a.field("Title",title,1),content=a.field("Notes",body,8);
        String scope=id==null?null:a.own()+"&id=eq."+enc(id);
        a.btn("Save note",()->{
            if(val(name).isEmpty()||val(content).isEmpty()){a.toast("Title and notes are required.");return;}
            JSONObject j=obj("title",val(name),"content",val(content),"user_id",a.owner,"updated_at",Instant.now().toString());
            a.task(()->api.write("notes",scope,j),ok->{a.toast("Note saved");a.back();});
        });
        if(id!=null)a.link("Delete note",()->a.confirm("Delete this note?","This also removes it from your Study account.","Delete",()->a.task(()->api.write("notes",scope,null),ok->a.back())));
    }
    void decks(){
        a.page("Flashcards","Recall first, then check the answer");
        a.pair("Create deck",()->a.push(this::newDeck),"AI deck",()->a.push(()->prompt("cards","Create deck","Topic","topic")));
        a.task(()->api.rows("flashcard_decks",a.own()+"&select=id,name,description&order=updated_at.desc&limit=100"),decks->{
            if(decks.length()==0)a.note("Create your first deck.");
            for(int i=0;i<decks.length();i++){JSONObject d=row(decks,i);a.card(d.optString("name"),str(d,"description","Review and add cards"),()->a.push(()->deck(d)));}
        });
    }
    void newDeck(){
        a.page("New deck","");EditText n=a.field("Deck name","",1);
        a.btn("Create",()->{if(val(n).isEmpty())return;JSONObject r=obj("user_id",a.owner,"name",val(n),"is_public",false,"total_cards",0);
            a.task(()->api.write("flashcard_decks",null,r),d->a.replace(()->deck(d)));});
    }
    void deck(JSONObject d){
        a.page(d.optString("name"),"Soonest review first");
        a.btn("Add a card",()->a.push(()->cardEditor(d,null)));
        a.task(()->api.rows("flashcards",a.own()+"&select=id,front,back,interval,repetitions,next_review_at&deck_id=eq."+enc(d.optString("id"))+"&order=next_review_at&limit=200"),rows->{
            if(rows.length()>0)a.link("Review "+rows.length()+" cards",()->a.push(()->review(rows,0)));
            for(int i=0;i<rows.length();i++){JSONObject j=row(rows,i);a.card(j.optString("front"),"Edit card",()->a.push(()->cardEditor(d,j)));}
        });
    }
    void cardEditor(JSONObject deck,JSONObject card){
        a.page("Study card",deck.optString("name"));EditText front=a.field("Front",str(card,"front",""),3),back=a.field("Answer",str(card,"back",""),4);
        a.btn("Save card",()->{
            if(val(front).isEmpty()||val(back).isEmpty()){a.toast("Both sides are required.");return;}
            JSONObject payload=obj("front",val(front),"back",val(back),"user_id",a.owner,"deck_id",deck.optString("id"),"next_review_at",Instant.now().toString());
            a.task(()->api.write("flashcards",card==null?null:a.own()+"&id=eq."+enc(card.optString("id")),payload),ok->a.back());
        });
    }
    void review(JSONArray rows,int i){
        a.page("Flashcard "+(i+1)+" / "+rows.length(),"Try to remember without looking");
        JSONObject c=row(rows,i);a.card(c.optString("front"),"",null);
        TextView reveal=a.button("Show answer",()->{},true);a.put(reveal);
        reveal.setOnClickListener(v->{a.body.removeView(reveal);a.note(c.optString("back"));
            a.pair("Try tomorrow",()->rate(rows,i,false),"I knew it",()->rate(rows,i,true));});
    }
    void rate(JSONArray rows,int i,boolean right){
        JSONObject c=row(rows,i);int interval=Rules.interval(c.optInt("interval"),right);
        JSONObject payload=obj("interval",Math.max(1,interval),"repetitions",right?c.optInt("repetitions")+1:0,
            "next_review_at",Instant.now().plusSeconds(86400L*Math.max(1,interval)).toString());
        a.task(()->api.write("flashcards",a.own()+"&id=eq."+enc(c.optString("id")),payload),ok->{
            if(i+1==rows.length()){a.toast("Review complete");a.back();}else a.replace(()->review(rows,i+1));});
    }
    void planner(){
        a.page("Study planner","Your checklist on this device");
        String key="plan_"+java.time.LocalDate.now();JSONArray tasks=a.saved(key);
        EditText text=a.field("Today's task","",1);
        a.btn("Add to today",()->{if(!val(text).isEmpty()){tasks.put(obj("task",val(text),"done",false));a.save(key,tasks.toString());planner();}});
        for(int i=0;i<tasks.length();i++){
            JSONObject x=row(tasks,i);CheckBox check=new CheckBox(a);check.setText(x.optString("task"));check.setTextColor(a.ink);check.setMinHeight(a.dp(48));
            check.setChecked(x.optBoolean("done"));check.setOnCheckedChangeListener((v,on)->{try{x.put("done",on);a.save(key,tasks.toString());}catch(Exception e){a.error(e);}});a.put(check);
        }
        a.section("Weekly routine");
        EditText topics=a.field("Subjects separated by commas","",2),hours=a.number("Hours per day",2);
        a.btn("Generate AI routine",()->{
            if(val(topics).isEmpty())return;
            JSONObject p=obj("preferences",obj("subjects",new JSONArray(Arrays.asList(val(topics).split(","))),"hoursPerDay",Rules.count(val(hours),16)));
            a.task(()->api.post("routine",p),r->{a.save("weekly",describe(r.opt("data"),0));planner();});
        });
        String routine=a.read("weekly");if(routine!=null)a.note(routine);
    }
    void quizResults(){
        a.page("Quiz Results","Review your quiz history.");
        a.link("Attempts on this device",()->a.push(a.practice::results));
        String query=a.own()+"&status=eq.COMPLETED&order=completed_at.desc&limit=20"
            +"&select=mode,completed_at,correct_count,score,questions";
        a.task(()->api.rows("quiz_sessions",query),sessions->{
            if(sessions.length()==0){
                a.note("No quiz results yet");
                a.btn("Start Practice",()->a.push(()->a.practice.books(false)));
                return;
            }
            for(int i=0;i<sessions.length();i++){
                JSONObject item=row(sessions,i);
                int score=item.optInt("score");
                String date=str(item,"completed_at","");
                if(date.length()>=10)date=date.substring(0,10);
                String detail=item.optInt("correct_count")+"/"+array(item,"questions").length()+" correct";
                if(!date.isEmpty())detail=date+"  ·  "+detail;
                LinearLayout card=a.card(str(item,"mode","Practice").replace('_',' ')+" Quiz",detail,null);
                int color=score>=70?0xff16a34a:score>=50?0xffd97706:0xffdc2626;
                TextView result=a.text(score+"%",18,color,true);
                a.add(card,result,4);
                ProgressBar bar=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
                bar.setProgress(score);
                bar.setProgressTintList(android.content.res.ColorStateList.valueOf(color));
                a.add(card,bar,0);
            }
        },failure->{
            a.note("Could not load quiz history.");
            a.btn("Retry",this::quizResults);
        });
    }

    void analytics(){
        a.page("My Analytics","Study trends and quiz performance");
        String student=enc(a.owner);
        a.task(()->{
            JSONArray weeks=api.rows("student_weekly_snapshots","student_id=eq."+student
                +"&select=week_start,study_minutes,average_score,quizzes_completed&order=week_start.desc&limit=8");
            JSONArray scores=api.rows("quiz_sessions","user_id=eq."+student
                +"&select=score&status=eq.COMPLETED&score=not.is.null&order=completed_at.desc&limit=100");
            return new JSONArray[]{weeks,scores};
        },data->{
            JSONArray weeks=data[0],scores=data[1];
            double total=0;
            for(int i=0;i<scores.length();i++)total+=row(scores,i).optDouble("score",0);
            String average=scores.length()==0?"—":Math.round(total/scores.length())+"%";
            a.dashboardRow(a.dashboardTile(String.valueOf(a.profile.optInt("xp")),"XP",a.accent,null),
                a.dashboardTile(a.profile.optInt("streak")+" days","Streak",0xffea580c,null));
            a.dashboardRow(a.dashboardTile(average,"Average score",a.accent,()->a.push(this::quizResults)),
                a.dashboardTile(studyDuration(a.profile.optLong("total_study_time")),"Study time",0xff399de3,null));
            a.link("Quiz Results ("+scores.length()+" scored)",()->a.push(this::quizResults));
            a.section("Weekly progress");
            if(weeks.length()==0)a.note("Your weekly summaries will appear here.");
            for(int i=0;i<weeks.length();i++){
                JSONObject week=row(weeks,i);
                LinearLayout box=a.card("Week of "+week.optString("week_start"),
                    week.optInt("study_minutes")+" min  ·  "+week.optInt("quizzes_completed")+" quizzes",null);
                if(week.isNull("average_score"))continue;
                int score=(int)Math.round(week.optDouble("average_score",0));
                a.add(box,a.text("Average score  "+score+"%",14,a.ink,true),4);
                ProgressBar bar=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
                bar.setProgressTintList(android.content.res.ColorStateList.valueOf(a.accent));
                bar.setProgress(score);
                a.add(box,bar,0);
            }
        },failure->{
            a.note("Could not load analytics.");
            a.btn("Retry",this::analytics);
            a.link("Quiz Results",()->a.push(this::quizResults));
        });
    }

    void progress(){
        a.page("My progress","Recent activity from Study");
        a.link("My Analytics",()->a.push(this::analytics));
        a.pair("Results",()->a.push(this::quizResults),"Achievements",()->a.push(a.school::achievements));
        a.task(()->api.rows("study_sessions",a.own()+"&select=date,type,duration,xp_earned&order=date.desc&limit=100"),list->{
            int xp=0;Map<String,Integer> counts=new LinkedHashMap<>();
            for(int i=0;i<list.length();i++){JSONObject s=row(list,i);String k=s.optString("type");xp+=s.optInt("xp_earned");counts.put(k,counts.getOrDefault(k,0)+1);}
            a.card(xp+" XP",list.length()+" most recent sessions",null);
            for(String k:counts.keySet()){
                a.note(k.replace('_',' ')+"   ·   "+counts.get(k)+" sessions");
                ProgressBar bar=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
                bar.setProgress(Rules.percent(counts.get(k),list.length()));a.put(bar);}
            for(int i=0;i<Math.min(list.length(),15);i++){JSONObject s=row(list,i);a.card(s.optString("date"),s.optString("type")+"     +"+s.optInt("xp_earned")+" XP",null);}
        });
    }
}
