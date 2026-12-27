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
    @Test public void appDoesNotRequestUnusedScreenCapture() throws Exception {
        android.content.Context ctx=androidx.test.core.app.ApplicationProvider.getApplicationContext();
        android.content.pm.PackageManager pm=ctx.getPackageManager();
        android.content.pm.PackageInfo info=pm.getPackageInfo(ctx.getPackageName(),android.content.pm.PackageManager.GET_PERMISSIONS | android.content.pm.PackageManager.GET_SERVICES);
        assertNotNull(info.requestedPermissions);
        java.util.List<String> permissions=java.util.Arrays.asList(info.requestedPermissions);
        assertFalse(permissions.contains("android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION"));
        assertTrue(permissions.contains(android.Manifest.permission.CAMERA));
        assertTrue(permissions.contains(android.Manifest.permission.RECORD_AUDIO));
        if(info.services!=null)for(android.content.pm.ServiceInfo service:info.services){
            assertNotEquals("io.livekit.android.room.track.screencapture.ScreenCaptureService",service.name);
        }
    }
    @Test public void digitalAssetStatementMatchesDebugSite() throws Exception {
        android.content.Context ctx=androidx.test.core.app.ApplicationProvider.getApplicationContext();
        org.json.JSONArray statements=new org.json.JSONArray(ctx.getString(R.string.asset_statements));
        assertEquals("delegate_permission/common.handle_all_urls",statements.getJSONObject(0).getJSONArray("relation").getString(0));
        assertEquals("https://ilmai.study",statements.getJSONObject(0).getJSONObject("target").getString("site"));
    }
    @Test public void primaryLauncherAndNativeWorkspaceRemainInSamePackage(){
        android.content.Context ctx=androidx.test.core.app.ApplicationProvider.getApplicationContext();
        android.content.Intent launch=ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
        assertNotNull(launch);
        assertEquals(OnlineStudyActivity.class.getName(),launch.getComponent().getClassName());
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                a.root("Offline",a::offline);
                assertNotNull(find(a.body,"Space Exploration"));
            });
        }
    }
    @Test public void projectsExposeExperimentsAndMissionsBeforeOpeningAnOverview(){
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                a.root("Projects",a.school::projects);
                assertNotNull(find(a.body,"Space experiments"));
                assertNotNull(find(a.body,"3D Space Fabric · spacetime curvature"));
                assertNotNull(find(a.body,"Relativity · time dilation"));
                assertNotNull(find(a.body,"Spacecraft and missions"));
                assertNotNull(find(a.body,"Voyager 1"));
                assertNotNull(find(a.body,"All spacecraft and missions"));
                assertNotNull(find(a.body,"Plants"));
                ((View)find(a.body,"3D Space Fabric · spacetime curvature").getParent().getParent()).performClick();
                assertTrue(a.body.getChildAt(0) instanceof LessonScene);
            });
        }
    }
    @Test public void incompleteStudentsSeeOnlyMissingSetupFields(){
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                a.root("Setup",()->a.requiredStudentProfile(obj("status","required","needsClass",true,"needsGender",true,"educationLevel","school","canSelectNotEnrolled",true)));
                assertNotNull(find(a.body,"Your class or study level"));
                assertNotNull(find(a.body,"Your gender"));
                assertNotNull(find(a.body,"Account settings"));
                assertNotNull(find(a.body,"Saved reading (offline)"));
                assertNotNull(find(a.body,"Save and continue"));
                assertNull(a.profile);
                a.root("Setup",()->a.requiredStudentProfile(obj("status","required","needsClass",false,"needsGender",true,"educationLevel","school")));
                assertNull(find(a.body,"Your class or study level"));
                assertNotNull(find(a.body,"Your gender"));
            });
        }
    }
    @Test public void paperAndPracticeSettingsKeepFullAndSmartExplicit(){
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                org.json.JSONArray chapters=new org.json.JSONArray().put("chapter-1");
                org.json.JSONObject book=obj("id","book-1","subject_id","subject-1","grade_level","GRADE_9","board","BISE_LHR");
                org.json.JSONObject availability=obj("chapter-1",obj("mcq",5,"short",3,"long",2,"numerical",1));
                a.root("Study",()->a.practice.form(book,chapters,null,false,availability,"full"));
                assertNotNull(find(a.header,"Full syllabus · 1 chapter(s)"));
                assertNotNull(find(a.body,"Begin test"));
                assertNotNull(field(a.body,"Multiple choice   ·   up to 5"));
                a.root("Study",()->a.practice.form(book,chapters,null,true,availability,"smart"));
                assertNotNull(find(a.header,"Smart Syllabus · 1 chapter(s)"));
                assertNotNull(find(a.body,"Create editable paper"));
                assertNotNull(field(a.body,"Title"));
            });
        }
    }
    @Test public void directSpaceSearch(){
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                a.root("Offline",a::offline);
                String hint="Voyager 1, Mars, gravity…";
                field(a.body,hint).setText("voygar 1");
                View hit=find(a.body,"Voyager 1");
                assertNotNull(hit);
                ((View)hit.getParent().getParent()).performClick();
                assertTrue(a.body.getChildAt(0) instanceof ProbeMap);
                find(a.body,"Launch").performClick();
                find(a.body,"Today").performClick();
                a.back();
                assertEquals("voygar 1",field(a.body,hint).getText().toString());
                field(a.body,hint).setText("");
                for(String name:new String[]{"Space Fabric","Rocket Design","Galaxy View"}){
                    find(a.body,name).performClick();
                    assertTrue(a.body.getChildAt(0) instanceof LessonScene);
                    a.back();
                }
            });
        }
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
                assertNull(find(a.body,"Image generator"));
                assertNotNull(find(a.body,"Scan and solve"));
                field(a.body,"Search tools and modules").setText("space fabric");
                assertNotNull(find(a.body,"Space Fabric"));
                field(a.body,"Search tools and modules").setText("JWST");
                assertNotNull(find(a.body,"James Webb Space Telescope"));
                field(a.body,"Search tools and modules").setText("AGE counter");
                assertNotNull(find(a.body,"Age Counter"));
                assertNull(find(a.body,"Practice and full tests"));
                field(a.body,"Search tools and modules").setText("zzz-invalid");
                assertNotNull(find(a.body,"No tools match your search."));
                a.push(()->a.school.project("plants"));
                assertNotNull(find(a.body,"Explore in 3D"));
                assertNotNull(find(a.body,"Roots"));
            });
        }
    }
    @Test public void nativeGameAndLessonControls(){
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                a.root("Games",a.school::redlineRush);
                for(String mode:Race.MODES)assertNotNull(mode,find(a.body,mode));
                find(a.body,"Garage · Vortex GT").performClick();
                assertNotNull(find(a.body,"Vector XR"));
                a.back();
                find(a.body,"Race Solara XR").performClick();
                assertTrue(a.body.getChildAt(0) instanceof OceanRun);
                find(a.body,"START").performClick();
                find(a.body,"PAUSE").performClick();
                assertNotNull(find(a.body,"RESUME"));
                a.root("Study",()->a.school.project("plants"));
                find(a.body,"Explore in 3D").performClick();
                assertTrue(a.body.getChildAt(0) instanceof LessonScene);
                find(a.body,"Next").performClick();
                assertNotNull(find(a.body,"Stem"));
                a.root("Study",()->a.school.project("space-exploration"));
                find(a.body,"Explore in 3D").performClick();
                find(a.body,"Previous").performClick();
                assertNotNull(find(a.body,"Neptune"));
            });
        }
    }
    @Test public void nativeLabsAndOfflineCodex(){
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(a->{
                a.root("Study",()->a.school.project("plants"));
                find(a.body,"Interactive labs").performClick();
                for(String lab:Labs.PLANT)assertNotNull(lab,find(a.body,lab));
                find(a.body,Labs.PLANT[0]).performClick();
                assertTrue(a.body.getChildAt(0) instanceof LessonScene);
                find(a.body,"Viva · English").performClick();
                assertNotNull(find(a.header,"Viva · 5 questions"));
                a.root("Study",()->a.school.project("space-exploration"));
                find(a.body,"Interactive labs").performClick();
                for(SpaceTopic lab:SpaceTopic.values())assertNotNull(lab.title,find(a.body,lab.title));
                find(a.body,"Space codex · 454 entries").performClick();
                assertNotNull(find(a.body,"More entries"));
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
                    for(String slug:new String[]{"plant","codex"}){
                        try(java.io.InputStream in=a.getAssets().open(slug+".json")){assertTrue(in.read()>=0);}
                    }
                }catch(Exception e){throw new AssertionError(e);}
            });
        }
    }
    @Test public void encryptedAccountRoundTrip()throws Exception{
        android.content.Context base=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getTargetContext();
        String sandbox="switch-test-"+java.util.UUID.randomUUID();
        android.content.Context context=new android.content.ContextWrapper(base){
            @Override public android.content.SharedPreferences getSharedPreferences(String name,int mode){
                return base.getSharedPreferences(sandbox,mode);
            }
        };
        try{
            org.json.JSONObject first=obj("user",obj("id","alpha"),"access_token","a","refresh_token","one");
            org.json.JSONObject second=obj("user",obj("id","beta"),"access_token","b","refresh_token","two");
            new SecureStore(context).put("session",first.toString());
            StudyApi api=new StudyApi(context);
            assertEquals("alpha",api.id());
            api.activate("alpha",second);
            assertEquals("beta",new StudyApi(context).id());
            try{api.activate("alpha",first);fail("Stale switch accepted");}catch(java.io.IOException expected){}
            try{api.activate("beta",obj("user",obj("id","alpha")));fail("Incomplete session accepted");}catch(java.io.IOException expected){}
            assertEquals("beta",new StudyApi(context).id());
            api.activate("beta",first);
            assertEquals("alpha",new StudyApi(context).id());
        }finally{base.deleteSharedPreferences(sandbox);}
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
