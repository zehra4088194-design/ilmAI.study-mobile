package study.ilmai.mobile;

import android.widget.*;
import org.json.*;
import java.util.*;
import static study.ilmai.mobile.StudyApi.*;

final class GameRoom {
    private final MainActivity a;
    private final String mode;
    private final String title;
    private final Random random = new Random();
    private final Map<String,String> players = new LinkedHashMap<>();
    private String code, user, name;
    private int epoch;
    private LinearLayout board, feed;
    private String lastEvents = "";
    private final JSONArray history = new JSONArray();
    private boolean loading;
    private Runnable expiry;

    GameRoom(MainActivity host,String mode,String title) {
        a=host;
        this.mode=mode;
        this.title=title;
    }

    void lobby() {
        a.page(title,"Create a room or enter a friend's code");
        EditText field=a.field("Room code (optional)","",1);
        a.btn("Start game",()->{
            code=MainActivity.val(field).toUpperCase(Locale.ROOT);
            if(code.isEmpty())code=UUID.randomUUID().toString().substring(0,6).toUpperCase(Locale.ROOT);
            if(!code.matches("[A-Z0-9-]{1,16}")){
                a.toast("Use up to 16 letters, numbers or hyphens.");
                return;
            }
            user=a.owner;
            name=str(a.profile,"full_name","Player");
            a.push(this::open);
        });
    }

    private void open() {
        a.page(title,"Room "+code);
        epoch=a.epoch;
        lastEvents="";
        players.clear();
        a.work.execute(()->{
            try {
                JSONObject result=a.api.post("game-session",obj("roomCode",code));
                String id=result.getJSONObject("session").getString("id");
                a.ui.post(()->{
                    if(!a.valid(epoch)){finish(id);return;}
                    a.release=()->{
                        a.ui.removeCallbacks(expiry);
                        finish(id);
                    };
                    int seconds=result.optInt("remainingSeconds");
                    expiry=()->{
                        if(a.valid(epoch)){a.toast("Daily play time used");a.back();}
                    };
                    a.ui.postDelayed(expiry,seconds*1000L);
                    board=a.col();
                    a.put(board);
                    if(mode.equals("memory"))memoryMenu();
                    a.section("Room messages");
                    feed=a.col();
                    a.put(feed);
                    EditText message=a.field("Message","",1);
                    a.btn("Send",()->{
                        String text=MainActivity.val(message);
                        if(text.isEmpty()||text.length()>180){a.toast("Enter 1–180 characters.");return;}
                        send("message",obj("message",text,"name",name));
                        message.setText("");
                    });
                    send("join",obj("name",name,"message","joined"));
                    poll();
                });
            } catch(Exception error) {
                a.ui.post(()->{if(a.valid(epoch)){a.back();a.error(error);}});
            }
        });
    }

    private void finish(String id) {
        a.work.execute(()->{
            try {a.api.action("PATCH","game-session",obj("sessionId",id,"end",true));}
            catch(Exception ignored){a.ui.post(()->a.toast("Could not sync game time."));}
        });
    }

    private void send(String type,JSONObject payload) {
        a.task(()->a.api.post("game-events",obj("roomCode",code,"eventType",type,"payload",payload)),ok->refresh());
    }

    private void poll() {
        if(!a.valid(epoch))return;
        if(a.active)refresh();
        a.ui.postDelayed(this::poll,3000);
    }

    private void refresh() {
        if(loading)return;
        loading=true;
        int generation=epoch;
        a.work.execute(()->{
            try {
                JSONArray batch;
                do {
                    batch=a.api.get("game-events?roomCode="+enc(code)+"&offset="+history.length()).getJSONArray("events");
                    if(history.length()>0 && batch.length()>0 &&
                        row(history,history.length()-1).optString("id").equals(row(batch,batch.length()-1).optString("id")))break;
                    for(int i=0;i<batch.length();i++)history.put(batch.getJSONObject(i));
                } while(batch.length()==80 && a.valid(generation));
                JSONArray events=new JSONArray(history.toString());
                a.ui.post(()->{
                    loading=false;
                    if(!a.valid(generation)||events.toString().equals(lastEvents))return;
                    lastEvents=events.toString();
                    render(events);
                });
            } catch(Exception failure) {
                a.ui.post(()->{
                    loading=false;
                    if(a.valid(generation)){
                        feed.removeAllViews();
                        label(feed,"Reconnecting…");
                        lastEvents="";
                    }
                });
            }
        });
    }

    private void label(LinearLayout host,String text) {
        a.add(host,a.text(text,16,a.ink,false),10);
    }

    private void action(String text,Runnable click) {
        a.add(board,a.button(text,click,false),9);
    }

    private void render(JSONArray events) {
        feed.removeAllViews();
        players.clear();
        JSONObject round=null;
        Map<String,Integer> responses=new LinkedHashMap<>();
        for(int i=0;i<events.length();i++){
            JSONObject event=row(events,i);
            String type=event.optString("event_type"),id=event.optString("user_id");
            JSONObject data=event.optJSONObject("payload");
            if(data==null)continue;
            if(type.equals("join"))players.put(id,str(data,"name","Player"));
            if(type.equals("message"))label(feed,players.getOrDefault(id,"Player")+" · "+data.optString("message"));
            if(type.equals(mode+"_round")){
                round=data;
                responses.clear();
            }
            if(round!=null&&type.equals(mode+"_answer")&&data.optString("roundId").equals(round.optString("roundId")))
                responses.putIfAbsent(id,data.optInt("answerIndex",-1));
        }
        if(mode.equals("memory"))return;
        board.removeAllViews();
        label(board,String.join("  ·  ",players.values()));
        if(mode.equals("ludo")){ludo(events);return;}
        if(round!=null){
            JSONArray choices=array(round,"options");
            boolean answered=responses.containsKey(user);
            String roundId=round.optString("roundId");
            label(board,mode.equals("quiz")?round.optString("text"):expression(round));
            for(int i=0;i<choices.length();i++){
                int index=i;
                String option=choices.optString(i);
                if(!answered)action(option,()->send(mode+"_answer",obj("roundId",roundId,"answerIndex",index,"name",name)));
                else {
                    boolean correct=mode.equals("quiz")?index==round.optInt("correctIndex",-1):choices.optInt(i)==round.optInt("answer");
                    label(board,(correct?"✓ ":"") + option+(responses.get(user)==i?"  ·  Your answer":""));
                }
            }
            label(board,responses.size()+" answered");
            if(!answered)return;
        }
        if(mode.equals("quiz"))action("Next question",()->a.task(()->a.api.get("game-question").getJSONObject("question"),q->{
            q.put("roundId",UUID.randomUUID().toString()).put("questionId",q.getString("id"))
                .put("expectedPlayers",new JSONArray(players.keySet()));
            send("quiz_round",q);
        }));
        else action("Roll dice",this::roll);
    }

    private String expression(JSONObject round) {
        int x=round.optInt("left"),y=round.optInt("right");
        switch(round.optString("operationKey")){
            case "product":return x+" × "+y;
            case "multiply-add":return "("+x+" × "+y+") + "+x;
            case "double-difference":return "("+x+" × 2) + |"+x+" − "+y+"|";
            case "square-diff":return x+"² − "+y;
            default:return x+" + "+y;
        }
    }

    private void roll() {
        int x=random.nextInt(6)+1,y=random.nextInt(6)+1;
        String[] keys={"sum","product","multiply-add","double-difference","square-diff"};
        int[] values={x+y,x*y,x*y+x,2*x+Math.abs(x-y),x*x-y};
        int op=random.nextInt(keys.length),answer=values[op];
        List<Integer> options=new ArrayList<>(Arrays.asList(answer,answer+1,answer+3,answer+2));
        Collections.shuffle(options);
        send("dice_round",obj("roundId",UUID.randomUUID().toString(),"left",x,"right",y,
            "operationKey",keys[op],"answer",answer,"options",new JSONArray(options),"expectedPlayers",new JSONArray(players.keySet())));
    }

    private void ludo(JSONArray events) {
        List<String> seats=new ArrayList<>();
        int[][] positions=new int[4][4];
        for(int[] tokens:positions)Arrays.fill(tokens,-1);
        int turn=0,dice=0;
        for(int i=0;i<events.length();i++){
            JSONObject event=row(events,i);
            String type=event.optString("event_type"),id=event.optString("user_id");
            if(type.equals("join")&&seats.size()<4&&!seats.contains(id))seats.add(id);
            JSONObject data=event.optJSONObject("payload");
            if(data==null||seats.isEmpty()||!seats.get(turn).equals(id))continue;
            if(type.equals("ludo_roll")&&dice==0){
                int value=data.optInt("value");
                if(value<1||value>6)continue;
                dice=value;
                boolean possible=false;
                for(int pos:positions[turn])possible|=movable(pos,dice);
                if(possible)continue;
            } else if(type.equals("ludo_move")&&dice>0){
                int index=data.optInt("tokenIndex",-1);
                if(index<0||index>3||!movable(positions[turn][index],dice))continue;
                int old=positions[turn][index];
                int pos=old<0?0:old+dice;
                positions[turn][index]=pos;
                int square=(turn*13+pos)%52;
                if(pos<52&&square%13!=0&&square%13!=8){
                    for(int j=0;j<seats.size();j++)if(j!=turn){
                        for(int k=0;k<4;k++){
                            int other=positions[j][k];
                            if(other>=0&&other<52&&(j*13+other)%52==square)positions[j][k]=-1;
                        }
                    }
                }
                if(dice==6&&!finished(positions[turn])){dice=0;continue;}
            } else continue;
            dice=0;
            for(int j=0;j<seats.size();j++){
                turn=(turn+1)%seats.size();
                if(!finished(positions[turn]))break;
            }
        }
        if(seats.isEmpty())return;
        a.add(board,new LudoBoard(a,positions,seats.size()),10);
        String[] colors={"Red","Green","Yellow","Blue"};
        for(int i=0;i<seats.size();i++){
            String player=players.get(seats.get(i));
            label(board,colors[i]+"  ·  "+player+(finished(positions[i])?"  ·  Finished":""));
        }
        if(finished(positions[turn]))return;
        label(board,players.get(seats.get(turn))+"’s turn"+(dice>0?"  ·  Rolled "+dice:""));
        if(!user.equals(seats.get(turn)))return;
        if(dice==0)action("Roll",()->send("ludo_roll",obj("value",random.nextInt(6)+1)));
        else for(int i=0;i<4;i++){
            int index=i;
            if(movable(positions[turn][i],dice))action("Move token "+(i+1),()->send("ludo_move",obj("tokenIndex",index)));
        }
    }

    private static boolean movable(int position,int dice){
        return position<0?dice==6:position+dice<=56;
    }

    private static boolean finished(int[] positions){
        for(int pos:positions)if(pos!=56)return false;
        return true;
    }

    private void memoryMenu(){
        board.removeAllViews();
        for(String subject:new String[]{"Mixed","Physics","Biology","Chemistry","Math","English","Pak Studies"})
            action(subject,()->memory(subject));
    }

    private void memory(String subject){
        List<JSONObject> pairs=new ArrayList<>();
        try(Scanner input=new Scanner(a.getAssets().open("memory.json"),"UTF-8")){
            JSONArray data=new JSONArray(input.useDelimiter("\\A").next());
            for(int i=0;i<data.length();i++){
                JSONObject item=row(data,i);
                if(subject.equals("Mixed")||subject.equals(item.optString("subject")))pairs.add(item);
            }
        }catch(Exception e){a.error(e);return;}
        Collections.shuffle(pairs);
        List<Integer> cards=new ArrayList<>();
        for(int i=0;i<Math.min(6,pairs.size())*2;i++)cards.add(i);
        Collections.shuffle(cards);
        board.removeAllViews();
        action("Choose subject",this::memoryMenu);
        TextView score=a.text(subject,16,a.ink,true);
        a.add(board,score,10);
        class Match {
            TextView first;
            int previous,moves,matched;
            boolean locked;
            void flip(TextView button,int card){
                if(locked||button==first)return;
                button.setText(pairs.get(card/2).optString(card%2==0?"prompt":"answer"));
                if(first==null){first=button;previous=card;return;}
                moves++;
                if(previous/2==card/2){
                    first.setEnabled(false);
                    button.setEnabled(false);
                    matched+=2;
                }else{
                    locked=true;
                    TextView old=first;
                    a.ui.postDelayed(()->{old.setText("?");button.setText("?");locked=false;},950);
                }
                first=null;
                score.setText(moves+" moves");
                if(matched==cards.size()){
                    String key="memory_"+subject.replace(" ","_");
                    String saved=a.read(key);
                    int best=saved==null||saved.isEmpty()?moves:Math.min(moves,Integer.parseInt(saved));
                    a.save(key,String.valueOf(best));
                    score.setText("Finished in "+moves+" moves  ·  Best "+best);
                }
            }
        }
        Match match=new Match();
        for(int i=0;i<cards.size();i+=2){
            LinearLayout row=a.rowLayout();
            for(int card:cards.subList(i,i+2)){
                TextView button=a.button("?",()->{},false);
                button.setOnClickListener(v->match.flip(button,card));
                a.flex(row,button);
            }
            a.add(board,row,8);
        }
        action("Restart",()->memory(subject));
    }
}
