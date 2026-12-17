package study.ilmai.mobile;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import static study.ilmai.mobile.StudyApi.*;

public final class MainActivity extends androidx.activity.ComponentActivity {
    interface Task<T> { T start()throws Exception; }
    interface Result<T> { void use(T value)throws Exception; }
    final Handler ui=new Handler(Looper.getMainLooper());
    final ExecutorService work=Executors.newSingleThreadExecutor();
    final ArrayDeque<Runnable> stack=new ArrayDeque<>();
    StudyApi api;
    JSONObject profile;
    School school;
    StudyTools tools;
    Practice practice;
    Services services;
    Vault vault;
    int bg,ink,muted,line,panel,accent,soft,epoch;
    boolean dark,active,busy,balancePending;
    String tab="Home",owner="";
    LinearLayout body, header;ScrollView scroll;
    TextView balance;String balanceText="Checking…";
    Runnable release;
    Consumer<Uri> picked;
    final Runnable poll=new Runnable(){public void run(){
        if(active&&profile!=null&&balance!=null)refreshBalance();
        if(active)ui.postDelayed(this,1000);
    }};
    @Override public void onCreate(Bundle b){
        super.onCreate(b);api=new StudyApi(getApplicationContext());theme();
        getOnBackPressedDispatcher().addCallback(this,new androidx.activity.OnBackPressedCallback(true){public void handleOnBackPressed(){back();}});
        school=new School(this);tools=new StudyTools(this);practice=new Practice(this);services=new Services(this);
        vault=new Vault(this);
        Uri link=getIntent().getData();
        // Consume callback data once. Keep a regular launcher intent intact across the activity lifecycle.
        if(link!=null)setIntent(new Intent(this,MainActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER));
        if(link!=null&&!api.signedIn())callback(link);else if(api.signedIn())loadProfile();else login();
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);if(i.getData()!=null&&!api.signedIn())callback(i.getData());}
    @Override protected void onResume(){super.onResume();active=true;ui.removeCallbacks(poll);ui.post(poll);if(profile!=null)services.resume();}
    @Override protected void onPause(){active=false;ui.removeCallbacks(poll);services.pause();super.onPause();}
    @Override protected void onDestroy(){epoch++;dispose();services.close();ui.removeCallbacksAndMessages(null);work.shutdownNow();super.onDestroy();}
    void dispose(){picked=null;if(release!=null){release.run();release=null;}services.detach();balance=null;balancePending=false;}
    void theme(){
        dark=getPreferences(0).getBoolean("night",(getResources().getConfiguration().uiMode&48)==32);
        bg=dark?0xff101721:0xfff4f6fa;ink=dark?0xfff0f5fc:0xff17223a;
        muted=dark?0xffb3c3d3:0xff53627a;line=dark?0xff314354:0xffdfe6ef;
        panel=dark?0xff1c2937:Color.WHITE;accent=dark?0xffacb6ff:0xff4138b9;
        soft=dark?0xff303458:0xffeaeaff;
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(panel);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable shape(int c,int border,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(radius));if(border!=0)d.setStroke(dp(1),border);return d;
    }
    LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout rowLayout(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    void add(LinearLayout host,View v,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(gap);host.addView(v,p);
    }
    void put(View v){add(body,v,12);}
    void flex(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1f));}
    TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));t.setLineSpacing(dp(2),1.08f);return t;
    }
    void section(String title){TextView t=text(title,17,ink,true);t.setPadding(0,dp(10),0,0);put(t);}
    TextView note(String s){TextView t=text(s,15,muted,false);t.setTextIsSelectable(true);put(t);return t;}
    TextView button(String label,Runnable action,boolean primary){
        TextView b=text(label,15,primary?Color.WHITE:accent,true);b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(50));pad(b,12,12);b.setBackground(shape(primary?0xff4840ca:soft,0,14));
        b.setOnClickListener(v->safe(action));b.setFocusable(true);return b;
    }
    void btn(String label,Runnable action){put(button(label,action,true));}
    void link(String label,Runnable action){put(button(label,action,false));}
    void pair(String a,Runnable x,String b,Runnable y){
        LinearLayout l=rowLayout();flex(l,button(a,x,false));l.addView(new Space(this),dp(9),1);flex(l,button(b,y,false));put(l);
    }
    LinearLayout card(String label,String detail,Runnable action){
        LinearLayout box=col();box.setBackground(shape(panel,line,17));pad(box,17,15);
        LinearLayout row=rowLayout();flex(row,text(label,17,ink,true));
        if(action!=null){row.addView(text("  ›",21,accent,true));box.setFocusable(true);box.setOnClickListener(v->safe(action));}
        add(box,row,0);
        if(!detail.isEmpty()){TextView t=text(detail,14,muted,false);t.setPadding(0,dp(5),0,0);t.setTextIsSelectable(action==null);add(box,t,0);}
        put(box);return box;
    }
    EditText field(String label,String value,int lines){
        if(!label.isEmpty())add(body,text(label,13,muted,true),6);
        EditText t=new EditText(this);t.setTextColor(ink);t.setTextSize(16);t.setText(value);t.setHint(label);
        t.setHintTextColor(muted);pad(t,13,11);t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        t.setBackground(shape(panel,line,13));t.setSingleLine(lines==1);t.setMinLines(lines);t.setMinHeight(dp(48));put(t);return t;
    }
    EditText password(String label){EditText t=field(label,"",1);t.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);return t;}
    EditText number(String s,int n){EditText t=field(s,""+n,1);t.setInputType(InputType.TYPE_CLASS_NUMBER);return t;}
    static String val(EditText e){return e.getText().toString().trim();}
    Spinner select(String name,String[] options,String current){
        add(body,text(name,13,muted,true),4);
        Spinner s=new Spinner(this);s.setMinimumHeight(dp(50));s.setBackground(shape(panel,line,12));
        s.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,options){
            public View getView(int position,View v,ViewGroup p){TextView t=text(options[position]+"    ▾",16,ink,false);pad(t,12,12);return t;}
            public View getDropDownView(int position,View v,ViewGroup p){TextView t=text(options[position],16,ink,false);t.setBackgroundColor(panel);pad(t,18,15);return t;}
        });
        int i=Arrays.asList(options).indexOf(current);if(i>=0)s.setSelection(i);put(s);return s;
    }
    static String choose(Spinner s){return String.valueOf(s.getSelectedItem());}
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();}
    void error(Exception e){if(isFinishing()||isDestroyed())return;String m=e.getMessage();if(m==null||m.length()>250||m.contains("https://"))m="Please check your connection and retry.";
        new AlertDialog.Builder(this).setTitle("Couldn’t finish").setMessage(m).setPositiveButton("OK",null).show();}
    void safe(Runnable op){try{op.run();}catch(Exception e){error(e);}}
    void confirm(String title,String message,String verb,Runnable yes){
        new AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton("Cancel",null).setPositiveButton(verb,(d,i)->safe(yes)).show();
    }
    <T> void task(Task<T> run,Result<T> done){task(run,done,this::error);}
    <T> void task(Task<T> run,Result<T> done,Consumer<Exception> fail){
        if(busy){toast("Finishing the current request…");return;}
        busy=true;int tag=epoch;
        ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setIndeterminate(true);header.addView(progress,-1,dp(4));
        work.execute(()->{
            try{T value=run.start();ui.post(()->{if(!valid(tag))return;busy=false;header.removeView(progress);
                try{done.use(value);}catch(Exception e){error(e);}});
            }catch(Exception e){ui.post(()->{if(valid(tag)){busy=false;header.removeView(progress);fail.accept(e);}});}
        });
    }
    boolean valid(int tag){return !isDestroyed()&&!isFinishing()&&epoch==tag;}
    void push(Runnable screen){stack.push(screen);safe(screen);}
    void replace(Runnable screen){if(!stack.isEmpty())stack.pop();push(screen);}
    void root(String name,Runnable screen){tab=name;stack.clear();push(screen);}
    void back(){if(stack.size()>1){stack.pop();safe(stack.peek());}else if(profile!=null&&!"Home".equals(tab))root("Home",this::home);else finish();}
    void page(String title,String subtitle){
        epoch++;dispose();busy=false;
        LinearLayout base=col();base.setBackgroundColor(bg);
        if(Build.VERSION.SDK_INT>=30)base.setOnApplyWindowInsetsListener((v,i)->{
            Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime()|WindowInsets.Type.displayCutout());
            v.setPadding(in.left,in.top,in.right,in.bottom);return i;});
        setContentView(base);
        header=col();pad(header,20,10);
        LinearLayout top=rowLayout();
        if(stack.size()>1){TextView back=button("‹",this::back,false);back.setContentDescription("Back");back.setTextSize(23);top.addView(back,dp(46),dp(46));top.addView(new Space(this),dp(12),1);}
        TextView logo=text("ilmAI   /   STUDY",12,accent,true);logo.setLetterSpacing(0.13f);flex(top,logo);
        if(profile!=null){TextView account=button(str(profile,"full_name","A").substring(0,1).toUpperCase(Locale.ROOT),()->push(this::account),false);
            account.setContentDescription("Your account");top.addView(account,dp(46),dp(46));}
        add(header,top,4);add(header,text(title,26,ink,true),0);if(!subtitle.isEmpty())add(header,text(subtitle,14,muted,false),2);add(base,header,0);
        scroll=new ScrollView(this);body=col();pad(body,20,10);scroll.addView(body);
        base.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(profile!=null){
            LinearLayout nav=rowLayout();nav.setBackgroundColor(panel);pad(nav,6,6);
            String[] tabs={"Home","Study","Tutor","Explore"};
            Runnable[] pages={this::home,()->practice.books(false),tools::chat,tools::explore};
            for(int i=0;i<tabs.length;i++){
                final int index=i;String dest=tabs[i];boolean selected=tab.equals(dest);
                TextView b=text(dest,14,selected?accent:muted,selected);b.setMinHeight(dp(49));b.setGravity(Gravity.CENTER);
                if(selected)b.setBackground(shape(soft,0,14));
                b.setOnClickListener(v->root(dest,pages[index]));b.setFocusable(true);flex(nav,b);
            }add(base,nav,0);
        }
    }
    void external(String href){
        Uri uri=Uri.parse(href.startsWith("/")?BuildConfig.STUDY_URL+href:href);
        if(!"https".equals(uri.getScheme())||uri.getHost()==null){toast("This resource requires the Study website.");return;}
        startActivity(new Intent(Intent.ACTION_VIEW,uri));
    }
    void createFile(String mime,String name,Consumer<Uri> result){picked=result;startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE,name),73);}
    void pick(String mime,Consumer<Uri> result){
        picked=result;startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime),73);
    }
    @Override protected void onActivityResult(int rc,int result,Intent data){
        super.onActivityResult(rc,result,data);Consumer<Uri> cb=picked;picked=null;
        if(result==RESULT_OK&&data!=null&&data.getData()!=null&&cb!=null&&rc==73)cb.accept(data.getData());
    }

    void login(){
        profile=null;owner="";stack.clear();stack.push(this::login);page("Welcome back","Sign in with your ilmAI account");
        EditText email=field("Email","",1);email.setInputType(33);EditText pass=password("Password");
        btn("Sign in",()->{
            String mail=val(email),pw=pass.getText().toString();if(mail.isEmpty()||pw.isEmpty()){toast("Enter your email and password.");return;}
            task(()->{api.login(mail,pw);return true;},ok->loadProfile());
        });
        link("Continue with Google",()->task(api::googleUrl,this::external));
        pair("Create account",()->push(this::signup),"Reset password",()->push(this::recover));
        link("Explore offline",()->push(this::offline));
        pair("Privacy",()->external("/privacy"),"Terms",()->external("/terms"));
    }
    void offline(){
        page("Explore offline","Available on this device without signing in");
        card("Space Exploration","Travel through the solar system",()->push(()->school.project("space-exploration")));
        card("Plants","Explore plant life from cells to ecosystems",()->push(()->school.project("plants")));
        card("Quick maths","Practise ten multiplication questions",()->push(()->school.round(1,0)));
        card("Open a PDF","Read a document from this device",()->push(vault::publicFiles));
        card("Write a paper","Start a blank paper and save separate PDFs for students and teachers",()->
            practice.openPaper(obj("title","Class assessment","timeAllowed",45)));
    }
    void signup(){
        page("Create an account","Join as an independent learner, teacher or parent");
        EditText name=field("Full name","",1), email=field("Email","",1),pass=password("Password");
        Spinner type=select("Account",new String[]{"student","teacher","parent"},"student");
        note("Your Study and Online services share this account. Check the privacy policy and terms before registering.");
        pair("Privacy",()->external("/privacy"),"Terms",()->external("/terms"));
        btn("Create account",()->{
            String n=val(name),e=val(email),p=pass.getText().toString(),r=choose(type);
            if(n.isEmpty()||!android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches()||p.length()<8){toast("Enter your name, valid email and at least 8 password characters.");return;}
            task(()->api.register(n,e,p,r),ok->{if(ok)loadProfile();else{login();note("Verify your email, then sign in here.");}});
        });
    }
    void recover(){
        page("Reset password","Only request a reset for your own account.");
        EditText mail=field("Email","",1);
        btn("Send recovery email",()->{String e=val(mail);if(e.isEmpty())return;
            task(()->{api.recover(e);return true;},ok->{
                note("Follow the link in the recovery email. If the email includes a code you can enter it here.");
                EditText code=field("Recovery code","",1),p=password("New password");
                btn("Update password",()->{String pw=p.getText().toString(),otp=val(code);
                    if(otp.isEmpty()||pw.length()<8){toast("Enter the code and at least 8 password characters.");return;}
                    task(()->{api.reset(e,otp,pw);return true;},v->loadProfile());});
            });});
    }
    void callback(Uri uri){
        page("Signing in","Waiting for Google");
        task(()->{api.exchange(uri);return true;},ok->loadProfile(),e->{login();error(e);});
    }
    void loadProfile(){
        page("Loading account","Connecting to Study");
        task(api::profile,p->{
            profile=p;owner=p.getString("id");balanceText="Checking…";
            root("Home",this::home);services.identify();
        },e->{
            note("Couldn’t fetch your profile. Your saved files on this device are still available.");
            btn("Retry",this::loadProfile);
            if(api.signedIn()){owner=api.id();link("Saved reading",()->push(vault::offline));}
            link("Sign out",this::signOut);error(e);
        });
    }
    void signOut(){
        if(busy){toast("Wait for your request to finish.");return;}
        services.close();profile=null;owner="";stack.clear();picked=null;page("Signing out","");
        task(()->{api.logout();return true;},ok->login());
    }
    void refreshBalance(){
        if(balancePending||profile==null||balance==null||!active)return;
        int tag=epoch;String uid=owner;balancePending=true;
        work.execute(()->{
            String label;
            try{
                JSONObject b=api.wallet(false);
                if(!uid.equals(b.optString("id"))||b.isNull("available"))label="Unavailable";
                else label=b.optBoolean("frozen")?"Frozen":String.format(Locale.US,"%,d",b.getLong("available"));
            }catch(Exception e){label="Offline";}
            final String display=label;
            ui.post(()->{if(valid(tag)&&balance!=null&&uid.equals(owner)){balancePending=false;balanceText=display;balance.setText(display);}});
        });
    }
    boolean teacher(){return "teacher".equals(profile.optString("role"))||"admin".equals(profile.optString("role"));}
    String own(){return "user_id=eq."+enc(owner);}
    String read(String key){return api.store.get(Rules.fileName(owner,key));}
    void save(String key,String data){try{api.store.put(Rules.fileName(owner,key),data);}catch(Exception e){error(e);}}
    JSONArray saved(String key){try{return new JSONArray(read(key));}catch(Exception e){return new JSONArray();}}
    void home(){
        String name=str(profile,"full_name","Learner").trim().split(" ")[0];
        page("Hi, "+name,str(profile,"grade_level",profile.optString("role")).replace('_',' ')+"   ·   "+str(profile,"board","Study")+"   ·   "+str(profile,"subscription_tier","Check plan"));
        LinearLayout hero=col();hero.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff27205c,0xff4a41b9}));((GradientDrawable)hero.getBackground()).setCornerRadius(dp(22));
        pad(hero,19,18);add(hero,text("SHARED BALANCE",12,0xffe3e3ff,true),3);
        balance=text(balanceText,31,Color.WHITE,true);add(hero,balance,9);
        add(hero,text(profile.optInt("streak")+" day streak     ·     "+profile.optInt("xp")+" XP     ·     Level "+profile.optInt("level"),14,Color.WHITE,false),0);
        hero.setOnClickListener(v->refreshBalance());put(hero);refreshBalance();
        if("student".equals(profile.optString("role"))&&(!profile.optBoolean("is_profile_complete")||!profile.optBoolean("ai_onboarding_complete")))card("Finish your profile","Choose your class and board",()->push(this::editProfile));
        if(teacher())card("Test Paper Studio","Choose chapters, edit a paper and export as PDF",()->push(()->practice.books(true)));
        if("parent".equals(profile.optString("role")))card("Family","Linked students, messages and goals",()->push(school::family));
        if("university".equals(profile.optString("education_level")))card("University tools","Research, writing and projects",()->push(school::university));
        section("Start a session");
        pair("Smart Syllabus",()->push(()->practice.books(false)),"Scan & solve",()->push(tools::scan));
        pair("AI Tutor",()->push(tools::chat),"My library",()->push(()->vault.library(0,"")));
        section("Your workspace");
        card("Planner","Today’s tasks and weekly routine",()->push(tools::planner));
        card("Revision","Flashcards, notes and saved questions",()->push(tools::revision));
        card("Progress","Recent learning activity and results",()->push(tools::progress));
        pair("Notifications",()->push(school::notifications),"All tools",()->root("Explore",tools::explore));
        services.banner();
    }
    void account(){
        page("Account",str(profile,"full_name","Student"));
        card(str(profile,"subscription_tier","Unknown")+" plan",str(profile,"subscription_expires_at","Shared with ilmAI Online"),()->push(services::billing));
        card("Profile",profile.optString("role")+"   ·   "+str(profile,"grade_level","Choose a grade"),()->push(this::editProfile));
        pair("Refresh profile",this::loadProfile,dark?"Light mode":"Dark mode",()->{getPreferences(0).edit().putBoolean("night",!dark).apply();theme();account();});
        link("Profile and onboarding on web",()->external("/settings"));
        link("Ad privacy choices",services::privacy);
        pair("Privacy policy",()->external("/privacy"),"Terms",()->external("/terms"));
        link("Sign out",()->confirm("Sign out?","This ends the session on this device.","Sign out",this::signOut));
        section("Account deletion");
        note("Deleting your shared account affects Study and Online. An emailed code and a second confirmation are required.");
        link("Request deletion code",()->confirm("Request a code?","A code will be sent to your verified email.","Send code",()->task(()->api.post("delete-request",obj()),ok->push(this::confirmDelete))));
    }
    void confirmDelete(){
        page("Delete account","Check your email for a six-digit code.");
        EditText code=field("Code","",1);code.setInputType(2);
        btn("Review permanent deletion",()->{
            String otp=val(code);if(!otp.matches("[0-9]{6}")){toast("Enter six digits.");return;}
            confirm("Permanently delete your account?","Your account and associated study data will be removed. This cannot be undone.","Delete permanently",
                ()->task(()->api.post("delete-confirm",obj("otp",otp)),ok->{vault.wipe();services.close();api.clear();login();toast("Account deleted.");}));
        });
    }
    void editProfile(){
        page("Profile","Your changes will also appear on Study web.");
        EditText name=field("Full name",str(profile,"full_name",""),1),bio=field("About you",str(profile,"bio",""),3);
        Spinner board=select("Board",new String[]{"Choose","FBISE","BISE_LHR","BISE_KHI","BISE_RWP","BISE_FSD","AKU","CBSE","ICSE","STATE_BOARD_IN","OTHER"},profile.optString("board"));
        Spinner grade=select("Grade",new String[]{"Choose","GRADE_9","GRADE_10","GRADE_11","GRADE_12","O_LEVEL","A_LEVEL"},profile.optString("grade_level"));
        boolean independent="student".equals(profile.optString("role"))&&profile.isNull("sponsored_institution_name");
        boolean university="university".equals(profile.optString("education_level"));
        Spinner level=independent?select("Study mode",new String[]{"School or college","University"},university?"University":"School or college"):null;
        EditText program=independent?field("University programme (if applicable)",str(profile,"university_program",""),1):null;
        EditText semester=independent?field("Semester (university only)",str(profile,"university_semester",""),1):null;
        if(independent)note("Saving your study mode completes the class selection. Optional AI personalization can be filled in later.");
        btn("Save profile",()->{
            if(val(name).isEmpty()){toast("Enter your name.");return;}
            JSONObject payload=obj("full_name",val(name),"bio",val(bio));
            if(independent){
                boolean uni=level.getSelectedItemPosition()==1;
                if(uni&&(val(program).isEmpty()||val(semester).isEmpty())){toast("Enter both programme and semester.");return;}
                if(!uni&&(grade.getSelectedItemPosition()==0||board.getSelectedItemPosition()==0)){toast("Select class and board.");return;}
                String mode=uni?"university":choose(grade).matches("GRADE_1[12]")?"college":"school";
                try{
                    payload.put("education_level",mode).put("is_profile_complete",true).put("onboarding_completed",true).put("ai_onboarding_complete",true);
                    if(uni)payload.put("university_program",val(program)).put("university_semester",val(semester));
                    else payload.put("grade_level",choose(grade)).put("board",choose(board));
                }catch(JSONException bad){error(bad);return;}
            }
            task(()->api.write("profiles","id=eq."+owner,payload),ok->loadProfile());
        });
        link("Complete Study onboarding",()->external("/dashboard"));
    }
}
