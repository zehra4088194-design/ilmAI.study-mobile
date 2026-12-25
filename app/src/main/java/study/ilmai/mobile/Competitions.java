package study.ilmai.mobile;

import android.os.CountDownTimer;
import android.os.SystemClock;
import android.view.View;
import android.widget.*;
import org.json.*;
import static study.ilmai.mobile.StudyApi.*;

final class Competitions {
    private final MainActivity a;
    Competitions(MainActivity a){this.a=a;}

    void home(){
        a.page("Competitions","Challenges available to your account");
        a.task(()->a.api.get("competitions"),portal->{
            JSONObject league=portal.getJSONObject("league");
            a.card("Weekly league · "+league.optString("tier"),league.optInt("weeklyXp")+" XP · "+league.optInt("tierParticipants")+" participants",null);
            JSONArray rows=portal.getJSONArray("events");
            if(portal.optBoolean("syllabusOnly"))a.link("Smart Syllabus · choose a book",()->a.push(()->a.practice.books(false,"smart")));
            if(rows.length()==0)a.note("No competitions available.");
            for(int i=0;i<rows.length();i++){
                JSONObject c=row(rows,i);
                String id=enc(c.getString("id"));
                a.card(c.getString("title"),str(c,"description","")+"\n"+c.optString("scope")+" · "+c.optInt("xp_reward")+" XP\n"+c.optString("starts_at")+" – "+c.optString("ends_at"),null);
                Runnable rankings=()->a.push(()->board(id));
                if(!"active".equals(c.optString("status"))||portal.optBoolean("syllabusOnly")){
                    a.link(c.optString("status")+" · Rankings",rankings);
                    continue;
                }
                a.pair("Start",()->a.task(()->a.api.post("competition-start?id="+id,obj()).getJSONObject("data"), data->{
                    JSONArray questions=array(data.getJSONObject("session"),"questions");
                    if(questions.length()==0){a.note("No questions in this round.");return;}
                    for(int j=0;j<questions.length();j++)if(array(row(questions,j),"options").length()==0){
                        a.note("This competition requires written answers.");return;
                    }
                    a.push(()->round(id,data,questions));
                }),"Rankings",rankings);
            }
            JSONArray cups=portal.getJSONArray("championships");
            if(cups.length()>0)a.section("Subject championships");
            for(int i=0;i<cups.length();i++){
                JSONObject cup=row(cups,i);
                a.card(cup.getString("title"),cup.optString("status")+" · "+cup.optInt("participantCount")+" participants · "+cup.optInt("xpReward")+" XP",null);
            }
        });
    }

    private void board(String id){
        a.page("Leaderboard","Completed attempts");
        a.link("Refresh",()->board(id));
        a.task(()->a.api.get("competition-leaderboard?id="+id).getJSONObject("data").getJSONArray("leaderboard"), rows->{
            if(rows.length()==0)a.note("No scores yet.");
            for(int i=0;i<rows.length();i++){
                JSONObject r=row(rows,i);
                a.card("#"+r.optString("rank")+"  "+r.optString("fullName")+(r.optBoolean("isMe")?" (you)":""),
                    r.optString("score")+" points · Percentile "+str(r,"percentile","—")+" "+str(r,"medal",""),null);
            }
        });
    }

    private void round(String id,JSONObject data,JSONArray questions){
        a.page(data.optString("competitionTitle"),questions.length()+" questions");
        long start=SystemClock.elapsedRealtime();
        int limit=data.optInt("timeLimitSeconds");
        TextView clock=a.text("",16,a.accent,true);
        if(limit>0)a.header.addView(clock);
        RadioGroup[] answers=new RadioGroup[questions.length()];
        for(int i=0;i<answers.length;i++){
            JSONObject q=row(questions,i);
            a.section((i+1)+". "+q.optString("text"));
            RadioGroup group=answers[i]=new RadioGroup(a);
            JSONArray options=array(q,"options");
            for(int j=0;j<options.length();j++){
                JSONObject option=row(options,j);
                RadioButton b=new RadioButton(a);
                b.setId(View.generateViewId());
                b.setTag(option.optString("id"));
                b.setText(option.optString("text"));
                b.setTextColor(a.ink);
                b.setMinHeight(a.dp(48));
                group.addView(b);
            }
            a.put(group);
        }
        CountDownTimer timer=new CountDownTimer(limit*1000L,500){
            public void onTick(long ms){clock.setText((ms+999)/1000+" seconds left");}
            public void onFinish(){
                cancel();
                int correct=0;
                for(int i=0;i<answers.length;i++){
                    View choice=answers[i].findViewById(answers[i].getCheckedRadioButtonId());
                    if(choice!=null && choice.getTag().equals(row(questions,i).optString("correctAnswer")))correct++;
                }
                long elapsed=(SystemClock.elapsedRealtime()-start)/1000;
                JSONObject result=obj("score",Math.round(100f*correct/answers.length),"correctCount",correct,"timeSpent",limit>0?Math.min(limit,elapsed):elapsed);
                a.replace(()->submit(id,result));
            }
        };
        a.release=timer::cancel;
        a.btn("Submit answers",timer::onFinish);
        if(limit>0)timer.start();
    }

    private void submit(String id,JSONObject result){
        a.page("Results","Submitting answers");
        a.task(()->a.api.post("competition-complete?id="+id,result).getJSONObject("data"),r->{
            a.page("Results","Attempt recorded");
            a.card("Rank "+str(r,"rank","pending"),r.optBoolean("alreadyCompleted")?"Previously completed":result.optInt("score")+"% · "+r.optInt("xpAwarded")+" XP",null);
            a.btn("View leaderboard",()->a.replace(()->board(id)));
        },error->{a.error(error);a.btn("Retry submission",()->submit(id,result));});
    }
}
