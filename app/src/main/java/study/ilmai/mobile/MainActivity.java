package study.ilmai.mobile;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.webkit.*;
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
    // Balance reads are short and independent; they must never queue ahead of user actions.
    final ExecutorService walletWork=Executors.newSingleThreadExecutor();
    final ArrayDeque<Runnable> stack=new ArrayDeque<>();
    StudyApi api;
    JSONObject profile;
    School school;
    StudyTools tools;
    Practice practice;
    Services services;
    Vault vault;
    int bg,ink,muted,line,panel,accent,soft,epoch;
    boolean dark,active,busy,balancePending,billingRequested;
    String tab="Home",owner="";
    LinearLayout body, header;ScrollView scroll;
    TextView balance;String balanceText="Checking…";
    Runnable release;
    Runnable leaveRoom;
    @Override protected void onStop(){
        if(leaveRoom!=null)leaveRoom.run();
        super.onStop();
    }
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
        clearStudyWebSession(()->{});
        Uri link=getIntent().getData();
        billingRequested=PlayBillingPolicy.membershipLink(getIntent().getAction(),link==null?null:link.toString());
        if(b!=null&&!billingRequested)billingRequested=b.getBoolean("billingRequested",false);
        // Deep links contain no credentials; native account is always authenticated separately.
        if(link!=null)setIntent(new Intent(this,MainActivity.class).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER));
        if(link!=null&&!billingRequested&&!api.signedIn()&&Rules.supports(link.getScheme(),link.getHost(),link.getPath()))callback(link);
        else if(api.signedIn())loadProfile();else login();
    }
    @Override protected void onSaveInstanceState(Bundle b){b.putBoolean("billingRequested",billingRequested);super.onSaveInstanceState(b);}
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);Uri u=i.getData();
        if(PlayBillingPolicy.membershipLink(i.getAction(),u==null?null:u.toString())){
            if(Services.transactionInProgress()){toast("Finish the Play request first.");return;}
            billingRequested=true;
            if(profile!=null&&owner.equals(api.id())&&api.signedIn()){billingRequested=false;root("Home",this::home);push(services::billing);}
            else if(api.signedIn())loadProfile();else login();
        }else if(u!=null&&Rules.supports(u.getScheme(),u.getHost(),u.getPath())&&!api.signedIn()){callback(u);}
    }
    @Override protected void onResume(){super.onResume();active=true;ui.removeCallbacks(poll);ui.post(poll);if(profile!=null)services.resume();}
    @Override protected void onPause(){active=false;ui.removeCallbacks(poll);services.pause();super.onPause();}
    @Override protected void onDestroy(){epoch++;dispose();services.close();ui.removeCallbacksAndMessages(null);walletWork.shutdownNow();work.shutdown();super.onDestroy();}
    void dispose(){picked=null;if(release!=null){Runnable old=release;release=null;old.run();}services.detach();balance=null;}
    static final String[] THEME_FAMILIES={"dark","light","theme-blue","theme-copper","theme-forest","theme-ice","theme-midnight","theme-paper","theme-pink","theme-sunset"};
    static final int[][] PALETTES={
        {R.array.dark_light,R.array.dark_dark},
        {R.array.light_light,R.array.light_dark},
        {R.array.theme_blue_light,R.array.theme_blue_dark},
        {R.array.theme_copper_light,R.array.theme_copper_dark},
        {R.array.theme_forest_light,R.array.theme_forest_dark},
        {R.array.theme_ice_light,R.array.theme_ice_dark},
        {R.array.theme_midnight_light,R.array.theme_midnight_dark},
        {R.array.theme_paper_light,R.array.theme_paper_dark},
        {R.array.theme_pink_light,R.array.theme_pink_dark},
        {R.array.theme_sunset_light,R.array.theme_sunset_dark},
    };
    int primaryText;
    void theme(){
        dark=getPreferences(0).getBoolean("night",(getResources().getConfiguration().uiMode&48)==32);
        String family=getPreferences(0).getString("themeFamily",dark?"dark":"light");
        int index=Math.max(0,Arrays.asList(THEME_FAMILIES).indexOf(family));
        int[] palette=getResources().getIntArray(PALETTES[index][dark?1:0]);
        bg=palette[0];ink=palette[1];muted=palette[2];line=palette[3];
        panel=palette[4];accent=palette[5];soft=palette[6];primaryText=palette[7];
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(panel);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable shape(int c,int border,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(radius));if(border!=0)d.setStroke(dp(1),border);return d;
    }
    GradientDrawable surfaceShape(int radius){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{dark?0xff271b3d:0xfff0e8fc,panel,panel});
        d.setCornerRadius(dp(radius));d.setStroke(dp(1),line);return d;
    }
    android.graphics.drawable.Drawable touchShape(int c,int border,int radius){
        return new RippleDrawable(ColorStateList.valueOf(dark?0x287f6dce:0x206d45d6),shape(c,border,radius),shape(Color.WHITE,0,radius));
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
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));t.setLineSpacing(dp(2),1.08f);return t;
    }
    void section(String title){TextView t=text(title,17,ink,true);t.setPadding(0,dp(10),0,0);put(t);}
    TextView note(String s){TextView t=text(s,15,muted,false);t.setTextIsSelectable(true);put(t);return t;}
    TextView button(String label,Runnable action,boolean primary){
        TextView b=text(label,15,primary?primaryText:accent,true);b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(50));pad(b,12,12);b.setBackground(touchShape(primary?accent:soft,primary?0:line,15));
        b.setOnClickListener(v->safe(action));b.setFocusable(true);return b;
    }
    void btn(String label,Runnable action){put(button(label,action,true));}
    void link(String label,Runnable action){put(button(label,action,false));}
    void pair(String a,Runnable x,String b,Runnable y){
        LinearLayout l=rowLayout();flex(l,button(a,x,false));l.addView(new Space(this),dp(9),1);flex(l,button(b,y,false));put(l);
    }
    LinearLayout card(String label,String detail,Runnable action){return cardInto(body,label,detail,action);}
    View dashboardTile(String value,String label,int color,Runnable action){
        LinearLayout tile=col();tile.setBackground(surfaceShape(16));pad(tile,14,14);
        TextView marker=text("●",20,color,true);add(tile,marker,8);
        add(tile,text(value,21,ink,true),3);add(tile,text(label,12,muted,false),0);
        if(action!=null){tile.setOnClickListener(v->safe(action));tile.setFocusable(true);}
        return tile;
    }
    void dashboardRow(View left,View right){
        LinearLayout row=rowLayout();
        LinearLayout.LayoutParams first=new LinearLayout.LayoutParams(0,-2,1);
        first.rightMargin=dp(6);row.addView(left,first);
        LinearLayout.LayoutParams second=new LinearLayout.LayoutParams(0,-2,1);
        second.leftMargin=dp(6);row.addView(right,second);
        put(row);
    }
    LinearLayout cardInto(LinearLayout host,String label,String detail,Runnable action){
        LinearLayout box=col();box.setBackground(action!=null?
            new RippleDrawable(ColorStateList.valueOf(dark?0x287f6dce:0x206d45d6),surfaceShape(16),shape(Color.WHITE,0,16)):
            surfaceShape(16));pad(box,17,16);
        LinearLayout row=rowLayout();flex(row,text(label,17,ink,true));
        if(action!=null){row.addView(text("  ›",21,accent,true));box.setFocusable(true);box.setOnClickListener(v->safe(action));}
        add(box,row,0);
        if(!detail.isEmpty()){TextView t=text(detail,14,muted,false);t.setPadding(0,dp(5),0,0);t.setTextIsSelectable(action==null);add(box,t,0);}
        add(host,box,12);return box;
    }
    EditText field(String label,String value,int lines){
        TextView caption=null;if(!label.isEmpty()){caption=text(label,13,muted,true);add(body,caption,6);}
        EditText t=new EditText(this);t.setId(View.generateViewId());if(caption!=null)caption.setLabelFor(t.getId());t.setTextColor(ink);t.setTextSize(16);t.setText(value);t.setHint(label);
        t.setHintTextColor(muted);pad(t,14,12);t.setGravity(Gravity.START|(lines==1?Gravity.CENTER_VERTICAL:Gravity.TOP));
        t.setBackground(shape(panel,line,14));t.setSingleLine(lines==1);t.setMinLines(lines);if(lines>1)t.setMaxLines(Math.max(lines,8));t.setMinHeight(dp(50));put(t);return t;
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
    void back(){
        if(stack.size()>1){stack.pop();safe(stack.peek());}else if(profile!=null&&!"Home".equals(tab))root("Home",this::home);else finish();
    }
    void page(String title,String subtitle){
        epoch++;dispose();busy=false;
        FrameLayout surface=new FrameLayout(this);surface.setBackgroundColor(bg);
        LinearLayout base=col();base.setBackgroundColor(bg);
        // Keep forms and paragraphs readable on large tablets without changing phone layout.
        int max=getResources().getConfiguration().screenWidthDp>760?dp(760):-1;
        surface.addView(base,new FrameLayout.LayoutParams(max,-1,Gravity.CENTER_HORIZONTAL));
        if(Build.VERSION.SDK_INT>=30)surface.setOnApplyWindowInsetsListener((v,i)->{
            Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime()|WindowInsets.Type.displayCutout());
            v.setPadding(in.left,in.top,in.right,in.bottom);return i;});
        setContentView(surface);
        header=col();pad(header,20,12);
        header.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{panel,dark?0xff1b1530:0xfff2eafa}));
        LinearLayout top=rowLayout();
        if(stack.size()>1){TextView back=button("‹",this::back,false);back.setContentDescription("Back");back.setTextSize(23);top.addView(back,dp(46),dp(46));top.addView(new Space(this),dp(12),1);}
        ImageView logoMark=new ImageView(this);logoMark.setImageResource(R.drawable.web_brand_logo);logoMark.setImageTintList(null);
        logoMark.setContentDescription(null);logoMark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        top.addView(logoMark,dp(31),dp(31));top.addView(new Space(this),dp(9),1);
        TextView logo=text("ilm AI",15,accent,true);flex(top,logo);
        if(profile!=null){TextView account=button(str(profile,"full_name","A").substring(0,1).toUpperCase(Locale.ROOT),()->push(this::account),false);
            account.setContentDescription("Your account");top.addView(account,dp(46),dp(46));}
        add(header,top,12);add(header,text(title,28,ink,true),0);if(!subtitle.isEmpty())add(header,text(subtitle,14,muted,false),2);add(base,header,0);
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);body=col();pad(body,20,10);scroll.addView(body);
        base.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(profile!=null){
            View divider=new View(this);divider.setBackgroundColor(line);base.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
            LinearLayout nav=rowLayout();nav.setBackgroundColor(panel);pad(nav,8,7);
            String[] tabs={"Home","Study",teacher()?"AI tools":parent()?"Family":"Tutor","Games","Explore"};
            String[] symbols={"⌂","▤","✦","◈","☷"};
            Runnable[] pages={this::home,()->practice.books(teacher()),this::roleTool,school::games,tools::explore};
            for(int i=0;i<tabs.length;i++){
                final int index=i;String dest=tabs[i];boolean selected=tab.equals(dest);
                LinearLayout item=col();item.setGravity(Gravity.CENTER);item.setMinimumHeight(dp(54));pad(item,3,4);
                if(selected)item.setBackground(touchShape(soft,line,14));else item.setBackground(touchShape(panel,0,14));
                TextView symbol=text(symbols[i],20,selected?accent:muted,true);symbol.setGravity(Gravity.CENTER);item.addView(symbol);
                TextView label=text(dest,13,selected?accent:muted,selected);label.setGravity(Gravity.CENTER);item.addView(label);
                if(selected){View indicator=new View(this);indicator.setBackground(shape(accent,0,3));LinearLayout.LayoutParams indicatorParams=new LinearLayout.LayoutParams(dp(20),dp(3));indicatorParams.topMargin=dp(5);item.addView(indicator,indicatorParams);}
                item.setContentDescription(dest+(selected?", selected":""));item.setOnClickListener(v->root(dest,pages[index]));item.setFocusable(true);flex(nav,item);
            }add(base,nav,0);
        }
    }
    void external(String href){
        Uri uri=Uri.parse(href.startsWith("/")?BuildConfig.STUDY_URL+href:href);
        if(!"https".equals(uri.getScheme())||uri.getHost()==null){toast("This resource requires the Study website.");return;}
        if (href.equals("/privacy") || href.equals("/terms")) {
            push(()->new StudyWorkspace(this).legal(href.substring(1)));
            return;
        }
        if(href.equals("/contact")){
            push(()->{
                page("Contact support","Account, billing and learning help");
                note("support@ilmai.study");
                note("Hanjrai Kalan, Pattoki, Punjab, Pakistan");
                if(profile!=null&&api.signedIn()){
                    EditText message=field("How can we help? (20–4000 characters)","",5);
                    btn("Send to support",()->{
                        String body=val(message);
                        if(body.length()<20||body.length()>4000){toast("Enter 20 to 4000 characters.");return;}
                        confirm("Send this message?","Support can reply to your verified account email.","Send",()->
                            task(()->api.post("support-email",obj("message",body)),ok->{
                                message.setText("");toast("Support message submitted");
                            }));
                    });
                }
                btn("Write email",()->startActivity(new Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:support@ilmai.study"))));
            });
            return;
        }
        startActivity(new Intent(Intent.ACTION_VIEW,uri));
    }
    // Clear session data left behind by older versions once, including on upgrade.
    private void clearStudyWebSession(Runnable done){
        if(!getPreferences(0).contains("webSessionOwner")){done.run();return;}
        getPreferences(0).edit().remove("webSessionOwner").apply();
        WebStorage.getInstance().deleteOrigin(BuildConfig.STUDY_URL);
        CookieManager cookies=CookieManager.getInstance();
        cookies.removeAllCookies(removed->{
            cookies.flush();
            if(!isFinishing()&&!isDestroyed())done.run();
        });
    }
    void createFile(String mime,String name,Consumer<Uri> result){picked=result;startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE,name),73);}
    void pick(String mime,Consumer<Uri> result){
        picked=result;startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime),73);
    }
    @Override protected void onActivityResult(int rc,int result,Intent data){
        super.onActivityResult(rc,result,data);if(rc!=73)return;Consumer<Uri> cb=picked;picked=null;
        if(cb!=null)cb.accept(result==RESULT_OK&&data!=null?data.getData():null);
    }

    void login(){
        profile=null;owner="";stack.clear();stack.push(this::login);page("Welcome back","Sign in with your ilmAI account");
        if(billingRequested)note("Sign in to the same Study account you use online before opening Google Play membership.");
        EditText email=field("Email","",1);email.setInputType(33);EditText pass=password("Password");
        EditText code=field("Authenticator code (if enabled)","",1);
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        btn("Sign in",()->{
            String mail=val(email),pw=pass.getText().toString();if(mail.isEmpty()||pw.isEmpty()){toast("Enter your email and password.");return;}
            String otp=val(code);
            task(()->{api.login(mail,pw,otp);return true;},ok->loadProfile());
        });
        link("Continue with Google",()->task(api::googleUrl,this::external));
        pair("Create account",()->push(this::signup),"Reset password",()->push(this::recover));
        link("Explore offline",()->push(this::offline));
        pair("Privacy",()->external("/privacy"),"Terms",()->external("/terms"));
    }
    void offline(){
        page("Explore offline","Available on this device without signing in");
        tools.spaceSearch("Offline");
        tools.spaceShortcuts();
        section("Interactive projects");
        card("Redline Rush","14 offline modes · local guest progress",()->push(school::redlineRush));
        card("Space Exploration","Travel through the solar system",()->push(()->school.project("space-exploration")));
        card("Plants","Explore plant life from cells to ecosystems",()->push(()->school.project("plants")));
        section("Study tools");
        card("Quick maths","Practise ten multiplication questions",()->push(()->school.round(1,0)));
        card("Open a PDF","Read a document from this device",()->push(vault::publicFiles));
        card("Write a paper",practice.hasManualDraft()?"Continue the saved draft and export separate PDFs":"Create a paper and separate answer key",practice::manualPaper);
        card("Age Counter","Calculate age without sharing your date of birth",()->push(tools::ageCounter));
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
        EditText mail=field("Email","",1);mail.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        btn("Send recovery email",()->{String e=val(mail);
            if(!android.util.Patterns.EMAIL_ADDRESS.matcher(e).matches()){toast("Enter a valid email address.");return;}
            task(()->{api.recover(e);return true;},ok->push(()->recoveryCode(e)));
        });
    }
    void recoveryCode(String email){
        page("Check your email","Follow the recovery link or enter the recovery code if provided.");
        link("Send a new code",()->task(()->{api.recover(email);return true;},v->toast("Recovery email sent")));
        EditText code=field("Recovery code","",1),p=password("New password");
        btn("Update password",()->{String pw=p.getText().toString(),otp=val(code);
            if(otp.isEmpty()||pw.length()<8){toast("Enter the code and at least 8 password characters.");return;}
            task(()->{api.reset(email,otp,pw);return true;},v->loadProfile());
        });
        link("Use another email",this::back);
    }
    void callback(Uri uri){
        page("Signing in","Waiting for Google");
        task(()->{api.exchange(uri);return true;},ok->loadProfile(),e->{login();error(e);});
    }
    void loadProfile(){
        // No account tabs or prior account state while the mandatory setup is checked.
        profile=null;services.close();
        page("Loading account","Checking required Study profile details");
        task(()->{
            JSONObject p=api.profile();
            JSONObject setup="student".equals(p.optString("role"))?api.get("profile-completion"):obj("status","complete");
            return obj("profile",p,"setup",setup);
        },result->{
            JSONObject p=result.getJSONObject("profile"),setup=result.getJSONObject("setup");
            if(!api.id().equals(p.getString("id")))throw new IOException("Account changed. Sign in again.");
            owner=p.getString("id");balanceText="Checking…";
            if(StudentProfileSetup.hasAccess(p.optString("role"),setup.optString("status"))){
                profile=p;root("Home",this::home);services.identify();
            }else if("required".equals(setup.optString("status"))){
                root("Setup",()->requiredStudentProfile(setup));
            }else{
                root("Setup",this::profileSetupUnavailable);
            }
        },e->{
            profile=null;
            root("Setup",this::profileSetupUnavailable);error(e);
        });
    }
    void profileSetupUnavailable(){
        profile=null;
        page("Profile setup unavailable","Try again before opening your online Study tools.");
        btn("Retry profile setup",this::loadProfile);
        if(api.signedIn()){owner=api.id();link("Saved reading (offline)",()->push(vault::offline));}
        link("Account settings",()->push(this::profileSetupAccount));
        link("Sign out",this::signOut);
    }
    void requiredStudentProfile(JSONObject setup){
        profile=null;
        page("Complete your student profile","Select only the missing details. Your existing choices remain unchanged.");
        boolean needsClass=setup.optBoolean("needsClass"),needsGender=setup.optBoolean("needsGender");
        if(!needsClass&&!needsGender){profileSetupUnavailable();return;}
        final boolean university="university".equals(setup.optString("educationLevel"));
        List<StudentProfileSetup.Choice> choices=StudentProfileSetup.choices(setup.optBoolean("canSelectNotEnrolled"));
        String[] names=choices.stream().map(c->c.label).toArray(String[]::new);
        Spinner study=needsClass&&!university?select("Your class or study level",names,names[0]):null;
        final String existingProgram=setup.optString("program",""),existingSemester=setup.optString("semester","");
        EditText program=needsClass?field("Degree / Program (university only)",existingProgram,1):null;
        EditText semester=needsClass?field("Semester / Year (university only)",existingSemester,1):null;
        if(program!=null){program.setEnabled(existingProgram.isEmpty());semester.setEnabled(existingSemester.isEmpty());}
        if(study!=null){
            profileSetupFieldVisibility(program,View.GONE);profileSetupFieldVisibility(semester,View.GONE);
            study.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
                public void onNothingSelected(AdapterView<?> parent){}
                public void onItemSelected(AdapterView<?> parent,View view,int position,long id){
                    int visible="university".equals(choices.get(position).mode)?View.VISIBLE:View.GONE;
                    profileSetupFieldVisibility(program,visible);profileSetupFieldVisibility(semester,visible);
                }
            });
        }
        Spinner gender=needsGender?select("Your gender",new String[]{"Choose","Girl","Boy"},"Choose"):null;
        btn("Save and continue",()->{
            JSONObject payload=obj();
            try{
                if(needsGender){
                    String selected=gender.getSelectedItemPosition()==1?"girl":gender.getSelectedItemPosition()==2?"boy":"";
                    if(!StudentProfileSetup.validGender(selected)){toast("Select your gender.");return;}
                    payload.put("gender",selected);
                }
                if(needsClass){
                    StudentProfileSetup.Choice choice=university?new StudentProfileSetup.Choice("University","university",""):choices.get(study.getSelectedItemPosition());
                    if(choice.mode.isEmpty()){toast("Select your class.");return;}
                    JSONObject selected=obj("mode",choice.mode);
                    if("university".equals(choice.mode)){
                        if(val(program).isEmpty()||val(semester).isEmpty()){toast("Enter your program and semester.");return;}
                        selected.put("program",val(program)).put("semester",val(semester));
                    }else if("early".equals(choice.mode))selected.put("earlyClass",choice.value);
                    else selected.put("grade",choice.value);
                    payload.put("study",selected);
                }
            }catch(JSONException bad){error(bad);return;}
            final String account=owner;
            task(()->{
                if(!account.equals(api.id()))throw new IOException("Account changed.");
                JSONObject response=api.post("profile-completion",payload);
                if(!response.optBoolean("success"))throw new IOException(str(response,"error","Could not save profile."));
                return true;
            },ok->loadProfile());
        });
        link("Saved reading (offline)",()->push(vault::offline));
        link("Account settings",()->push(this::profileSetupAccount));
        link("Sign out",this::signOut);
    }
    void profileSetupFieldVisibility(EditText field,int visibility){
        field.setVisibility(visibility);
        // The form builder creates a separate accessible caption for each input.
        int caption=body.indexOfChild(field)-1;
        if(caption>=0&&body.getChildAt(caption) instanceof TextView)body.getChildAt(caption).setVisibility(visibility);
    }
    void profileSetupAccount(){
        if(!api.signedIn()){login();return;}
        profile=null;owner=api.id();
        page("Account settings","Manage your account without completing your study profile.");
        link("Change password",()->push(this::changePassword));
        link("Two-step verification",()->push(new TwoStep(this)::home));
        pair("Privacy policy",()->external("/privacy"),"Terms",()->external("/terms"));
        link("Sign out",this::signOut);
        section("Account deletion");
        note("Deleting your shared account affects Study and Online. An emailed code and a second confirmation are required.");
        link("Request deletion code",()->confirm("Request a code?","A code will be sent to your verified email.","Send code",()->task(()->api.post("delete-request",obj()),ok->push(this::confirmDelete))));
        link("Back to profile setup",this::loadProfile);
    }
    void signOut(){
        if(busy||Services.transactionInProgress()){toast("Wait for your request to finish.");return;}
        services.close();profile=null;owner="";stack.clear();picked=null;page("Signing out","");
        task(()->{api.logout();return true;},ok->clearStudyWebSession(this::login));
    }
    void refreshBalance(){
        if(balancePending||profile==null||balance==null||!active)return;
        int tag=epoch;String uid=owner;balancePending=true;
        walletWork.execute(()->{
            String label;
            try{
                JSONObject b=api.wallet(false);
                if(!uid.equals(b.optString("id"))||b.isNull("available"))label="Unavailable";
                else label=b.optBoolean("frozen")?"Frozen":String.format(Locale.US,"%,d",b.getLong("available"));
            }catch(Exception e){label="Offline";}
            final String display=label;
            ui.post(()->{balancePending=false;if(valid(tag)&&balance!=null&&uid.equals(owner)){balanceText=display;balance.setText(display);}});
        });
    }
    boolean teacher(){return profile!=null&&("teacher".equals(profile.optString("role"))||"admin".equals(profile.optString("role")));}
    boolean parent(){return profile!=null&&"parent".equals(profile.optString("role"));}
    boolean university(){return profile!=null&&"university".equals(profile.optString("education_level"));}
    void roleTool(){
        if(teacher()){tools.prompt("teacher","Teacher assistant","Class and instructions","input");return;}
        if(parent()){school.family();return;}
        if(university()){school.university();return;}
        if(profile!=null&&(!profile.optBoolean("is_profile_complete")||!profile.optBoolean("ai_onboarding_complete"))){editProfile();return;}
        if(profile!=null&&!profile.isNull("sponsored_institution_name")){school.institution();return;}
        tools.chat();
    }
    String own(){return "user_id=eq."+enc(owner);}
    String read(String key){return api.store.get(Rules.fileName(owner,key));}
    void save(String key,String data){try{api.store.put(Rules.fileName(owner,key),data);}catch(Exception e){error(e);}}
    JSONArray saved(String key){try{return new JSONArray(read(key));}catch(Exception e){return new JSONArray();}}
    static String studyDuration(long seconds){
        long minutes=seconds/60;
        if(minutes>=60)return minutes/60+"h "+minutes%60+"m";
        if(minutes>0)return minutes+"m "+seconds%60+"s";
        return seconds+"s";
    }
    void home(){
        String name=str(profile,"full_name","Learner").trim().split(" ")[0];
        page("Dashboard",str(profile,"grade_level",profile.optString("role")).replace('_',' ')+"   ·   "+str(profile,"board","Study")+"   ·   "+str(profile,"subscription_tier","Check plan"));
        int hour=Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String greeting=hour<12?"Good morning":hour<17?"Good afternoon":"Good evening";
        card(greeting+", "+name+"! 👋","Ready for your next study session?",null);
        LinearLayout hero=col();hero.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{dark?0xff241341:0xff6537d1,dark?0xff12354f:0xff3a81ce}));((GradientDrawable)hero.getBackground()).setCornerRadius(dp(22));
        pad(hero,19,18);add(hero,text("SHARED BALANCE",12,0xffe3e3ff,true),3);
        balance=text(balanceText,31,Color.WHITE,true);add(hero,balance,9);
        add(hero,text("Available tokens",14,Color.WHITE,false),0);
        hero.setOnClickListener(v->refreshBalance());put(hero);refreshBalance();
        dashboardRow(dashboardTile(String.valueOf(profile.optInt("xp")),"Total XP",0xff9855e9,null),
            dashboardTile("Level "+profile.optInt("level"),"Level",0xffe69a31,null));
        dashboardRow(dashboardTile(profile.optInt("streak")+" days","Streak",0xffeb587e,null),
            dashboardTile(studyDuration(profile.optLong("total_study_time")),"Study Time",0xff399de3,()->push(tools::progress)));
        if("student".equals(profile.optString("role"))&&(!profile.optBoolean("is_profile_complete")||!profile.optBoolean("ai_onboarding_complete")))card("Finish your profile","Choose your class and board",()->push(this::editProfile));
        if(teacher())card("Test Paper Studio","Choose chapters, edit a paper and export as PDF",()->push(()->practice.books(true)));
        if("parent".equals(profile.optString("role")))card("Family","Linked students, messages and goals",()->push(school::family));
        if("university".equals(profile.optString("education_level")))card("University tools","Research, writing and projects",()->push(school::university));
        section("Quick Actions");
        if(teacher()||parent()||university()){
            pair(teacher()?"Paper Studio":"Practice & Tests",()->push(()->practice.books(teacher())),"Scan & solve",()->push(tools::scan));
            pair(teacher()?"Teacher AI":parent()?"Family":"University",()->push(this::roleTool),"My library",()->push(()->vault.library(0,"")));
        }else{
            pair("Ask AI Tutor",()->push(this::roleTool),"Quick Quiz",()->push(()->practice.books(false)));
            pair("Past Papers",()->push(()->vault.past(0)),"Flashcards",()->push(tools::decks));
        }
        tools.spaceSearch("Home");
        tools.spaceShortcuts();
        section("Your workspace");
        card("Paper drafts",practice.hasManualDraft()?"Continue your local paper":"Write a paper without generating questions",practice::manualPaper);
        card("Planner","Today’s tasks and weekly routine",()->push(tools::planner));
        card("Revision","Flashcards, notes and saved questions",()->push(tools::revision));
        card("Quiz Results","Review completed quizzes",()->push(tools::quizResults));
        card("Progress","Recent learning activity and results",()->push(tools::progress));
        pair("Notifications",()->push(school::notifications),"All tools",()->root("Explore",tools::explore));
        services.banner();
    }
    void changePassword(){
        page("Change password","Verify your current password first.");
        EditText current=password("Current password"),replacement=password("New password"),repeat=password("Confirm new password");
        EditText code=field("Authenticator code (if enabled)","",1);
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        btn("Update password",()->{
            String old=current.getText().toString(),next=replacement.getText().toString(),otp=val(code),uid=owner;
            if(old.isEmpty()||next.length()<8){toast("Enter your current password and at least 8 characters for the new one.");return;}
            if(!next.equals(repeat.getText().toString())){toast("Passwords do not match.");return;}
            task(()->{api.updatePassword(uid,old,next,otp);return true;},ok->{
                toast("Password updated");
                clearStudyWebSession(this::back);
            });
        });
    }
    void inviteFriend(){
        page("Invite & share","You both get coins when your friend subscribes.");
        task(()->api.get("referral-code").getJSONObject("data").getString("code"),code->{
            String url=BuildConfig.STUDY_URL+"/register?ref="+enc(code);
            note("Your code · "+code);
            pair("Copy link",()->{
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Study invite",url));
                toast("Link copied");
            },"Share",()->startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,url),"Invite a friend")));
        });
    }
    void linkedAccounts(){
        page("Switch profile","Linked Study accounts");
        link("Link another account",()->push(()->{
            page("Link account","Verify the other account with your password.");
            EditText email=field("Email","",1),pass=password("Password");
            btn("Link",()->{
                JSONObject payload=obj("email",val(email),"password",pass.getText().toString());
                pass.setText("");
                task(()->api.post("linked-accounts",payload),ok->back());
            });
        }));
        task(()->api.get("linked-accounts").getJSONObject("data").getJSONArray("linkedAccounts"),accounts->{
            if(accounts.length()==0)note("No other profiles linked yet.");
            for(int i=0;i<accounts.length();i++){
                JSONObject account=row(accounts,i);
                card(str(account,"fullName","Study account"),account.optString("role")+" · "+account.optString("maskedEmail"),
                    ()->push(()->switchProfile(account)));
            }
        });
    }
    void switchProfile(JSONObject target){
        page("Switch profile",target.optString("maskedEmail"));
        String id=target.optString("id"),previous=owner;
        EditText pass=password("Password"),code=field("Authenticator code (if enabled)","",1);
        code.setInputType(InputType.TYPE_CLASS_NUMBER);
        btn("Switch",()->{
            if(Services.transactionInProgress()){toast("Finish the Play request first.");return;}
            String secret=pass.getText().toString(),otp=val(code);
            if(secret.isEmpty()){toast("Enter the account password.");return;}
            pass.setText("");code.setText("");
            task(()->api.switchCandidate(id,secret,otp),next->{
                api.activate(previous,next);
                services.close();profile=null;owner="";stack.clear();picked=null;
                page("Switching profile","Loading the linked account");
                clearStudyWebSession(this::loadProfile);
            });
        });
        link("Unlink account",()->confirm("Remove link?","Neither account will be deleted.","Unlink",()->
            task(()->api.write("linked_accounts","id=eq."+enc(id),null),ok->back())));
    }
    void notificationSettings(){
        page("Notification preferences","Synced with your Study account");
        task(()->api.get("notification-settings").getJSONObject("data").getJSONObject("preferences"),prefs->{
            String[] keys={"browserNotifications","studyReminders","weakSubjectAlerts","routineTestAlerts","parentMessages","studentChat","achievements","schoolJoinRequests","dailyStudyEmails"};
            for(String key:keys){
                CheckBox option=new CheckBox(this);
                option.setText(Character.toUpperCase(key.charAt(0))+key.substring(1).replaceAll("([A-Z])"," $1").toLowerCase(Locale.ROOT));
                option.setTextColor(ink);
                option.setChecked(prefs.getBoolean(key));
                option.setOnCheckedChangeListener((v,on)->{
                    try{prefs.put(key,on);}catch(JSONException e){error(e);}
                });
                put(option);
            }
            btn("Save preferences",()->{
                JSONObject body=obj("preferences",prefs);
                task(()->api.post("notification-settings",body),ok->{toast("Preferences saved");back();});
            });
        });
    }
    void account(){
        page("Account",str(profile,"full_name","Student"));
        if("admin".equals(profile.optString("role")))link("Platform administration",()->push(new PlatformAdmin(this)::home));
        card(str(profile,"subscription_tier","Unknown")+" plan",str(profile,"subscription_expires_at","Shared with ilmAI Online"),()->push(services::billing));
        card("Profile",profile.optString("role")+"   ·   "+str(profile,"grade_level","Choose a grade"),()->push(this::editProfile));
        pair("Refresh profile",this::loadProfile,dark?"Light mode":"Dark mode",()->{getPreferences(0).edit().putBoolean("night",!dark).apply();theme();account();});
        link("Choose theme",()->{
            String[] labels=new String[THEME_FAMILIES.length];
            for(int i=0;i<labels.length;i++){
                String label=THEME_FAMILIES[i].replace("theme-","");
                labels[i]=label.substring(0,1).toUpperCase(Locale.ROOT)+label.substring(1);
            }
            new AlertDialog.Builder(this).setTitle("Theme").setItems(labels,(dialog,index)->{
                getPreferences(0).edit().putString("themeFamily",THEME_FAMILIES[index]).apply();
                theme();account();
            }).show();
        });
        link("Career profile",()->push(new StudyWorkspace(this)::career));
        pair("Notifications",()->push(this::notificationSettings),"Downloads",()->push(vault::offline));
        if(!teacher())link("Parent & sharing",()->push(school::family));
        if("student".equals(profile.optString("role")))link("Applications",()->push(school::studentApplications));
        link("Avatar",()->push(new StudyWorkspace(this)::avatar));
        link("Change profile photo",()->pick("image/*",uri->
            confirm("Use this profile photo?","This replaces your account photo on Study.","Upload",()->
                task(()->api.avatar(tools.photo(uri,1024)),ok->toast("Profile photo updated")))));
        if("student".equals(profile.optString("role")))link("Gender · "+str(profile,"gender","Choose"),()->{
            new AlertDialog.Builder(this).setTitle("Gender").setItems(new String[]{"Girl","Boy"},(dialog,index)->{
                String value=index==0?"girl":"boy";
                confirm("Save "+value+"?","This can be changed once every seven days.","Save",()->
                    task(()->api.post("profile-gender",obj("gender",value)),ok->{profile.put("gender",value);account();}));
            }).show();
        });
        link("Study web language · "+("roman-ur".equals(profile.optString("preferred_language"))?"Roman Urdu":"English"),()->
            new AlertDialog.Builder(this).setTitle("Study web language").setItems(new String[]{"English","Roman Urdu"},(d,i)->{
                String language=i==0?"en":"roman-ur";
                String accountId=owner;
                task(()->api.writeOwnProfile(accountId,obj("preferred_language",language)),ok->{if(accountId.equals(owner)){profile.put("preferred_language",language);account();}});
            }).show());
        if(!"principal".equals(profile.optString("role")))link("Switch profile",()->push(this::linkedAccounts));
        pair("Invite & share",()->push(this::inviteFriend),"Change password",()->push(this::changePassword));
        link("Two-step verification",()->push(new TwoStep(this)::home));
        link("Ad privacy choices",services::privacy);
        pair("Privacy policy",()->external("/privacy"),"Terms",()->external("/terms"));
        link("Sign out",()->confirm("Sign out?","This ends the session on this device.","Sign out",this::signOut));
        section("Account deletion");
        note("Deleting your shared account affects Study and Online. An emailed code and a second confirmation are required.");
        link("Request deletion code",()->confirm("Request a code?","A code will be sent to your verified email.","Send code",()->task(()->api.post("delete-request",obj()),ok->push(this::confirmDelete))));
    }
    void confirmDelete(){
        if(Services.transactionInProgress()){toast("Finish the Play request first.");return;}
        page("Delete account","Check your email for a six-digit code.");
        EditText code=field("Code","",1);code.setInputType(2);
        btn("Review permanent deletion",()->{
            String otp=val(code);if(!otp.matches("[0-9]{6}")){toast("Enter six digits.");return;}
            confirm("Permanently delete your account?","Your account and associated study data will be removed. This cannot be undone.","Delete permanently",
                ()->task(()->api.post("delete-confirm",obj("otp",otp)),ok->{vault.wipe();services.close();api.clear();clearStudyWebSession(this::login);toast("Account deleted.");}));
        });
    }
    void editProfile(){
        page("Profile","Your changes will also appear on Study web.");
        EditText name=field("Full name",str(profile,"full_name",""),1),bio=field("About you",str(profile,"bio",""),3);
        String existing=str(profile,"username","");
        EditText username=field("Username",existing,1);
        EditText birth=field("Date of birth (YYYY-MM-DD)",str(profile,"date_of_birth",""),1);
        Spinner board=select("Board",new String[]{"Choose","FBISE","BISE_LHR","BISE_KHI","BISE_RWP","BISE_FSD","AKU","CBSE","ICSE","STATE_BOARD_IN","OTHER"},profile.optString("board"));
        Spinner grade=select("Grade",new String[]{"Choose","GRADE_9","GRADE_10","GRADE_11","GRADE_12","O_LEVEL","A_LEVEL"},profile.optString("grade_level"));
        String earlyClass=str(profile,"early_learning_class","");
        boolean hasEarly=StudentProfileSetup.choices(true).stream().anyMatch(c->c.mode.equals("early")&&c.value.equals(earlyClass));
        if(hasEarly)for(StudentProfileSetup.Choice c:StudentProfileSetup.choices(true))if(c.value.equals(earlyClass))note("Current younger class: "+c.label+". Leave Grade unchanged to keep it.");
        boolean independent="student".equals(profile.optString("role"))&&profile.isNull("sponsored_institution_name");
        boolean university="university".equals(profile.optString("education_level"));
        Spinner level=independent?select("Study mode",new String[]{"School or college","University"},university?"University":"School or college"):null;
        EditText program=independent?field("University programme (if applicable)",str(profile,"university_program",""),1):null;
        EditText semester=independent?field("Semester (university only)",str(profile,"university_semester",""),1):null;
        if(independent)note("Saving your study mode completes the class selection. Optional AI personalization can be filled in later.");
        btn("Save profile",()->{
            if(val(name).isEmpty()){toast("Enter your name.");return;}
            String handle=val(username).toLowerCase(Locale.ROOT);
            boolean changed=!handle.equalsIgnoreCase(existing);
            if(changed&&!handle.matches("[a-z0-9._]{3,30}")){toast("Use 3–30 letters, digits, dots or underscores.");return;}
            String date=val(birth);
            try{
                if(!date.isEmpty()&&java.time.LocalDate.parse(date).isAfter(java.time.LocalDate.now())){toast("Date of birth cannot be in the future.");return;}
            }catch(java.time.DateTimeException e){toast("Use YYYY-MM-DD.");return;}
            JSONObject payload=obj("full_name",val(name),"bio",val(bio),"date_of_birth",date.isEmpty()?JSONObject.NULL:date,"username",changed?handle:null);
            if(independent){
                boolean uni=level.getSelectedItemPosition()==1;
                if(uni&&(val(program).isEmpty()||val(semester).isEmpty())){toast("Enter both programme and semester.");return;}
                if(!uni&&grade.getSelectedItemPosition()==0&&!hasEarly){toast("Select class.");return;}
                String mode=uni?"university":(choose(grade).matches("GRADE_1[12]")||"A_LEVEL".equals(choose(grade)))?"college":"school";
                try{
                    payload.put("education_level",mode).put("is_profile_complete",true).put("onboarding_completed",true).put("ai_onboarding_complete",true);
                    if(uni)payload.put("university_program",val(program)).put("university_semester",val(semester));
                    else{if(grade.getSelectedItemPosition()>0)payload.put("grade_level",choose(grade)).put("early_learning_class",JSONObject.NULL);if(board.getSelectedItemPosition()>0)payload.put("board",choose(board));}
                }catch(JSONException bad){error(bad);return;}
            }
            String account=owner;
            task(()->{
                if(changed&&!api.get("profile-username?username="+enc(handle)).optBoolean("available"))throw new IOException("Username unavailable.");
                if(!account.equals(api.id()))throw new IOException("Account changed.");
                return api.writeOwnProfile(account,payload);
            },ok->loadProfile());
        });
        link("Dashboard",()->root("Home",this::home));
    }
}
