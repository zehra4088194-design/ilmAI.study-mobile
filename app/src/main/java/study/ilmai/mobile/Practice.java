package study.ilmai.mobile;

import android.widget.*;
import android.view.*;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.text.*;
import android.content.Intent;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.util.*;
import static study.ilmai.mobile.StudyApi.*;
import static study.ilmai.mobile.MainActivity.*;

final class Practice {
    final MainActivity a;
    final StudyApi api;
    final String[] kinds={"mcq","short","long","numerical"};
    final String[] labels={"Multiple choice","Short questions","Long questions","Numericals"};
    Practice(MainActivity host){a=host;api=a.api;}
    void books(boolean teacher){books(teacher,null);}
    void books(boolean teacher,String requested){
        a.page(teacher?"Test Paper Studio":"Practice & Tests","Checking the available question banks");
        a.task(()->api.get("syllabus?scope=modes"),modes->{
            boolean full=modes.optBoolean("fullAllowed"),smart=modes.optBoolean("smartAllowed");
            String scope=PracticeScope.select(requested,full,smart);
            if(scope.isEmpty()){a.note("No question bank is currently available.");return;}
            renderBooks(teacher,scope,full,smart);
            if(requested!=null&&!scope.equals(requested))a.toast("That bank is no longer available. Showing "+(PracticeScope.isFull(scope)?"Full syllabus":"Smart Syllabus")+".");
        });
    }
    void renderBooks(boolean teacher,String scope,boolean fullAllowed,boolean smartAllowed){
        final boolean full=PracticeScope.isFull(scope);
        a.page(teacher?"Test Paper Studio":"Practice & Tests",full?"Full syllabus · verified current textbook questions":"Smart Syllabus · approved enabled questions only");
        a.section("Question bank");
        if(fullAllowed&&smartAllowed){
            if(full){a.note("Selected: Full syllabus");a.btn("Switch to Smart Syllabus",()->a.replace(()->books(teacher,"smart")));}
            else{a.note("Selected: Smart Syllabus");a.btn("Switch to Full syllabus",()->a.replace(()->books(teacher,"full")));}
        }else a.note(full?"Full syllabus is available":"Smart Syllabus is available; Full is disabled by the administrator.");
        if(teacher)a.link("Previous papers",()->a.push(this::past));
        else a.pair("Reading material",()->a.push(()->a.vault.subjects()),"My results",()->a.push(this::results));
        if(!teacher)a.link("Adaptive practice",()->a.push(this::adaptive));
        if(full&&!teacher&&a.profile!=null)a.link("Class or board settings",()->a.push(a::editProfile));
        EditText filter=a.field("Filter by subject, board or class","",1);
        LinearLayout list=a.col();a.put(list);
        a.task(()->api.get(PracticeScope.catalog(scope,teacher,null)),j->{
            JSONArray books=array(j,"books");
            Runnable refresh=()->{
                list.removeAllViews();
                String needle=val(filter).toLowerCase(Locale.ROOT);
                for(int i=0;i<books.length();i++){
                    JSONObject b=row(books,i);String title=str(b,"subject_name",b.optString("title"));
                    String meta=b.optString("grade_level").replace('_',' ')+"  ·  "+b.optString("board");
                    if(!(title+" "+meta).toLowerCase(Locale.ROOT).contains(needle))continue;
                    TextView v=a.button(title+"\n"+meta,()->a.push(()->chapters(b,teacher,scope)),false);v.setGravity(Gravity.START);a.add(list,v,9);
                }
                if(list.getChildCount()==0)a.add(list,a.text(full&&books.length()==0&&!teacher?"No verified Full textbooks are available for your saved study level yet.":"No available books match.",15,a.muted,false),8);
            };
            filter.addTextChangedListener(new TextWatcher(){
                public void onTextChanged(CharSequence s,int st,int be,int c){refresh.run();}
                public void beforeTextChanged(CharSequence s,int st,int c,int af){}
                public void afterTextChanged(Editable e){}
            });refresh.run();
        });
    }
    void chapters(JSONObject b,boolean teacher,String scope){
        boolean full=PracticeScope.isFull(scope);
        a.page(str(b,"subject_name","Chapters"),full?"Full syllabus · choose current textbook chapters":"Smart Syllabus · select chapters or open an enabled branch");
        String book=b.optString("id");
        a.task(()->api.get(PracticeScope.catalog(scope,teacher,book)),r->{
            JSONArray nodes=array(r,"nodes");JSONObject available=r.optJSONObject("availability");Set<String> selected=new LinkedHashSet<>();
            a.btn(teacher?"Build from selected chapters":"Test selected chapters",()->{
                if(selected.isEmpty()){a.toast("Choose at least one chapter.");return;}
                JSONArray ids=new JSONArray(selected);
                a.push(()->form(b,ids,null,teacher,available,scope));
            });
            if(!teacher)a.link("Make a guess paper",()->{
                JSONArray ids=new JSONArray();
                if(available!=null)for(int i=0;i<nodes.length();i++){
                    JSONObject n=row(nodes,i);
                    if(n.isNull("parent_id")&&n.optBoolean("effective_enabled")&&available.has(n.optString("id"))){JSONObject totals=available.optJSONObject(n.optString("id"));int total=0;if(totals!=null)for(String k:kinds)total+=totals.optInt(k);if(total>0)ids.put(n.optString("id"));}
                }
                if(ids.length()==0){a.toast(full?"No verified full chapters available.":"No approved chapters available.");return;}
                a.push(()->guess(b,ids,available,scope));
            });
            for(int i=0;i<nodes.length();i++){
                JSONObject n=row(nodes,i);
                if(!n.isNull("parent_id")||!n.optBoolean("effective_enabled"))continue;
                String id=n.optString("id");JSONObject totals=available==null?null:available.optJSONObject(id);
                if(totals==null){if(full)a.note(n.optString("title")+" · No verified questions yet");continue;}
                int bankTotal=0;for(String k:kinds)bankTotal+=totals.optInt(k);
                if(bankTotal==0){if(full)a.note(n.optString("title")+" · No verified questions yet");continue;}
                CheckBox c=new CheckBox(a);c.setText((n.isNull("number")?"":n.optString("number")+"  ")+n.optString("title"));c.setMinHeight(a.dp(48));c.setTextColor(a.ink);c.setTextSize(16);
                c.setOnCheckedChangeListener((v,yes)->{if(yes)selected.add(id);else selected.remove(id);});a.add(a.body,c,3);
                StringBuilder caption=new StringBuilder();
                for(String k:kinds)if(totals.optInt(k)>0)caption.append(totals.optInt(k)).append(' ').append(k).append("   ");
                if(teacher||full)a.note(caption.toString());
                else a.card("Topics and exercises",caption.toString(),()->a.push(()->branch(b,n,nodes)));
            }
            if(available==null||available.length()==0)a.note(full?"No verified current questions for this book yet.":"No approved questions for this book yet.");
        });
    }
    void guess(JSONObject b,JSONArray chapters,JSONObject available,String scope){
        a.page("Guess paper",PracticeScope.isFull(scope)?"Mixed practice from current verified chapters":"Mixed practice from enabled chapters");
        a.note("This practice paper samples saved verified questions. It cannot predict your exam.");
        JSONObject counts=obj();int[] caps={10,5,2,2};
        try{for(int i=0;i<4;i++){
            int total=0;
            for(int j=0;j<chapters.length();j++)total+=available.getJSONObject(chapters.getString(j)).optInt(kinds[i]);
            int n=Math.min(caps[i],total);counts.put(kinds[i],n);if(n>0)a.card(labels[i],n+" questions",null);
        }}catch(JSONException ex){a.error(ex);return;}
        a.btn("Start paper",()->a.task(()->api.post("syllabus",obj("scope",scope,"bookId",b.optString("id"),"chapterIds",chapters,"counts",counts)),r->{
            begin(r,b,chapters,null,counts,scope);
        }));
    }
    void branch(JSONObject b,JSONObject parent,JSONArray nodes){
        a.page(str(parent,"title","Topic"),"Practice chapters, topics, exercises or parts");
        a.btn("Practice this selection",()->a.push(()->form(b,null,parent,false,null,"smart")));
        for(int i=0;i<nodes.length();i++){
            JSONObject n=row(nodes,i);
            if(n.optBoolean("effective_enabled")&&parent.optString("id").equals(n.optString("parent_id")))
                a.card(str(n,"number","")+"  "+n.optString("title"),"Open selection",()->a.push(()->branch(b,n,nodes)));
        }
    }
    void form(JSONObject b,JSONArray chapters,JSONObject n,boolean teacher,JSONObject availability,String scope){
        a.page(teacher?"Paper settings":"Practice settings",(PracticeScope.isFull(scope)?"Full syllabus · ":"Smart Syllabus · ")+(n==null?chapters.length()+" chapter(s)":n.optString("title")));
        EditText title=teacher?a.field("Title","Subject test",1):null;
        EditText institution=teacher?a.field("Institution (optional)","",1):null;
        EditText duration=teacher?a.number("Time in minutes",45):null;
        EditText[] counts=new EditText[4];int[] limits={50,30,20,20};
        boolean defaultChosen=false;
        for(int i=0;i<4;i++){
            int total=0;
            if(availability!=null)for(int k=0;k<chapters.length();k++){
                JSONObject c=availability.optJSONObject(chapters.optString(k));if(c!=null)total+=c.optInt(kinds[i]);
            }
            int chosen=availability==null?(i==0?1:0):!defaultChosen?Math.min(5,total):0;
            defaultChosen|=chosen>0;
            if(availability!=null)limits[i]=Math.min(limits[i],total);
            counts[i]=a.number(labels[i]+"   ·   up to "+limits[i],chosen);
        }
        if(teacher)a.note("Free teachers can opt in to two rewarded ads when available. Paid teachers skip this step. You can edit the generated paper before printing.");
        a.btn(teacher?"Create editable paper":"Begin test",()->{
            int[] nums=new int[4];int sum=0;
            for(int i=0;i<4;i++){nums[i]=Rules.count(val(counts[i]),limits[i]);sum+=nums[i];}
            if(sum==0){a.toast("Request at least one question.");return;}
            if(teacher){
                int minutes=Rules.count(val(duration),240);if(minutes==0){a.toast("Enter the duration.");return;}
                JSONObject body=obj("title",val(title),"institutionName",val(institution),"timeAllowed",minutes,
                    "subjectId",b.optString("subject_id"),"board",b.optString("board"),"gradeLevel",b.optString("grade_level"),
                    PracticeScope.bookField(scope),b.optString("id"),PracticeScope.chaptersField(scope),chapters,
                    "mcqCount",nums[0],"shortCount",nums[1],"longCount",nums[2],"numericalCount",nums[3]);
                a.services.paper(body,p->openPaper(p));return;
            }
            JSONObject payload=obj("scope",scope,"bookId",b.optString("id"),"chapterIds",chapters,"nodeId",n==null?null:n.optString("id"),
                "counts",obj("mcq",nums[0],"short",nums[1],"long",nums[2],"numerical",nums[3]));
            a.task(()->api.post("syllabus",payload),r->{
                begin(r,b,chapters,n,payload.getJSONObject("counts"),scope);});
        });
    }
    void begin(JSONObject response,JSONObject book,JSONArray chapters,JSONObject node,JSONObject counts,String scope)throws JSONException{
        if(!scope.equals(response.optString("scope","smart")))throw new JSONException("The server returned a different question bank. Try again after refreshing Study.");
        String id=response.getString("attemptId");
        JSONObject selection=obj("id",id,"scope",scope,"bookId",book.optString("id"),"name",str(book,"subject_name",str(book,"name","Practice")),
            "chapterIds",chapters,"nodeId",node==null?null:node.optString("id"),"available",counts.optInt("mcq"),
            "label",node==null?(chapters==null?"Selected topic":chapters.length()+" chapter(s)"):node.optString("title"));
        a.save("pending",id);a.save("selection",selection.toString());a.save("draft","");
        a.replace(()->attempt(response));
    }
    JSONObject matching(String name,String id){
        try{JSONObject x=new JSONObject(a.read(name));if(id.equals(x.optString("id")))return x;}catch(Exception ignored){}
        return obj();
    }
    void adaptive(){
        a.page("Adaptive practice","Recent selections ranked by MCQ accuracy");
        a.note("Shorter sets revisit the same Full or Smart question bank used in your earlier test.");
        JSONArray history=a.saved("results");
        Set<String> seen=new HashSet<>();List<JSONObject> choices=new ArrayList<>();
        for(int i=0;i<history.length();i++){
            JSONObject r=row(history,i),s=r.optJSONObject("selection");
            if(s==null||s.optInt("available")==0||r.optInt("total")<=0||s.optString("bookId").isEmpty())continue;
            String where=PracticeScope.saved(s.optString("scope"))+":"+s.optString("bookId")+":"+s.optString("chapterIds")+":"+s.optString("nodeId");
            if(seen.add(where))choices.add(r);
        }
        choices.sort(Comparator.comparingInt((JSONObject r)->Rules.percent(r.optInt("score"),r.optInt("total"))));
        if(choices.isEmpty())a.note("Complete a test with multiple-choice questions to see suggestions.");
        for(JSONObject r:choices){
            JSONObject s=r.optJSONObject("selection");
            int score=r.optInt("score"),total=r.optInt("total");
            int count=Rules.adaptiveCount(score,total,s.optInt("available"));
            String scope=PracticeScope.saved(s.optString("scope"));
            a.card(s.optString("name")+"   ·   "+s.optString("label")+"   ·   "+(PracticeScope.isFull(scope)?"Full":"Smart"),Rules.percent(score,total)+"% last time    ·    "+count+" MCQs",
                ()->a.confirm("Start a new attempt?","This counts towards your Study test limit.","Start",()->{
                    JSONArray chapters=s.optJSONArray("chapterIds");
                    JSONObject node=s.isNull("nodeId")?null:obj("id",s.optString("nodeId"),"title",s.optString("label"));
                    JSONObject counts=obj("mcq",count,"short",0,"long",0,"numerical",0);
                    JSONObject body=obj("scope",scope,"bookId",s.optString("bookId"),"chapterIds",chapters,"nodeId",s.opt("nodeId"),"counts",counts);
                    a.task(()->api.post("syllabus",body),resp->begin(resp,obj("id",s.optString("bookId"),"name",s.optString("name")),
                        chapters,node,obj("mcq",s.optInt("available")),scope));
                }));
        }
        a.link("Choose another subject",()->a.root("Study",()->books(false)));
    }
    JSONObject collect(Map<String,View> answers){
        JSONObject selected=obj();
        try{for(Map.Entry<String,View> e:answers.entrySet()){
            View v=e.getValue();
            if(v instanceof RadioGroup){RadioGroup g=(RadioGroup)v;if(g.getCheckedRadioButtonId()!=-1)selected.put(e.getKey(),g.indexOfChild(g.findViewById(g.getCheckedRadioButtonId())));}
            else selected.put(e.getKey(),val((EditText)v));
        }}catch(JSONException e){throw new IllegalArgumentException(e);}
        return selected;
    }
    void resume(String id){
        String scope=PracticeScope.saved(matching("selection",id).optString("scope"));
        a.task(()->api.get("syllabus?scope="+scope+"&attemptId="+enc(id)),r->a.push(()->attempt(r)));
    }
    void attempt(JSONObject data){
        JSONArray questions=array(data,"questions");String id=data.optString("attemptId");
        String scope=PracticeScope.saved(data.optString("scope",matching("selection",id).optString("scope")));
        a.page("Practice",(PracticeScope.isFull(scope)?"Full syllabus":"Smart Syllabus")+" · "+questions.length()+" questions   ·   Save a draft or submit below");
        Map<String,View> answers=new LinkedHashMap<>();
        JSONObject draft=matching("draft",id).optJSONObject("answers");
        for(int i=0;i<questions.length();i++){
            JSONObject q=row(questions,i);String qid=q.optString("id");String text=q.optString("question_text");
            a.section((i+1)+". "+text);
            a.note(q.optString("question_type")+"    ·    "+q.optInt("marks",1)+" marks");
            if("mcq".equals(q.optString("question_type"))){
                RadioGroup group=new RadioGroup(a);JSONArray choices=array(q,"options");
                for(int k=0;k<choices.length();k++){RadioButton b=new RadioButton(a);b.setId(View.generateViewId());b.setText(choices.optString(k));b.setTextColor(a.ink);b.setMinHeight(a.dp(46));group.addView(b);}
                if(draft!=null){
                    int k=draft.optInt(qid,-1);if(k>=0&&k<group.getChildCount())group.check(group.getChildAt(k).getId());
                }
                a.put(group);answers.put(qid,group);
            }else answers.put(qid,a.field("Your answer",str(draft,qid,""),3));
            a.link("Bookmark for revision",()->a.tools.bookmark(text));
        }
        final String draftOwner=a.owner;
        Runnable persistAttempt=()->{
            if(draftOwner.isEmpty()||id.isEmpty())return;
            try{api.store.put(Rules.fileName(draftOwner,"draft"),obj("id",id,"answers",collect(answers)).toString());api.store.put(Rules.fileName(draftOwner,"pending"),id);}catch(Exception ignored){}
        };
        a.release=persistAttempt;
        a.link("Save and finish later",()->{
            persistAttempt.run();
            a.replace(this::results);
        });
        a.btn("Submit for checking",()->{
            JSONObject selected=collect(answers);
            a.confirm("Submit this attempt?","Written answers can be compared to the model answer after submission.","Submit",()->
                a.task(()->api.post("syllabus",obj("scope",scope,"action","submit","attemptId",id,"answers",selected)),r->{
                    JSONObject result=r.getJSONObject("result");a.release=null;a.save("pending","");a.save("draft","");
                    JSONObject record=obj("selection",matching("selection",id),"time",new Date().toString(),"score",result.optInt("score"),"total",result.optInt("total"),"count",questions.length());
                    JSONArray old=a.saved("results"),next=new JSONArray().put(record);for(int i=0;i<Math.min(old.length(),99);i++)next.put(old.opt(i));a.save("results",next.toString());
                    a.replace(()->review(result,questions,selected));
                }));
        });
    }
    void review(JSONObject result,JSONArray questions,JSONObject submitted){
        a.page("Review",result.optInt("total")>0?"MCQ score   "+result.optInt("score")+" / "+result.optInt("total"):"Written answers need review");
        JSONArray details=array(result,"details");
        for(int i=0;i<details.length();i++){
            JSONObject d=row(details,i),q=row(questions,i);String id=d.optString("id");
            if(!id.equals(q.optString("id")))continue;
            JSONArray choices=array(q,"options");boolean mcq=!d.isNull("correct");
            String mine=mcq?choices.optString(submitted.optInt(id,-1),"Unanswered"):str(submitted,id,"Unanswered");
            String ref=mcq?choices.optString(d.optInt("correctIndex",-1),""):str(d,"modelAnswer","Review with your teacher");
            a.card((i+1)+". "+q.optString("question_text"),(mcq?(d.optBoolean("correct")?"Correct":"Review this answer"):"Self-check")+"\nYour answer    "+mine+"\nReference    "+ref+"\n"+str(d,"explanation",""),null);
            if(mcq&&!d.optBoolean("correct"))a.link("Save to revision",()->a.tools.bookmark(q.optString("question_text")+"\n"+ref));
        }
        a.btn("Practice again",()->a.root("Study",()->books(false)));
    }
    void results(){
        a.page("Results","Recent attempts on this device");
        String pending=a.read("pending");if(pending!=null&&!pending.isEmpty())a.btn("Resume latest unfinished test",()->resume(pending));
        a.link("Adaptive practice",()->a.push(this::adaptive));
        JSONArray records=a.saved("results");if(records.length()==0)a.note("Submit a test to see your scores.");
        for(int i=0;i<records.length();i++){
            JSONObject r=row(records,i);a.card(r.optInt("count")+" questions",r.optString("time")+"\n"+(r.optInt("total")>0?"Objective marks   "+r.optInt("score")+" / "+r.optInt("total"):"Written practice"),null);
        }
    }
    void past(){
        a.page("Paper history","Reopen an approved paper");
        a.task(()->api.get("papers"),j->{JSONArray rows=array(j,"data");if(rows.length()==0)a.note("No saved papers.");
            for(int i=0;i<rows.length();i++){
                JSONObject test=row(rows,i);a.card(test.optString("title"),test.optString("subjectName")+"   ·   "+test.optInt("totalMarks")+" marks",()->a.task(()->api.get("paper?id="+enc(test.optString("id"))),r->{JSONObject p=r.getJSONObject("data");openPaper(p);}));
            }
        });
    }

    static class Item {
        String type,q,key;
        String[] options;int marks;
        Item(String type,String q,String[] options,String key,int marks){
            this.type=type;this.q=q;this.options=options;this.key=key;this.marks=marks;
        }
    }
    String manualKey(){
        String owner=api.id();
        if(owner.isEmpty())owner=a.owner.isEmpty()?"guest":a.owner;
        return Rules.fileName(owner,"manual-paper");
    }
    boolean hasManualDraft(){return api.store.get(manualKey())!=null;}
    static JSONObject newManualPaper(){return obj("title","Class assessment","timeAllowed",45,"institutionName","");}
    static JSONArray encodeItems(List<Item> items){
        JSONArray data=new JSONArray();
        for(Item x:items)data.put(obj("type",x.type,"question",x.q,"options",new JSONArray(Arrays.asList(x.options)),"answer",x.key,"marks",x.marks));
        return data;
    }
    static ArrayList<Item> decodeItems(JSONArray data){
        ArrayList<Item> items=new ArrayList<>();
        for(int i=0;i<Math.min(100,data.length());i++){
            JSONObject r=row(data,i);JSONArray options=array(r,"options");
            String[] choices=new String[Math.min(8,options.length())];for(int j=0;j<choices.length;j++)choices[j]=options.optString(j);
            String question=str(r,"question","");int marks=r.optInt("marks",0);
            if(question.isEmpty()||marks<1||marks>100)continue;
            items.add(new Item(str(r,"type","Custom"),question,choices,str(r,"answer",""),marks));
        }
        return items;
    }
    void persistManual(String key,JSONObject paper,List<Item> items)throws Exception{
        if(key==null)return;
        JSONObject snapshot=obj("version",1,"paper",obj("title",str(paper,"title","Class assessment"),"timeAllowed",paper.optInt("timeAllowed",45),"institutionName",str(paper,"institutionName","")),"questions",encodeItems(items));
        String raw=snapshot.toString();if(raw.length()>1_000_000)throw new IOException("This draft is too large. Shorten the questions.");
        api.store.put(key,raw);
    }
    void manualPaper(){
        String key=manualKey();String raw=api.store.get(key);
        JSONObject paper=newManualPaper();ArrayList<Item> items=new ArrayList<>();
        if(raw!=null)try{
            JSONObject saved=new JSONObject(raw);
            if(saved.optInt("version")==1){
                JSONObject p=saved.getJSONObject("paper");
                paper=obj("title",str(p,"title","Class assessment"),"timeAllowed",Math.max(1,Math.min(480,p.optInt("timeAllowed",45))),"institutionName",str(p,"institutionName",""));
                items=decodeItems(array(saved,"questions"));
            }
        }catch(JSONException e){a.toast("The existing draft could not be read. A new paper can be started.");}
        final JSONObject selected=paper;final ArrayList<Item> questions=items;
        a.push(()->display(selected,questions,key));
    }
    void openPaper(JSONObject paper){
        ArrayList<Item> items=new ArrayList<>();
        String[] sections={"mcqs","shortQuestions","longQuestions","numericalQuestions","letterQuestions","vocabQuestions","grammarQuestions","extraQuestions"};
        String[] names={labels[0],labels[1],labels[2],labels[3],"Letter","Vocabulary","Grammar","Additional question"};
        for(int k=0;k<sections.length;k++){
            JSONArray section=array(paper,sections[k]);
            for(int i=0;i<section.length();i++){
                JSONObject q=row(section,i);JSONArray opts=array(q,"opts");
                String[] choices=new String[opts.length()];for(int j=0;j<choices.length;j++)choices[j]=opts.optString(j);
                items.add(new Item(names[k],q.optString("q"),choices,k==0?opts.optString(q.optInt("correct",-1)):str(q,"modelAnswer",""),q.optInt("marks",1)));
            }
        }
        a.push(()->display(paper,items));
    }
    void display(JSONObject paper,ArrayList<Item> items){display(paper,items,null);}
    void display(JSONObject paper,ArrayList<Item> items,String draftKey){
        boolean online=!paper.optString("testId").isEmpty()&&a.profile!=null;
        boolean manual=draftKey!=null;
        a.page("Paper editor",online?"Edits apply to this export. The original stays in history.":manual?"Local draft · your questions stay on this device.":"Save your work as a PDF before leaving.");
        EditText title=a.field("Paper title",str(paper,"title","Assessment"),1);
        EditText minutes=a.number("Time in minutes",paper.optInt("timeAllowed",45));
        EditText institute=a.field("Institution (optional)",str(paper,"institutionName",""),1);
        int marks=0;for(Item x:items)marks+=x.marks;
        if(online)a.link("Assign original to my class",()->a.push(()->share(paper)));
        a.note(items.size()+" questions    ·    "+marks+" marks");
        Runnable keep=()->{
            int time=Rules.count(val(minutes),480);
            if(time==0)throw new IllegalArgumentException("Enter a duration greater than zero.");
            if(val(title).isEmpty())throw new IllegalArgumentException("Enter a paper title.");
            try{paper.put("title",val(title)).put("timeAllowed",time).put("institutionName",val(institute));}
            catch(JSONException e){throw new IllegalArgumentException(e);}
        };
        if(manual){
            Runnable save=()->{keep.run();try{persistManual(draftKey,paper,items);}catch(Exception e){throw new IllegalStateException("Unable to save this draft.",e);}};
            a.release=()->{try{save.run();}catch(Exception ignored){}};
            a.pair("Save draft",()->{save.run();a.toast("Draft saved on this device");},"Start new",()->a.confirm("Start a new paper?","This replaces your current local paper draft.","Start new",()->{
                a.release=null;api.store.remove(draftKey);a.replace(()->display(newManualPaper(),new ArrayList<>(),draftKey));
            }));
        }
        for(int i=0;i<items.size();i++){
            final int index=i;Item x=items.get(i);
            a.card((i+1)+". "+x.q,x.type+"   ·   "+x.marks+" marks   ·   Edit",()->{
                keep.run();a.push(()->modify(x,items,index,paper,draftKey));
            });
        }
        a.link("Add a question",()->{keep.run();if(items.size()>=100){a.toast("Maximum 100 questions per paper.");return;}a.push(()->modify(new Item("Custom","",new String[0],"",3),items,-1,paper,draftKey));});
        if(!items.isEmpty())a.pair("Student PDF",()->{keep.run();export(paper,items,false,manual);},"Answer key",()->{keep.run();a.confirm("Teacher copy","This PDF contains the answers. Keep it separate from student copies.","Save key",()->export(paper,items,true,manual));});
    }
    void share(JSONObject paper){
        a.page("Assign original","Unsaved export edits are excluded. The server checks the approved questions again.");
        a.task(()->api.rows("teacher_classes","select=id,name,grade_level&teacher_id=eq."+enc(a.owner)+"&order=name"),classes->{
            if(classes.length()==0)a.note("No linked teacher classes.");
            for(int i=0;i<classes.length();i++){
                JSONObject c=row(classes,i);
                a.card(c.optString("name"),c.optString("grade_level"),()->a.confirm("Assign paper to the whole class?",
                    "All enrolled students in "+c.optString("name")+" will receive the original test and a notification.","Assign",
                    ()->a.task(()->api.post("share",obj("testId",paper.optString("testId"),"classId",c.optString("id"))),
                        response->{a.toast("Assigned to "+response.optInt("count")+" students");a.back();})));
            }
        });
    }
    void modify(Item x,ArrayList<Item> items,int index,JSONObject paper,String draftKey){
        a.page(index<0?"Add question":"Edit question","Use a separate line for each part.");
        EditText question=a.field("Question and parts",x.q,4),options=a.field("Options, one per line (optional)",String.join("\n",x.options),3);
        EditText answer=a.field("Teacher answer only",x.key,3),marks=a.number("Marks",x.marks);
        Runnable done=()->{if(draftKey!=null)try{persistManual(draftKey,paper,items);}catch(Exception e){a.error(e);return;}a.stack.pop();a.replace(()->display(paper,items,draftKey));};
        a.btn("Save question",()->{
            int n=Rules.count(val(marks),100);if(val(question).isEmpty()||n==0){a.toast("Add text and marks.");return;}
            String[] opts=val(options).isEmpty()?new String[0]:val(options).split("\n");
            if(opts.length==1||opts.length>8){a.toast("Use 2–8 options or leave them blank.");return;}
            if(val(question).length()>12000||val(answer).length()>12000||val(options).length()>12000){a.toast("Keep each question, options and answer under 12,000 characters.");return;}
            x.marks=n;x.q=val(question);x.key=val(answer);x.options=opts;if(index<0)items.add(x);done.run();
        });
        if(index>=0)a.link("Remove question",()->a.confirm("Remove question?",draftKey==null?"The original approved paper will stay unchanged.":"This removes the question from your local paper.","Remove",()->{items.remove(index);done.run();}));
    }
    void export(JSONObject paper,ArrayList<Item> items,boolean key,boolean manual){
        String name=key?"Teacher-key.pdf":"Student-paper.pdf";
        a.createFile("application/pdf",name,uri->{
            String id=paper.optString("testId");
            a.task(()->{
                if(!manual){
                    if(id.isEmpty())throw new IOException("Reload the approved paper before exporting.");
                    api.get("paper?id="+enc(id)); // Revalidate the approved original before either export.
                }
                try(OutputStream out=a.getContentResolver().openOutputStream(uri,"wt")){
                    if(out==null)throw new IOException("Cannot open that document.");
                    print(out,paper,items,key);
                }return name;
            },v->a.toast("PDF saved"));
        });
    }
    static void print(OutputStream out,JSONObject paper,List<Item> items,boolean key)throws IOException{
        int marks=0;for(Item x:items)marks+=x.marks;
        StringBuilder body=new StringBuilder();
        if(!key)body.append("Name  ________________________        Roll no.  _______________\n\n");
        body.append(paper.optInt("timeAllowed")).append(" minutes       ·       ").append(marks).append(" marks\n\n");
        int i=1;for(Item x:items)body.append(i++).append(".   ").append(Rules.forPrint(x.q,x.options,x.key,key))
            .append("   [").append(x.marks).append("]\n\n");
        TextPaint p=new TextPaint(Paint.ANTI_ALIAS_FLAG);p.setColor(0xff192035);p.setTextSize(12);
        StaticLayout layout=StaticLayout.Builder.obtain(body,0,body.length(),p,505).setLineSpacing(3,1).setIncludePad(true).build();
        PdfDocument doc=new PdfDocument();try{
            int n=1,first=0;
            while(first<layout.getLineCount()){
                int last=first+1;
                while(last<layout.getLineCount()&&layout.getLineBottom(last)-layout.getLineTop(first)<=654)last++;
                PdfDocument.Page pg=doc.startPage(new PdfDocument.PageInfo.Builder(595,842,n).create());
                Canvas canvas=pg.getCanvas();TextPaint header=new TextPaint(p);
                header.setColor(0xff4033a0);header.setTypeface(Typeface.DEFAULT_BOLD);
                String label=key?"TEACHER KEY":"STUDENT COPY";
                canvas.drawText("ilmAI   /   "+label,45,42,header);
                header.setTextSize(18);canvas.drawText(TextUtils.ellipsize(paper.optString("title"),header,505,TextUtils.TruncateAt.END).toString(),45,70,header);
                header.setTextSize(11);canvas.drawText(TextUtils.ellipsize(str(paper,"institutionName","")+"   "+str(paper,"gradeLevel",""),header,505,TextUtils.TruncateAt.END).toString(),45,91,header);
                canvas.drawLine(45,101,550,101,header);canvas.save();
                canvas.clipRect(45,116,550,116+layout.getLineBottom(last-1)-layout.getLineTop(first));
                canvas.translate(45,116-layout.getLineTop(first));layout.draw(canvas);canvas.restore();
                canvas.drawText("ilmAI Study     •     "+label+"     /     "+n,45,804,header);
                doc.finishPage(pg);first=last;n++;
            }
            doc.writeTo(out);
        }finally{doc.close();}
    }
}
