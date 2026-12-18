package study.ilmai.mobile;

import android.widget.TextView;
import android.widget.EditText;
import android.view.View;
import android.view.ViewGroup;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import static study.ilmai.mobile.StudyApi.obj;

@RunWith(AndroidJUnit4.class)
public class StudySmokeTest {
    private TextView find(View v,String text){
        if(v instanceof TextView && text.contentEquals(((TextView)v).getText()))return (TextView)v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){
            TextView x=find(g.getChildAt(i),text);if(x!=null)return x;}}
        return null;
    }
    private EditText field(View v,String hint){
        if(v instanceof EditText&&hint.contentEquals(((EditText)v).getHint()))return (EditText)v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){EditText e=field(g.getChildAt(i),hint);if(e!=null)return e;}}
        return null;
    }
    @Test public void manualDraftAndSearch(){
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                String guestKey=a.practice.manualKey();a.api.store.remove(guestKey);
                a.practice.manualPaper();
                field(a.body,"Paper title").setText("Biology practice");
                find(a.body,"Add a question").performClick();
                field(a.body,"Question and parts").setText("Explain photosynthesis");
                field(a.body,"Teacher answer only").setText("Plants make sugars using light.");
                find(a.body,"Save question").performClick();
                assertNotNull(find(a.body,"1. Explain photosynthesis"));
                assertNotNull(find(a.body,"Student PDF"));
                a.back();a.practice.manualPaper();
                assertEquals("Biology practice",field(a.body,"Paper title").getText().toString());
                assertNotNull(find(a.body,"1. Explain photosynthesis"));
                a.back();a.api.store.remove(guestKey);
                a.owner="00000000-0000-4000-8000-000000000001";
                a.profile=obj("id",a.owner,"full_name","Demo","role","student");
                assertNotEquals(guestKey,a.practice.manualKey());
                a.root("Explore",a.tools::explore);
                assertNull(find(a.body,"Test Paper Studio"));
                assertNotNull(find(a.body,"Practice and full tests"));
                field(a.body,"Search tools and modules").setText("AGE counter");
                assertNotNull(find(a.body,"Age Counter"));
                assertNull(find(a.body,"Practice and full tests"));
                field(a.body,"Search tools and modules").setText("zzz-invalid");
                assertNotNull(find(a.body,"No tools match your search."));
                a.push(()->a.school.project("plants"));
                assertNotNull(find(a.body,"Open interactive 3D"));
                assertNotNull(find(a.body,"Roots"));
            });
        }
    }
    @Test public void careerAndAvatar(){
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                a.owner="00000000-0000-4000-8000-000000000001";
                a.profile=obj("id",a.owner,"full_name","Learner","role","student");
                a.root("Explore",a.tools::explore);
                assertNotNull(find(a.body,"Career Counselor"));assertNotNull(find(a.body,"Avatar customizer"));
                assertNotNull(find(a.body,"Live classes"));
                assertEquals(2,Career.interests("Maths, Maths، Biology").length());
                Career c=new Career(a);
                a.push(()->c.edit(obj("preferred_city","Lahore","interests",Career.interests("Biology, Computing"))));
                assertEquals("Lahore",field(a.body,"Preferred city").getText().toString());
                assertNotNull(find(a.body,"Save career profile"));
                c.details(obj("recommended_careers",new org.json.JSONArray().put(obj("title","Botanist"))));
                assertNotNull(find(a.body,"Title: Botanist"));
                org.json.JSONObject crown=obj("slot","accessory","id","crown","name","Champion Crown","coin_price",120,"svg_asset_url","/avatar/placeholders/accessory-crown.svg");
                assertEquals(120,Avatar.price(crown,Collections.emptySet()));
                assertEquals(0,Avatar.price(crown,Collections.singleton("crown")));
                assertEquals("",Avatar.asset(obj("svg_asset_url","https://invalid.example/crown.svg")));
                a.page("Avatar","");new Avatar(a).show(obj("coins",140,"catalog",new org.json.JSONArray().put(crown)));
                ((View)find(a.body,"Champion Crown").getParent().getParent()).performClick();
                assertNotNull(find(a.body,"Buy and equip"));
                assertNull(a.live);
            });
        }
    }
    @Test public void liveClassLobbyDoesNotAutoJoin(){
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                a.owner="00000000-0000-4000-8000-000000000001";
                a.profile=obj("id",a.owner,"role","student");
                LiveClasses sessions=new LiveClasses(a);
                a.root("Explore",()->{a.page("Classes","");sessions.render(new org.json.JSONArray().put(obj("id",a.owner,"title","Biology live")),new org.json.JSONArray());});
                ((View)find(a.body,"Biology live").getParent().getParent()).performClick();
                assertNotNull(find(a.body,"Join class"));assertNull(find(a.body,"End class for everyone"));assertNull(a.live);
                a.profile=obj("id",a.owner,"role","teacher");sessions.lobby(a.owner,"Physics");
                assertNotNull(find(a.body,"End class for everyone"));assertNull(a.live);
                sessions.lobby("../invalid","Physics");assertNull(find(a.body,"Join class"));
            });
        }
    }
    @Test public void mediaRendererCanCloseWithoutJoining(){
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                LiveMedia media=new LiveMedia(a,false,new LiveMedia.Listener(){
                    public void joined(){fail("A room cannot join without an explicit connection.");}
                    public void disconnected(){}
                    public void controls(boolean speak,boolean mic,boolean camera){assertFalse(mic||camera);}
                    public void status(String message){}
                });
                assertNotNull(media.view());
                media.close();media.close();
                assertNull(a.live);
            });
        }
    }
    @Test public void accountNavigation(){
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                assertEquals(android.content.Intent.ACTION_MAIN,a.getIntent().getAction());
                assertNull(a.getIntent().getData());
                assertFalse(BuildConfig.TEST_ADS);assertFalse(BuildConfig.TEST_STORE);
                assertNotNull(find(a.body,"Sign in"));
                find(a.body,"Create account").performClick();
                assertNotNull(find(a.header,"Create an account"));
                a.getOnBackPressedDispatcher().onBackPressed();
                assertNotNull(find(a.body,"Continue with Google"));
                find(a.body,"Reset password").performClick();assertNotNull(find(a.body,"Send recovery email"));
                a.back();assertNotNull(find(a.body,"Sign in"));
            });
        }
    }
    @Test public void offlinePaperEditor(){
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                a.api.store.remove(a.practice.manualKey());
                find(a.body,"Explore offline").performClick();
                assertNotNull(find(a.body,"Plants"));
                assertNotNull(find(a.body,"Space Exploration"));
                View row=(View)find(a.body,"Write a paper").getParent().getParent();row.performClick();
                assertNull(find(a.body,"Assign original to my class"));
                find(a.body,"Add a question").performClick();
                assertNotNull(find(a.body,"Teacher answer only"));
                a.back();a.back();assertNotNull(find(a.header,"Explore offline"));a.api.store.remove(a.practice.manualKey());
            });
        }
    }
    @Test public void privateRevisionAndProjects(){
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                a.owner="00000000-0000-4000-8000-000000000001";
                a.profile=obj("id",a.owner,"full_name","Demo","role","student");
                a.root("Explore",a.tools::explore);assertNotNull(find(a.body,"Practice and full tests"));
                a.tools.bookmark("insulin");assertEquals("insulin",a.saved("stars").optString(0));
                a.owner="00000000-0000-4000-8000-000000000002";assertEquals(0,a.saved("stars").length());
                a.owner="00000000-0000-4000-8000-000000000001";a.vault.wipe();
                a.push(a.tools::planner);assertNotNull(find(a.body,"Add to today"));a.back();
                a.push(a.school::projects);assertNotNull(find(a.body,"Plants"));
                try{
                    for(String slug:new String[]{"plants","space-exploration"}){
                        try(java.io.InputStream in=a.getAssets().open("project-experiences/"+slug+"/index.html")){assertTrue(in.read()>=0);}
                    }
                }catch(Exception e){throw new AssertionError(e);}
            });
        }
    }
    @Test public void paperRender()throws Exception{
        List<Practice.Item> questions=Collections.singletonList(new Practice.Item("Short","پودے خوراک کیسے بناتے ہیں؟",new String[0],"Photosynthesis",3));
        for(boolean key:new boolean[]{false,true}){
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            Practice.print(out,obj("title","Science","timeAllowed",30),questions,key);
            assertTrue(out.size()>1000);assertEquals("%PDF",new String(out.toByteArray(),0,4,"US-ASCII"));
        }
    }
}
