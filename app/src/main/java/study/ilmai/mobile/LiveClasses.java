package study.ilmai.mobile;

import android.Manifest;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.view.View;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import static study.ilmai.mobile.StudyApi.*;
import static study.ilmai.mobile.MainActivity.*;

final class LiveClasses {
    final MainActivity a;
    final StudyApi api;
    LiveClasses(MainActivity host){a=host;api=a.api;}
    static String when(String date){
        try{return Instant.parse(date).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM, h:mm a"));}
        catch(Exception e){return "";}
    }
    void list(String classId){
        a.page("Live classes","Sessions for your classes");
        a.link("Refresh sessions",()->list(classId));
        if(a.teacher())a.link("Start a class",()->{if(classId==null)a.push(this::pickClass);else a.push(()->create(classId));});
        String where=classId==null?"":"&class_id=eq."+enc(classId);
        String fields="select=id,title,status,class_id,started_at,teacher_classes(name)";
        a.task(()->obj("active",api.rows("class_live_sessions",fields+where+"&status=eq.live&order=started_at.desc&limit=60"),
            "ended",api.rows("class_live_sessions",fields+where+"&status=eq.ended&order=started_at.desc&limit=15")),
            data->render(array(data,"active"),array(data,"ended")),e->{
                a.note("Could not check your live sessions. Check your connection and try again.");
                a.link("Open my classes",()->a.push(new Classroom(a)::home));
            });
    }
    void render(JSONArray active,JSONArray ended){
        a.section("Live now");
        if(active.length()==0)a.note("No classes are live at the moment.");
        for(int i=0;i<active.length();i++){
            JSONObject session=row(active,i);String id=session.optString("id");
            if(Rules.sessionPath(id)==null)continue;
            a.card(str(session,"title","Live class"),str(session.optJSONObject("teacher_classes"),"name","Class")+"  ·  "+when(session.optString("started_at")),
                ()->a.push(()->lobby(id,str(session,"title","Live class"))));
        }
        if(ended.length()>0)a.section("Recent sessions");
        for(int i=0;i<ended.length();i++){
            JSONObject session=row(ended,i);
            a.card(str(session,"title","Class"),"Ended  ·  "+when(session.optString("started_at")),null);
        }
    }
    void pickClass(){
        a.page("Select a class","Choose a class you teach");
        a.task(()->api.rows("teacher_classes","select=id,name&teacher_id=eq."+enc(a.owner)+"&order=name"),rows->{
            if(rows.length()==0)a.link("Create a class",()->a.push(new Classroom(a)::home));
            for(int i=0;i<rows.length();i++){JSONObject item=row(rows,i);a.card(item.optString("name"),"Start a live session",()->a.push(()->create(item.optString("id"))));}
        });
    }
    void unavailable(Exception error,String path){
        String message=error.getMessage();
        if(message!=null&&(message.contains("Unsupported operation")||message.contains("not configured"))){
            a.confirm("Continue on Study web?","The classroom video service is unavailable in this app right now.","Open Study",()->a.external(path));
        }else a.error(error);
    }
    void create(String classId){
        a.page("Start a live class","Camera and microphone stay off until you turn them on.");
        EditText title=a.field("Lesson title","",1);
        a.btn("Start session",()->{
            String name=val(title);if(name.isEmpty()||name.length()>120){a.toast("Enter a title up to 120 characters.");return;}
            a.confirm("Start this session?", "Enrolled students may receive a notification.","Start",()->
                a.task(()->api.post("live-manage",obj("action","start","classId",classId,"title",name)),r->{
                    String id=r.getString("id");if(Rules.sessionPath(id)==null)throw new IllegalArgumentException("Invalid session.");
                    if(r.has("warning"))a.toast(r.optString("warning"));
                    a.replace(()->lobby(id,r.optBoolean("existing")?"Current session":name));
                },e->unavailable(e,"/teacher/classes/"+enc(classId))));
        });
    }
    void lobby(String id,String title){
        a.page(title,"Live classroom");
        String path=Rules.sessionPath(id);
        if(path==null){a.note("This session link is invalid.");return;}
        a.note("Join to receive live audio and video. Your camera and microphone start off. Leaving the app disconnects you.");
        a.btn("Join class",()->a.task(()->api.post("live-token",obj("sessionId",id)),data->{
            if(!a.active)return;
            String role=data.getString("role"),url=data.getString("url");Uri uri=Uri.parse(url);
            if(!"wss".equals(uri.getScheme())||uri.getHost()==null||uri.getUserInfo()!=null||!Arrays.asList("teacher","student").contains(role)||data.getString("token").isEmpty())
                throw new IllegalStateException("A secure class connection is unavailable.");
            new Session(id,role.equals("teacher")).open(data);
        },e->unavailable(e,path)));
        a.link("Join in browser",()->a.external(path));
        if(a.teacher())a.link("End class for everyone",()->end(id));
    }
    void end(String id){
        a.confirm("End this class?","Everyone in this session will be disconnected.","End class",()->
            a.task(()->api.post("live-manage",obj("action","end","sessionId",id)),data->{
                a.toast(str(data,"warning","Class ended"));a.back();
            },e->unavailable(e,Rules.sessionPath(id))));
    }
    final class Session implements LiveMedia.Listener {
        final String id,owner;final boolean teacher;
        final ExecutorService updates=Executors.newSingleThreadExecutor();
        int epoch;
        LiveMedia media;
        TextView state,mic,camera,hand;
        LinearLayout messages,hands;
        EditText composer;
        boolean closed,joined,raised,granted,canSpeak,refreshing;
        String lastMessages="",lastHands="";
        final Runnable refresh=this::poll;
        Session(String id,boolean teacher){this.id=id;this.teacher=teacher;this.owner=a.owner;}
        boolean current(){return !closed&&a.valid(epoch)&&owner.equals(a.owner);}
        void open(JSONObject data){
            a.page(str(data,"title","Live class"),str(data,"className","Class"));
            epoch=a.epoch;a.live=this;a.release=this::close;
            state=a.note("Connecting…");
            try{
                media=new LiveMedia(a,teacher,this);
                View player=media.view();FrameLayout stage=new FrameLayout(a);stage.setBackgroundColor(0xff161426);
                stage.addView(player,-1,a.dp(205));a.put(stage);
                mic=a.button("Turn mic on",()->toggle(false),false);mic.setVisibility(View.GONE);a.put(mic);
                if(teacher){
                    camera=a.button("Turn camera on",()->toggle(true),false);camera.setEnabled(false);a.put(camera);
                    a.link("End class for everyone",()->end(id));
                }else{
                    hand=a.button("Raise hand",this::raise,false);hand.setEnabled(false);a.put(hand);
                }
                a.link("Leave class",this::leave);
                hands=a.col();a.put(hands);
                a.section("Class chat");
                composer=a.field("Message to the whole class","",2);
                composer.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(500)});
                a.btn("Send to class",this::send);
                messages=a.col();a.put(messages);
                media.connect(data.optString("url"),data.optString("token"));
            }catch(RuntimeException|LinkageError problem){disconnected();}
        }
        public void status(String message){if(current())state.setText(message);}
        public void joined(){
            if(!current()||joined)return;
            joined=true;
            if(!teacher){hand.setEnabled(true);attendance("join");}
            poll();
        }
        void attendance(String event){
            updates.execute(()->{
                if(!owner.equals(api.id()))return;
                try{api.post("live-attendance",obj("sessionId",id,"event",event));}
                catch(Exception e){a.ui.post(()->status("Could not sync attendance."));}
            });
        }
        public void controls(boolean speak,boolean microphone,boolean video){
            if(!current())return;
            canSpeak=speak&&(teacher||granted);
            mic.setVisibility(canSpeak?View.VISIBLE:View.GONE);
            mic.setText(microphone?"Mute microphone":"Turn mic on");
            if(teacher){camera.setEnabled(true);camera.setText(video?"Turn camera off":"Turn camera on");}
        }
        void toggle(boolean video){
            if(!current()||!joined||!a.active||(video?!teacher:!canSpeak))return;
            String permission=video?Manifest.permission.CAMERA:Manifest.permission.RECORD_AUDIO;
            if(a.checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED){
                a.requestPermissions(new String[]{permission},video?84:85);
                return;
            }
            media.toggle(video);
        }
        void send(){
            if(!joined)return;
            String message=val(composer);if(message.isEmpty())return;
            a.task(()->api.post("live-chat",obj("sessionId",id,"message",message)),r->{
                if(message.equals(val(composer)))composer.setText("");poll();
            });
        }
        void raise(){
            boolean next=!raised;
            if(!next&&canSpeak){granted=false;media.mute();canSpeak=false;mic.setVisibility(View.GONE);}
            a.task(()->api.post("live-hand",obj("sessionId",id,"raise",next)),r->{
                raised=next;hand.setText(next?"Lower hand":"Raise hand");poll();
            });
        }
        void poll(){
            if(!current()||!joined||refreshing)return;
            a.ui.removeCallbacks(refresh);refreshing=true;
            updates.execute(()->{
                try{
                    String scope="session_id=eq."+enc(id);
                    JSONArray session=api.rows("class_live_sessions","id=eq."+enc(id)+"&select=status&limit=1");
                    if(!"live".equals(row(session,0).optString("status"))){a.ui.post(()->{if(current()){a.toast("Class has ended");a.back();}});return;}
                    JSONArray chat=api.rows("class_live_chat_messages",scope+"&select=sender_id,sender_role,message,created_at,profiles(full_name)&order=created_at.desc&limit=40");
                    JSONArray handsUp=api.rows("class_live_hand_raises",scope+"&select=student_id,status,profiles(full_name)&status=in.(raised,granted)&limit=80"+(teacher?"":"&student_id=eq."+enc(owner)));
                    a.ui.post(()->{if(current()){renderChat(chat);renderHands(handsUp);schedule();}});
                }catch(Exception e){a.ui.post(()->{if(current()){status("Chat update delayed. Retrying…");schedule();}});}
            });
        }
        void schedule(){refreshing=false;a.ui.removeCallbacks(refresh);a.ui.postDelayed(refresh,4500);}
        void renderChat(JSONArray rows){
            if(lastMessages.equals(rows.toString()))return;
            lastMessages=rows.toString();messages.removeAllViews();
            for(int i=0;i<rows.length();i++){
                JSONObject item=row(rows,i);String name=owner.equals(item.optString("sender_id"))?"You":str(item.optJSONObject("profiles"),"full_name",Career.title(item.optString("sender_role")));
                a.cardInto(messages,name+" · "+when(item.optString("created_at")),item.optString("message"),null);
            }
        }
        void renderHands(JSONArray rows){
            if(!teacher){
                raised=rows.length()>0;
                hand.setText(raised?"Lower hand":"Raise hand");
                granted="granted".equals(row(rows,0).optString("status"));
                if(!granted&&canSpeak){
                    canSpeak=false;mic.setVisibility(View.GONE);media.mute();
                }else if(granted)media.syncControls();
                return;
            }
            if(lastHands.equals(rows.toString()))return;
            lastHands=rows.toString();hands.removeAllViews();
            for(int i=0;i<rows.length();i++){
                JSONObject item=row(rows,i);String student=item.optString("student_id"),name=str(item.optJSONObject("profiles"),"full_name","Student");
                boolean grant=!"granted".equals(item.optString("status"));
                String label=grant?"Allow to speak":"Revoke microphone";
                a.cardInto(hands,name,label,()->a.confirm(label+"?",name,label,()->
                    a.task(()->api.post("live-grant",obj("sessionId",id,"studentId",student,"grant",grant)),r->poll())));
            }
        }
        public void disconnected(){
            if(!current())return;
            a.ui.post(()->{if(current()){leave();a.note("The room disconnected. Try again or join in your browser.");}});
        }
        void leave(){if(current())lobby(id,"Live class");}
        void close(){
            if(closed)return;
            closed=true;a.ui.removeCallbacks(refresh);if(a.live==this)a.live=null;
            if(media!=null)media.close();
            if(joined&&!teacher)attendance("leave");
            updates.shutdown();
        }
    }
}
