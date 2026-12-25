package study.ilmai.mobile;

import android.widget.*;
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
        a.task(()->api.rows("notifications",a.own()+"&select=id,title,message,created_at,is_read&order=created_at.desc&limit=60"),items->{
            if(items.length()==0)a.note("You’re up to date.");
            for(int i=0;i<items.length();i++){
                JSONObject n=row(items,i);boolean unread=!n.optBoolean("is_read");
                a.card((unread?"●   ":"")+n.optString("title"),n.optString("message")+"\n"+n.optString("created_at").split("T")[0],
                    unread?()->a.task(()->api.write("notifications",a.own()+"&id=eq."+enc(n.optString("id")),obj("is_read",true)),ok->notifications()):null);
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
            if("admin".equals(role)||"owner".equals(role))go("Administration",()->administration(kind,org,name));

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
                if(Arrays.asList("owner","admin","teacher").contains(role)){
                    go("Create assignment",()->createAssignment(kind,org,id));
                    go("Mark attendance",()->register(kind,org,id,java.time.LocalDate.now().toString()));
                }
            }
        });
    }
    void administration(String kind,String org,String name){
        a.page("Administration",name);
        String scope="organization_id=eq."+enc(org);
        go("Manage campuses",()->campuses(kind,org));
        go("Memberships",()->list("Members",kind+"_memberships",scope+"&select=member_role,status,profile_id&order=member_role","member_role","status","profile_id"));
        go("Attendance register",()->list("Attendance",kind+"_attendance_records",scope+"&select=student_id,attendance_date,status,remarks&order=attendance_date.desc","attendance_date","student_id","status","remarks"));
        go("Exam marks",()->list("Exam marks",kind+"_exam_marks",scope+"&select=student_id,marks_obtained,is_absent,remarks,entered_at&order=entered_at.desc","marks_obtained","student_id","is_absent","remarks"));
        go("Fee invoices",()->list("Invoices",kind+"_fee_invoices",scope+"&select=voucher_number,total_amount,paid_amount,due_date,status&order=due_date.desc","voucher_number","total_amount","paid_amount","due_date","status"));
        go("Institution directory",()->{
            a.page("Find institutions","Search schools and colleges");
            EditText query=a.field("Name","",1);
            LinearLayout results=a.col();
            a.btn("Search",()->{
                String q=val(query);
                if(q.length()<2){a.toast("Enter at least two characters.");return;}
                a.task(()->api.get("directory?q="+enc(q)).getJSONObject("data").getJSONArray("results"),items->{
                    results.removeAllViews();
                    if(items.length()==0)a.cardInto(results,"No institutions found",q,null);
                    for(int i=0;i<items.length();i++){
                        JSONObject item=row(items,i);
                        a.cardInto(results,item.getString("name"),item.getString("institutionType")+" · "+array(item,"campuses").length()+" campuses",null);
                    }
                });
            });
            a.put(results);
        });
        go("Publish notice",()->{
            a.page("New notice",name);
            EditText title=a.field("Title","",1),body=a.field("Message","",6);
            Spinner priority=a.select("Priority",new String[]{"normal","important","urgent"},"normal");
            a.btn("Publish",()->{
                if(val(title).isEmpty()||val(body).isEmpty()){a.toast("Enter a title and message.");return;}
                JSONObject notice=obj("organization_id",org,"title",val(title),"body",val(body),"priority",choose(priority),"created_by",a.owner,"published_at",java.time.Instant.now().toString());
                a.confirm("Publish to "+name+"?","Students, parents, teachers and staff will see this notice.","Publish",()->
                    a.task(()->api.write(kind+"_announcements",null,notice),ok->{a.toast("Notice published");a.back();}));
            });
        });
    }
    void campuses(String kind,String org){
        a.page("Campuses","Institution administration");
        go("Create campus",()->{
            a.page("New campus","Enter the details of the campus");
            EditText name=a.field("Name","",1),code=a.field("Campus code","",1),address=a.field("Address","",2),phone=a.field("Phone","",1);
            a.btn("Create campus",()->{
                if(val(name).isEmpty()||val(code).isEmpty()){a.toast("Enter a campus name and code.");return;}
                JSONObject payload=obj("organization_id",org,"name",val(name),"code",val(code),"address",val(address),"phone",val(phone));
                a.confirm("Create campus?",val(name)+" · "+val(code),"Create",()->
                    a.task(()->api.write(kind+"_campuses",null,payload),ok->a.back()));
            });
        });
        a.task(()->api.rows(kind+"_campuses","organization_id=eq."+enc(org)+"&select=name,code,address,phone,email,is_active&order=name"),items->{
            if(items.length()==0)a.note("No campuses yet.");
            for(int i=0;i<items.length();i++){
                JSONObject item=row(items,i);
                a.card(item.getString("name")+" · "+item.getString("code"),str(item,"address","")+"\n"+str(item,"phone","")+" "+str(item,"email","")+(item.optBoolean("is_active")?"":" · inactive"),null);
            }
        });
    }
    void createAssignment(String kind,String org,String section){
        a.page("New assignment","This class only");
        EditText title=a.field("Title","",1),instructions=a.field("Instructions","",4),due=a.field("Due date (YYYY-MM-DD)","",1),marks=a.field("Maximum marks","",1);
        a.btn("Assign to class",()->{
            if(val(title).isEmpty()){a.toast("Enter an assignment title.");return;}
            String deadline=null;
            int maximum;
            try{
                if(!val(due).isEmpty())deadline=java.time.LocalDate.parse(val(due)).atTime(23,59).atZone(java.time.ZoneId.systemDefault()).toInstant().toString();
                maximum=Integer.parseInt(val(marks));
                if(maximum<=0)throw new NumberFormatException();
            }catch(java.time.DateTimeException|NumberFormatException e){a.toast("Check the date and enter positive marks.");return;}
            JSONObject payload=obj("organization_id",org,"section_id",section,"title",val(title),"instructions",val(instructions),"max_marks",maximum,"due_at",deadline,"created_by",a.owner);
            a.confirm("Publish assignment?",val(title),"Publish",()->a.task(()->api.write(kind.equals("school")?"school_homework":"college_assignments",null,payload),ok->a.back()));
        });
    }
    void register(String kind,String org,String section,String date){
        String scope="organization_id=eq."+enc(org)+"&section_id=eq."+enc(section);
        a.page("Mark attendance",date);
        EditText day=a.field("Date (YYYY-MM-DD)",date,1);
        a.link("Load date",()->{
            try{
                String selected=java.time.LocalDate.parse(val(day)).toString();
                a.replace(()->register(kind,org,section,selected));
            }catch(java.time.DateTimeException invalid){a.toast("Enter a valid date.");}
        });
        String table=kind+"_attendance_records";
        String number=kind.equals("school")?"admission_number":"registration_number";
        a.task(()->new JSONArray[]{api.rows(kind+"_enrollments",scope+"&status=eq.active&select=student_id,roll_number,"+number+"&order=roll_number"),
            api.rows(table,scope+"&attendance_date=eq."+date+"&select=id,student_id,status,remarks")},rows->{
            Map<String,JSONObject> records=new HashMap<>();
            for(int i=0;i<rows[1].length();i++){
                JSONObject r=row(rows[1],i);
                records.put(r.getString("student_id"),r);
            }
            if(rows[0].length()==0)a.note("No active students.");
            for(int i=0;i<rows[0].length();i++){
                JSONObject student=row(rows[0],i);
                String id=student.getString("student_id"),label="Roll "+str(student,"roll_number","—")+" · "+student.optString(number);
                JSONObject record=records.get(id);
                a.card(label,str(record,"status","Unmarked")+"  "+str(record,"remarks",""),()->a.push(()->{
                    a.page(label,date);
                    Spinner status=a.select("Attendance",new String[]{"present","absent","late","excused","leave"},str(record,"status","present"));
                    EditText note=a.field("Remarks",str(record,"remarks",""),2);
                    a.btn("Save attendance",()->{
                        String filter=record==null?null:scope+"&student_id=eq."+enc(id)+"&id=eq."+enc(record.optString("id"));
                        JSONObject payload=obj("organization_id",org,"section_id",section,"student_id",id,"attendance_date",date,
                            "status",choose(status),"remarks",val(note),"marked_by",a.owner,"marked_at",java.time.Instant.now().toString());
                        a.task(()->api.write(table,filter,payload),ok->a.back());
                    });
                }));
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
        go("University Hub",new ResourceLibrary(a,true)::home);
    }
    void games(){
        a.page("Games","Play and practise");
        go("Redline Rush: Ocean Run",this::redlineRush);
        for (String[] game:new String[][]{{"quiz","Class MCQ Challenge"},{"dice","Logic Dice"},
                {"memory","Memory Matrix"},{"ludo","Ludo Dice Room"}}) {
            go(game[1],()->new GameRoom(a,game[0],game[1]).lobby());
        }
        go("Quick maths",()->round(1,0));
        go("Class practice",()->a.practice.books(false));
        go("Competitions",new Competitions(a)::home);
        go("My achievements",this::achievements);go("Leaderboard",this::leaders);
    }
    void redlineRush(){new Redline(a).menu();}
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
        go("Quran classes",new StudyWorkspace(a)::quran);
    }
    void projects(){
        a.page("Projects","Choose an experiment, mission or interactive world");
        a.tools.spaceSearch("Projects");
        spaceProjectOptions();
        a.section("Plant science");
        a.card("Plants","Explore leaves, plant cells and photosynthesis",()->a.push(()->project("plants")));
        a.section("Build your own");
        go("AI project builder",()->a.tools.prompt("project","Project builder","Your project idea","one_liner"));
    }
    void spaceProjectOptions(){
        a.section("Space experiments");
        for(SpaceTopic topic:SpaceTopic.values()){
            String title=topic==SpaceTopic.FABRIC?"3D Space Fabric · spacetime curvature":topic.title;
            a.card(title,topic.detail,()->a.push(()->new Labs(a,false).experiment(topic.index)));
        }
        a.section("Spacecraft and missions");
        a.tools.finder.missionHighlights();
        a.section("Explore the universe");
        a.card("Solar system in 3D","Rotate and explore planets directly",()->a.push(()->new LessonScene(a,false).open()));
        a.card("Space Exploration","Solar system lessons and the space codex",()->a.push(()->project("space-exploration")));
    }
    void project(String slug){
        boolean plants="plants".equals(slug);
        a.page(plants?"Plants":"Space Exploration","Interactive project · available offline");
        if(!plants)a.tools.spaceSearch("Space");
        a.btn("Explore in 3D",()->a.push(()->new LessonScene(a,plants).open()));
        go("Interactive labs",()->new Labs(a,plants).home());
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
    }
}
