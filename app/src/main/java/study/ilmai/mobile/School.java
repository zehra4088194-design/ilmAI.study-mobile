package study.ilmai.mobile;

import android.webkit.*;
import android.widget.*;
import android.net.Uri;
import android.view.ViewGroup;
import java.util.concurrent.atomic.AtomicBoolean;
import java.io.*;
import java.util.*;
import org.json.*;
import static study.ilmai.mobile.StudyApi.*;
import static study.ilmai.mobile.MainActivity.*;

final class School {
    final MainActivity a;final StudyApi api;
    School(MainActivity host){a=host;api=a.api;}
    void go(String s,Runnable r){a.link(s,()->a.push(r));}
    void list(String title,String table,String query,String name,String... columns){
        a.page(title,"Study account");
        a.task(()->api.rows(table,query+"&limit=100"),items->{
            if(items.length()==0)a.note("No records available.");
            for(int i=0;i<items.length();i++){
                JSONObject item=row(items,i);StringBuilder sub=new StringBuilder();
                for(String c:columns)if(!item.isNull(c))sub.append(c.replace('_',' ')).append("    ").append(item.optString(c)).append('\n');
                a.card(str(item,name,title),sub.toString().trim(),null);
            }
        });
    }
    void notifications(){
        a.page("Notifications","Latest messages from Study");
        a.link("Refresh inbox",this::notifications);
        a.task(()->api.rows("notifications",a.own()+"&select=id,title,message,created_at,is_read,link&order=created_at.desc&limit=60"),items->{
            if(items.length()==0)a.note("You’re up to date.");
            for(int i=0;i<items.length();i++){
                JSONObject n=row(items,i);boolean unread=!n.optBoolean("is_read");
                String session=Rules.liveNotification(n.optString("link"));
                Runnable view=()->a.push(()->new LiveClasses(a).lobby(session,str(n,"title","Live class")));
                Runnable open=session==null?this::notifications:view;
                a.card((unread?"●   ":"")+n.optString("title"),n.optString("message")+"\n"+n.optString("created_at").split("T")[0],
                    unread?()->a.task(()->api.write("notifications",a.own()+"&id=eq."+enc(n.optString("id")),obj("is_read",true)),ok->open.run()):session==null?null:view);
            }
        });
    }
    void chats(){
        a.page("Study buddies","Only approved contacts can chat");
        a.pair("Invite code",()->invite(false),"Accept code",()->a.push(()->accept(false)));
        go("New student contact",()->{
            a.page("Request study chat","Send a request to another student.");
            EditText address=a.field("Username or email","",1);
            a.btn("Send request",()->{String who=val(address);if(!who.isEmpty())a.task(()->api.post("chats",obj("recipientIdentifier",who)),r->a.back());});
        });
        a.task(()->api.get("chats"),data->{
            JSONArray contacts=array(data,"requests");if(contacts.length()==0)a.note("No chat requests yet.");
            for(int i=0;i<contacts.length();i++){
                JSONObject r=row(contacts,i);boolean received=a.owner.equals(r.optString("recipient_id"));
                String name=str(r.optJSONObject(received?"requester":"recipient"),"full_name","Student");
                String status=r.optString("status"),id=r.optString("id");
                a.card(name,status,"approved".equals(status)?()->a.push(()->thread(name,id,false)):null);
                if(received&&"pending".equals(status))a.pair("Accept",()->decide(id,"approved"),"Decline",()->decide(id,"declined"));
            }
        });
    }
    void decide(String id,String answer){a.task(()->api.action("PATCH","chats",obj("requestId",id,"status",answer)),ok->chats());}
    void invite(boolean family){
        a.task(()->api.post(family?"family-invite":"buddy-invite",obj()),r->{
            JSONObject data=r.getJSONObject("data");a.push(()->{a.page("Your invitation","Only share this with the intended person.");
                a.note(data.optString("code"));a.note("Expires   "+data.optString("expiresAt"));});
        });
    }
    void accept(boolean family){
        a.page("Accept invite",family?"Connect this student account to a parent":"Connect to a study buddy");
        EditText code=a.field("Invitation code","",1);
        a.btn("Accept invitation",()->{String s=val(code);if(!s.isEmpty())a.task(()->api.post(family?"family-accept":"buddy-accept",obj("inviteCode",s)),r->{a.toast("Invitation accepted");a.back();});});
    }
    void thread(String title,String id,boolean family){
        String path=family?"family":"messages",key=family?"linkId":"requestId";
        a.page(title,"Messages");
        EditText input=a.field("New message","",2);
        a.pair("Refresh",()->thread(title,id,family),"Send",()->{
            String s=val(input);if(s.isEmpty())return;
            a.task(()->api.post(path,obj(key,id,"content",s)),ok->thread(title,id,family));
        });
        a.task(()->api.get(path+"?"+key+"="+enc(id)),j->{
            JSONArray list=array(j,"messages");if(list.length()==0)a.note("No messages.");
            for(int i=list.length()-1;i>=0;i--){JSONObject m=row(list,i);a.card(a.owner.equals(m.optString("sender_id"))?"You":title,str(m,"content","Attachment on Study web"),null);}
        });
    }
    void family(){
        boolean parent="parent".equals(a.profile.optString("role"));
        a.page("Family",parent?"Linked students":"Linked parent accounts");
        if(parent)a.btn("Generate a student invite",()->invite(true));else go("Enter parent's invite code",()->accept(true));
        a.task(()->api.rows("parent_student_links","select=id,student_id,parent_id,linked_at&status=eq.approved&"+(parent?"parent_id":"student_id")+"=eq."+enc(a.owner)),list->{
            if(list.length()==0)a.note("No approved family links.");
            for(int i=0;i<list.length();i++){
                JSONObject link=row(list,i);String id=link.optString("id"),student=link.optString("student_id");
                String title=(parent?"Student ":"Parent ")+(i+1);
                a.card(title,"Messages    ·    "+str(link,"linked_at","Connected").split("T")[0],()->a.push(()->thread(title,id,true)));
                go("Goals for "+title,()->list("Family goals","parent_family_goals","select=title,progress_value,target_value,unit,due_date,status&student_id=eq."+enc(student)+"&parent_id=eq."+enc(link.optString("parent_id")),"title","progress_value","target_value","unit","due_date","status"));
                if(parent)go("Set a goal",()->goal(student));
            }
        });
    }
    void goal(String student){
        a.page("Study goal","Shared with the linked student");
        EditText title=a.field("Goal","",1),number=a.number("Target",5),unit=a.field("Unit","sessions",1);
        a.btn("Set goal",()->{JSONObject payload=obj("title",val(title),"studentId",student,"targetValue",Rules.count(val(number),10000),"unit",val(unit));
            a.task(()->api.post("family-goal",payload),ok->a.back());});
    }
    void studentApplications(){
        a.page("Student applications","Send a request to your school or college");
        a.btn("Write an application",()->a.push(this::newStudentApplication));
        a.link("Refresh applications",this::studentApplications);
        a.task(()->api.get("student-applications"),data->{
            JSONArray institutions=array(data,"institutions"),applications=array(data,"applications");
            if(institutions.length()==0)a.note("No active school or college connection was found. Join your institution first.");
            if(applications.length()==0)a.note("Your submitted applications will appear here.");
            for(int i=0;i<applications.length();i++){
                JSONObject item=row(applications,i);
                String sub=str(item,"status","Submitted").replace('_',' ')+"   ·   "+str(item,"application_type","general").replace('_',' ')+"\n"+str(item,"created_at","").split("T")[0];
                a.card(str(item,"subject","Application"),sub,()->a.push(()->showStudentApplication(item)));
            }
        });
    }
    void showStudentApplication(JSONObject item){
        a.page(str(item,"subject","Application"),str(item,"status","Submitted").replace('_',' '));
        String dates=str(item,"starts_on","");
        if(!dates.isEmpty())dates+="   to   "+str(item,"ends_on",dates);
        if(!dates.isEmpty())a.note("Dates   "+dates);
        a.note(str(item,"body",""));
        String response=str(item,"response_note","");
        if(!response.isEmpty())a.card("Institution response",response,null);
    }
    void newStudentApplication(){
        a.page("New application","Send it to your class incharge or principal");
        a.task(()->api.get("student-applications"),data->{
            JSONArray institutions=array(data,"institutions");
            if(institutions.length()==0){a.note("An active school or college connection is required before you can submit an application.");return;}
            String[] labels=new String[institutions.length()];
            for(int i=0;i<institutions.length();i++){
                JSONObject school=row(institutions,i);
                labels[i]=str(school,"name","Institution")+" — "+str(school,"className","")+" "+str(school,"sectionName","");
            }
            Spinner institution=a.select("Institution",labels,labels[0]);
            String[] types={"Sick leave","Leave application","Fee or payment request","Document request","General application"};
            String[] typeIds={"sick_leave","leave","fee_request","document_request","general"};
            Spinner applicationType=a.select("Application type",types,types[0]);
            Spinner recipient=a.select("Send to",new String[]{"Class incharge","Principal"},"Class incharge");
            institution.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
                public void onNothingSelected(android.widget.AdapterView<?> parent){}
                public void onItemSelected(android.widget.AdapterView<?> parent,android.view.View view,int position,long id){
                    JSONObject current=row(institutions,position);ArrayList<String> available=new ArrayList<>();
                    if(!str(current,"classInchargeId","").isEmpty())available.add("Class incharge");
                    if(!str(current,"principalId","").isEmpty())available.add("Principal");
                    if(available.isEmpty())available.add("No recipient available");
                    ArrayAdapter<String> adapter=new ArrayAdapter<>(a,android.R.layout.simple_spinner_item,available);
                    adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);recipient.setAdapter(adapter);
                }
            });
            EditText subject=a.field("Subject","",1),starts=a.field("From date (optional)","YYYY-MM-DD",1),ends=a.field("To date (optional)","YYYY-MM-DD",1);
            EditText body=a.field("Application text","",8);
            a.note("Review your application before sending. The recipient and linked guardian may be notified.");
            a.btn("Submit application",()->{
                JSONObject selected=row(institutions,institution.getSelectedItemPosition());
                String recipientLabel=String.valueOf(recipient.getSelectedItem());
                String recipientType="Principal".equals(recipientLabel)?"principal":"class_incharge";
                String recipientId=str(selected,"Principal".equals(recipientLabel)?"principalId":"classInchargeId","");
                String title=val(subject),text=val(body);
                String start=val(starts),end=val(ends);
                if(start.equals("YYYY-MM-DD"))start="";if(end.equals("YYYY-MM-DD"))end="";
                if(recipientId.isEmpty()){a.toast("This institution has no selected recipient. Choose another school or college.");return;}
                if(title.isEmpty()||text.isEmpty()){a.toast("Enter a subject and application text.");return;}
                try{
                    java.time.LocalDate from=start.isEmpty()?null:java.time.LocalDate.parse(start);
                    java.time.LocalDate to=end.isEmpty()?null:java.time.LocalDate.parse(end);
                    if(from!=null&&to!=null&&to.isBefore(from)){a.toast("The end date must be on or after the start date.");return;}
                }catch(java.time.format.DateTimeParseException invalid){a.toast("Enter dates in YYYY-MM-DD format.");return;}
                JSONObject payload=obj("institutionType",str(selected,"type","school"),"institutionId",selected.optString("id"),
                    "enrollmentId",selected.optString("enrollmentId"),"recipientType",recipientType,
                    "applicationType",typeIds[Math.max(0,Math.min(applicationType.getSelectedItemPosition(),typeIds.length-1))],
                    "subject",title,"body",text,"startsOn",start,"endsOn",end);
                a.confirm("Submit this application?","It will be sent to the selected institution.","Submit",()->
                    a.task(()->api.post("student-applications",payload),response->{a.toast("Application submitted");a.back();}));
            });
        });
    }
    void institution(){
        a.page("School and college","Workspaces linked to this account");
        go("Test Paper Studio",()->a.practice.books(true));
        go("Teacher AI assistant",()->a.tools.prompt("teacher","Teacher assistant","Class and instructions","input"));
        a.task(()->{
            JSONArray all=new JSONArray();
            for(String kind:new String[]{"school","college"}){
                JSONArray r=api.rows(kind+"_memberships","select=organization_id,member_role,"+kind+"_organizations(name)&status=eq.active&profile_id=eq."+enc(api.id()));
                for(int i=0;i<r.length();i++)all.put(row(r,i).put("kind",kind));
            }
            return all;
        },list->{
            if(list.length()==0)a.note("No linked institution. Independent teachers can use the studio above.");
            for(int i=0;i<list.length();i++){
                JSONObject m=row(list,i);String k=m.optString("kind"),org=m.optString("organization_id"),role=m.optString("member_role");
                String name=str(m.optJSONObject(k+"_organizations"),"name",k);
                a.card(name,role,()->a.push(()->campus(k,org,role,name)));
            }
        });
    }
    void campus(String kind,String org,String role,String name){
        a.page(name,role+"   ·   "+kind);
        boolean student="student".equals(role),school=kind.equals("school");
        String scope="organization_id=eq."+enc(org),q=scope+"&student_id=eq."+enc(a.owner);
        go("Notices",()->list("Notices",kind+"_announcements",scope+"&select=title,body,published_at&published_at=lte."+enc(java.time.Instant.now().toString())+"&order=published_at.desc","title","body","published_at"));
        if(student){
            go("Attendance",()->list("Attendance",kind+"_attendance_records",q+"&select=attendance_date,status,remarks&order=attendance_date.desc","attendance_date","status","remarks"));
            go("My marks",()->list("Exam marks",kind+"_exam_marks",q+"&select=marks_obtained,is_absent,remarks,entered_at&order=entered_at.desc","marks_obtained","entered_at","is_absent","remarks"));
            go("Fee records",()->list("Fees",kind+"_fee_invoices",q+"&select=voucher_number,total_amount,paid_amount,due_date,status&order=due_date.desc","voucher_number","total_amount","paid_amount","due_date","status"));
        }else{
            go("Teacher paper studio",()->a.practice.books(true));
            go("Teacher AI tools",()->a.tools.prompt("teacher","Classroom assistant","Class and instructions","input"));
            a.link("Full administration on web",()->a.external(school?"/school-admin":"/college-admin"));
        }
        a.section("Classes");
        a.task(()->api.rows(kind+(student?"_enrollments":"_sections"),student?q+"&select=section_id,roll_number&status=eq.active":scope+"&is_active=eq.true&select=id,name&order=name"),classes->{
            if(classes.length()==0)a.note("No active classes are available.");
            for(int i=0;i<classes.length();i++){
                JSONObject item=row(classes,i);String id=item.optString(student?"section_id":"id");
                String where=scope+"&section_id=eq."+enc(id);
                a.section(str(item,"name","Roll "+item.optString("roll_number")));
                go("Timetable",()->list("Weekly timetable",school?"school_timetable_entries":"college_timetable_slots",where+"&select=day_of_week,starts_at,ends_at,room,"+(school?"subject_name":"course_name")+"&order=day_of_week,starts_at",school?"subject_name":"course_name","day_of_week","starts_at","ends_at","room"));
                go("Assignments",()->assignments(kind,where,student));
            }
        });
    }
    void assignments(String kind,String where,boolean student){
        a.page("Assignments","Newest first");
        a.task(()->api.rows(kind.equals("school")?"school_homework":"college_assignments",where+"&select=id,title,due_at,instructions,max_marks&order=assigned_on.desc&limit=50"),rows->{
            if(rows.length()==0)a.note("Nothing assigned.");
            for(int i=0;i<rows.length();i++){
                JSONObject j=row(rows,i);a.card(j.optString("title"),str(j,"instructions","")+"\nDue    "+str(j,"due_at","No deadline"),null);
                if(student)go("Submit written response",()->{
                    a.page("Assignment",j.optString("title"));EditText t=a.field("Your answer","",6);
                    a.btn("Submit",()->{String answer=val(t);if(answer.isEmpty())return;
                        a.confirm("Submit assignment?","Your teacher will receive this answer.","Submit",()->
                        a.task(()->api.post("assignment",obj("kind",kind,"assignmentId",j.optString("id"),"text",answer)),ok->{a.toast("Submitted");a.back();}));});
                });
            }
        });
    }
    void university(){
        a.page("University","Writing, research and planning");
        go("Academic assistant",()->a.tools.prompt("university","University tools","Topic and instructions","topic"));
        go("Project builder",()->a.tools.prompt("project","Project builder","Describe your project","one_liner"));
        go("Weekly routine",a.tools::planner);go("Research notes",a.tools::notes);go("Summarize a text",()->a.tools.prompt("summary","Summary","Text to summarize","text"));
        a.link("University hub on web",()->a.external("/university-hub"));
    }
    void games(){
        a.page("Challenges","Play and practise");
        go("Quick maths",()->round(1,0));
        go("Class practice",()->a.practice.books(false));
        go("Competitions",()->list("Competitions","competitions","select=title,starts_at,ends_at,description,xp_reward&scope=eq.global&order=starts_at.desc","title","description","starts_at","ends_at","xp_reward"));
        a.link("Enter a live competition on web",()->a.external("/competitions"));
        go("My achievements",this::achievements);go("Leaderboard",this::leaders);
    }
    void round(int turn,int score){
        a.page("Quick maths","Round "+Math.min(10,turn)+" / 10    ·    Score "+score);
        if(turn>10){a.card("You scored "+score+" / 10","Personal practice",null);a.btn("Play again",()->round(1,0));return;}
        Random r=new Random();int x=2+r.nextInt(11),y=2+r.nextInt(11),correct=x*y;
        a.section(x+"  ×  "+y+"  =  ?");
        ArrayList<Integer> options=new ArrayList<>(Arrays.asList(correct,correct+x,correct-x,correct+1));Collections.shuffle(options);
        for(int v:options)a.link(String.valueOf(v),()->{a.toast(v==correct?"Correct":"Answer   "+correct);round(turn+1,score+(v==correct?1:0));});
    }
    void leaders(){
        a.page("Leaderboard","Top learners");
        a.task(api::leaders,list->{for(int i=0;i<list.length();i++){JSONObject r=row(list,i);a.card("#"+r.optInt("rank")+"    "+str(r,"full_name","Learner"),r.optInt("xp")+" XP    ·    "+r.optInt("streak")+" day streak",null);}});
    }
    void achievements(){
        a.page("Achievements","Badges you earned");
        a.task(()->api.rows("user_achievements",a.own()+"&select=earned_at,achievements(name,description,xp_reward)&order=earned_at.desc"),list->{
            if(list.length()==0)a.note("Keep studying to earn your first badge.");
            for(int i=0;i<list.length();i++){JSONObject r=row(list,i).optJSONObject("achievements");a.card(str(r,"name","Achievement"),str(r,"description",""),null);}});
    }
    void kids(){
        a.page("Kids and Quran","Reading and learning");
        go("Stories",()->list("Stories","kids_stories","select=title,pages&order=title","title","pages"));
        go("Islamic studies",()->list("Lessons","kids_islamic_lessons","select=title,category,content&order=title","title","category","content"));
        go("Mental maths",()->round(1,0));
        a.btn("Log today’s Quran practice",()->a.confirm("Did you practise today?","This records today’s activity on Study.","Yes, record",()->a.task(()->api.post("quran",obj()),r->a.toast(r.optBoolean("alreadyDone")?"Already recorded":"Practice recorded"))));
        a.link("Live Quran classes on web",()->a.external("/quran"));
    }
    void projects(){
        a.page("Projects","Interactive learning");
        a.card("Space Exploration","Explore our solar system and beyond",()->a.push(()->project("space-exploration")));
        a.card("Plants","Explore leaves, plant cells and photosynthesis",()->a.push(()->project("plants")));
        go("AI project builder",()->a.tools.prompt("project","Project builder","Your project idea","one_liner"));
    }
    void project(String slug){projectOverview(slug,false);}
    void projectOverview(String slug,boolean failed){
        boolean plants="plants".equals(slug);
        a.page(plants?"Plants":"Space Exploration","Interactive project · available offline");
        if(failed)a.note("The interactive renderer could not continue on this device. You can still read the lesson below or try again.");
        a.btn(failed?"Try interactive 3D again":"Open interactive 3D",()->a.push(()->renderProject(slug)));
        a.section(plants?"Quick lesson: plant life":"Quick lesson: our solar system");
        if(plants){
            a.card("Roots","Absorb water and mineral nutrients, and help anchor a plant.",null);
            a.card("Leaves","Use light energy to make sugars through photosynthesis. Gas exchange occurs through tiny openings called stomata.",null);
            a.card("Flowers and seeds","Flowers support reproduction in flowering plants. Seeds contain a young plant and can develop into a new plant.",null);
            a.card("From cell to ecosystem","Plant cells contain structures such as a cell wall and, in photosynthetic tissues, chloroplasts. Plants provide food and habitat in ecosystems.",null);
        }else{
            a.card("The Sun","A star at the centre of our solar system. Its gravity keeps the planets in orbit.",null);
            a.card("Inner planets","Mercury, Venus, Earth and Mars are rocky planets.",null);
            a.card("Outer planets","Jupiter and Saturn are gas giants; Uranus and Neptune are ice giants.",null);
            a.card("Beyond the planets","Asteroids, comets, dwarf planets and many other objects orbit the Sun.",null);
        }
        a.link("Open project on Study web",()->a.external("/projects/"+slug));
    }
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    void renderProject(String slug){
        // Only bundled lessons are allowed. No account data or JS bridge enters the renderer.
        a.page(slug.equals("plants")?"Plants":"Space Exploration","Interactive 3D");
        String prefix="/project-experiences/"+slug+"/",domain="appassets.androidplatform.net";
        try(InputStream ignored=a.getAssets().open(prefix.substring(1)+"index.html")){}
        catch(IOException e){a.replace(()->projectOverview(slug,true));return;}
        WebView view=new WebView(a);WebSettings settings=view.getSettings();
        settings.setJavaScriptEnabled(true);settings.setAllowContentAccess(false);settings.setAllowFileAccess(false);
        settings.setBlockNetworkLoads(true);settings.setDomStorageEnabled(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        int generation=a.epoch;AtomicBoolean released=new AtomicBoolean(false);
        Runnable close=()->{
            if(!released.compareAndSet(false,true))return;
            if(view.getParent() instanceof ViewGroup)((ViewGroup)view.getParent()).removeView(view);
            view.destroy();
        };
        Runnable fallback=()->a.ui.post(()->{if(a.valid(generation)){close.run();a.replace(()->projectOverview(slug,true));}});
        view.setWebViewClient(new WebViewClient(){
            public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
            @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                close.run();fallback.run();return true;
            }
            @Override public void onReceivedError(WebView v,WebResourceRequest r,WebResourceError error){
                if(r.isForMainFrame())fallback.run();
            }
            public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
                Uri u=r.getUrl();String p=u.getPath();
                if("https".equals(u.getScheme())&&domain.equals(u.getHost())&&p!=null&&p.startsWith(prefix)&&!p.contains("..")&&!p.contains("\\")){
                    String ext=MimeTypeMap.getFileExtensionFromUrl(u.toString());String mime=ext.equals("js")?"application/javascript":MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
                    try{return new WebResourceResponse(mime==null?"application/octet-stream":mime,"UTF-8",a.getAssets().open(p.substring(1)));}
                    catch(IOException ignored){}
                }
                return new WebResourceResponse("text/plain","UTF-8",403,"Denied",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
            }
        });
        a.body.addView(view,-1,Math.max(a.dp(320),a.getResources().getDisplayMetrics().heightPixels-a.dp(240)));
        a.release=close;
        a.scroll.post(()->{if(a.valid(generation)&&!released.get()){ViewGroup.LayoutParams p=view.getLayoutParams();p.height=Math.max(a.dp(320),a.scroll.getHeight()-a.dp(20));view.setLayoutParams(p);}});
        view.loadUrl("https://"+domain+prefix+"index.html");
    }
}
