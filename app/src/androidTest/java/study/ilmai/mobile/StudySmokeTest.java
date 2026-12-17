package study.ilmai.mobile;

import android.widget.TextView;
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
                find(a.body,"Explore offline").performClick();
                assertNotNull(find(a.body,"Plants"));
                assertNotNull(find(a.body,"Space Exploration"));
                View row=(View)find(a.body,"Write a paper").getParent().getParent();row.performClick();
                assertNull(find(a.body,"Assign original to my class"));
                find(a.body,"Add a question").performClick();
                assertNotNull(find(a.body,"Teacher answer only"));
                a.back();a.back();assertNotNull(find(a.header,"Explore offline"));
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
