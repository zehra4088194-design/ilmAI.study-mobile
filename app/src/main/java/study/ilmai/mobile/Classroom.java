package study.ilmai.mobile;

import android.widget.EditText;
import java.time.LocalDate;
import org.json.*;
import static study.ilmai.mobile.StudyApi.*;
import static study.ilmai.mobile.MainActivity.*;

final class Classroom {
    private final MainActivity a;
    private final boolean teacher;
    Classroom(MainActivity host){a=host;teacher=a.teacher();}
    void save(JSONObject data,Runnable next){
        a.task(()->a.api.post("classroom",data),r->{a.toast("Saved");next.run();});
    }
    void home(){
        a.page("My classes",teacher?"Independent teaching":"Enrolled classes");
        EditText field=a.field(teacher?"New class name":"Teacher’s join code","",1);
        a.btn(teacher?"Create class":"Join class",()->{
            String v=val(field);
            if(v.isEmpty()){a.toast("Enter "+(teacher?"a name":"a code"));return;}
            save(teacher?obj("action","create","name",v):obj("action","join","code",v),this::home);
        });
        String q=teacher?"teacher_id=eq."+enc(a.owner)+"&select=id,name,join_code&order=name":
            "student_id=eq."+enc(a.owner)+"&select=class_id,teacher_classes(name)&order=enrolled_at.desc";
        a.task(()->a.api.rows(teacher?"teacher_classes":"class_enrollments",q),classes->{
            if(classes.length()==0)a.note("No classes yet.");
            for(int i=0;i<classes.length();i++){
                JSONObject j=row(classes,i);
                String id=j.optString(teacher?"id":"class_id"),name=str(teacher?j:j.optJSONObject("teacher_classes"),"name","Class");
                a.card(name,teacher?"Join code    "+j.optString("join_code"):"Assignments and results",()->a.push(()->open(id,name)));
            }
        });
    }
    void open(String id,String name){
        a.page(name,teacher?"Classroom tools":"Your classroom");
        String where="class_id=eq."+enc(id);
        if(teacher){
            a.pair("Attendance",()->a.push(()->attendance(id)),"New task",()->a.push(()->compose(id)));
            a.link("Create a test",()->a.push(()->a.practice.books(true)));
        }else{
            a.link("My attendance",()->a.push(()->a.school.list("Attendance","class_attendance",where+"&student_id=eq."+enc(a.owner)+"&select=session_date,status&order=session_date.desc","session_date","status")));
        }
        a.link("Live classes",()->a.push(()->new LiveClasses(a).list(id)));
        a.section("Assignments");
        a.task(()->a.api.rows("class_assignments",where+"&select=id,title,description,due_date,max_marks&order=created_at.desc&limit=100"),items->{
            if(items.length()==0)a.note("No assignments yet.");
            for(int i=0;i<items.length();i++){
                JSONObject j=row(items,i);
                a.card(j.optString("title"),str(j,"due_date","Open")+"    ·    "+str(j,"max_marks","—")+" marks",()->a.push(()->responses(id,j)));
            }
        });
    }
    void compose(String id){
        a.page("New assignment","Everyone in this class can see the assignment.");
        EditText title=a.field("Title","",1),desc=a.field("Instructions","",5),marks=a.number("Maximum marks",10);
        a.btn("Post to class",()->{
            int n=Rules.count(val(marks),1000);
            if(n==0||val(title).isEmpty()||val(desc).isEmpty()){a.toast("Complete the assignment details.");return;}
            JSONObject data=obj("action","assignment","classId",id,"title",val(title),"body",val(desc),"marks",n);
            a.confirm("Post assignment?",val(title),"Post",()->save(data,a::back));
        });
    }
    void attendance(String id){
        String day=LocalDate.now().toString(),scope="class_id=eq."+enc(id);
        a.page("Attendance","Today    ·    "+day);
        a.task(()->{
            java.util.Map<String,String> status=new java.util.HashMap<>();
            JSONArray list=a.api.rows("class_attendance",scope+"&select=student_id,status&session_date=eq."+day);
            for(int i=0;i<list.length();i++){JSONObject r=row(list,i);status.put(r.optString("student_id"),r.optString("status"));}
            JSONArray people=a.api.rows("class_enrollments",scope+"&select=student_id,profiles(full_name)&order=enrolled_at");
            for(int i=0;i<people.length();i++){JSONObject r=row(people,i);r.put("status",status.get(r.optString("student_id")));}
            return people;
        },people->{
            if(people.length()==0)a.note("No enrolled students.");
            for(int i=0;i<people.length();i++){
                JSONObject j=row(people,i);
                String name=str(j.optJSONObject("profiles"),"full_name","Student "+(i+1));
                a.card(name,str(j,"status","Mark attendance"),()->{
                    String[] opts={"present","absent","late"};
                    new android.app.AlertDialog.Builder(a).setTitle(name+"    "+day).setItems(opts,(d,n)->
                        save(obj("action","attend","classId",id,"studentId",j.optString("student_id"),"day",day,"status",opts[n]),()->attendance(id))).show();
                });
            }
        });
    }
    void responses(String id,JSONObject job){
        String key=job.optString("id");
        a.page(job.optString("title"),str(job,"description",""));
        String q="assignment_id=eq."+enc(key)+"&select=id,submission_text,marks_awarded,graded_at,feedback,submitted_at"+
            (teacher?",profiles(full_name)":"&student_id=eq."+enc(a.owner))+"&order=submitted_at.desc";
        a.task(()->a.api.rows("assignment_submissions",q),rows->{
            if(rows.length()==0){
                if(teacher){a.note("No submissions yet.");return;}
                EditText answer=a.field("Your response","",6);
                a.btn("Submit",()->{
                    String s=val(answer);
                    if(s.isEmpty()){a.toast("Enter your response.");return;}
                    a.confirm("Submit your work?","Your teacher will receive this answer.","Submit",()->
                        save(obj("action","submit","classId",id,"assignment",key,"body",s),()->responses(id,job)));
                });
            }
            for(int i=0;i<rows.length();i++){
                JSONObject j=row(rows,i);
                String name=teacher?str(j.optJSONObject("profiles"),"full_name","Student "+(i+1)):"Your work";
                String grade=j.isNull("marks_awarded")?"Awaiting review":j.optString("marks_awarded")+" / "+str(job,"max_marks","—");
                a.card(name+"    ·    "+grade,str(j,"submission_text","Attachment on Study web")+"\n"+str(j,"feedback",""),
                    teacher?()->a.push(()->grade(id,job,j)):null);
            }
        });
    }
    void grade(String id,JSONObject job,JSONObject j){
        int max=job.optInt("max_marks",1000);
        a.page("Mark submission",str(j,"submission_text",""));
        EditText marks=a.number("Marks out of "+max,j.optInt("marks_awarded",0)),msg=a.field("Feedback",str(j,"feedback",""),4);
        a.btn("Save marks",()->{
            int n=Rules.count(val(marks),max);
            a.confirm("Send result?",n+" / "+max,"Send",()->save(obj("action","grade","classId",id,"assignment",job.optString("id"),
                "submission",j.optString("id"),"marks",n,"feedback",val(msg)),a::back));
        });
    }
}
