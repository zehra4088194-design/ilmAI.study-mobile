package study.ilmai.mobile;
import android.content.Context;
import android.net.Uri;
import android.util.Base64;
import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

final class StudyApi {
    static final String REDIRECT="study.ilmai.mobile://auth/callback";
    private final SecureStore store;
    private JSONObject session;
    StudyApi(Context c) { store=new SecureStore(c); try { session=new JSONObject(store.get("session")); } catch(Exception ignored) {} }
    static JSONObject obj(Object... pairs) throws JSONException { JSONObject o=new JSONObject(); for(int i=0;i<pairs.length;i+=2)o.put((String)pairs[i],pairs[i+1]); return o; }
    static String enc(String s){return Uri.encode(s);}
    static class ApiError extends IOException { final int status; ApiError(int s,String m){super(m);status=s;} }
    private String request(String base,String path,String method,JSONObject data,String bearer,boolean supabase) throws Exception {
        HttpURLConnection conn=(HttpURLConnection)new URL(base+path).openConnection();
        conn.setInstanceFollowRedirects(false); conn.setConnectTimeout(15000); conn.setReadTimeout(120000); conn.setRequestMethod(method);
        conn.setRequestProperty("Accept","application/json, text/plain");
        if(supabase)conn.setRequestProperty("apikey",BuildConfig.SUPABASE_KEY);
        if(bearer!=null)conn.setRequestProperty("Authorization","Bearer "+bearer);
        try {
            if(data!=null){conn.setDoOutput(true);conn.setRequestProperty("Content-Type","application/json");try(OutputStream out=conn.getOutputStream()){out.write(data.toString().getBytes(StandardCharsets.UTF_8));}}
            int status=conn.getResponseCode(); InputStream in=status>=200&&status<300?conn.getInputStream():conn.getErrorStream();
            String body=""; if(in!=null){try(InputStream stream=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[8192];int n,total=0;while((n=stream.read(buf))!=-1){total+=n;if(total>8*1024*1024)throw new IOException("Response too large");out.write(buf,0,n);}body=out.toString("UTF-8");}}
            if(status<200||status>=300){String message="Request failed ("+status+")";try{JSONObject err=new JSONObject(body);message=err.optString("msg",err.optString("message",err.optString("error_description",err.optString("error",message))));}catch(Exception ignored){}throw new ApiError(status,message);}
            return body;
        }finally{conn.disconnect();}
    }
    private String auth(String path,JSONObject data,String token)throws Exception{return request(BuildConfig.SUPABASE_URL,"/auth/v1/"+path,"POST",data,token,true);}
    private void save(JSONObject s)throws Exception{if(s.optString("access_token").isEmpty()||s.optString("refresh_token").isEmpty())throw new IOException("Incomplete sign-in response"); if(!s.has("expires_at"))s.put("expires_at",System.currentTimeMillis()/1000+s.optLong("expires_in",3600));store.put("session",s.toString());session=s;}
    synchronized boolean signedIn(){return session!=null;}
    synchronized String id(){return session==null?"":session.optJSONObject("user")==null?"":session.optJSONObject("user").optString("id");}
    synchronized void login(String email,String password)throws Exception{save(new JSONObject(auth("token?grant_type=password",obj("email",email,"password",password),null)));}
    synchronized String googleUrl()throws Exception{byte[] b=new byte[32];new SecureRandom().nextBytes(b);String verifier=Base64.encodeToString(b,Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);String challenge=Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)),Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING);store.put("pkce",obj("verifier",verifier,"time",System.currentTimeMillis()).toString());return BuildConfig.SUPABASE_URL+"/auth/v1/authorize?provider=google&redirect_to="+enc(REDIRECT)+"&code_challenge="+enc(challenge)+"&code_challenge_method=s256";}
    synchronized void exchange(Uri uri)throws Exception{if(!REDIRECT.equals(uri.getScheme()+"://"+uri.getHost()+uri.getPath()))throw new IOException("Invalid sign-in redirect");String code=uri.getQueryParameter("code"),raw=store.get("pkce");store.remove("pkce");if(raw==null||code==null)throw new IOException("Sign-in was cancelled or expired");JSONObject p=new JSONObject(raw);if(System.currentTimeMillis()-p.optLong("time")>600000)throw new IOException("Sign-in expired");save(new JSONObject(auth("token?grant_type=pkce",obj("auth_code",code,"code_verifier",p.getString("verifier")),null)));}
    private synchronized String token()throws Exception{if(session==null)throw new ApiError(401,"Please sign in again");if(session.optLong("expires_at",0)<System.currentTimeMillis()/1000+90){try{save(new JSONObject(auth("token?grant_type=refresh_token",obj("refresh_token",session.getString("refresh_token")),null)));}catch(ApiError e){if(e.status==400||e.status==401){session=null;store.remove("session");}throw e;}}return session.getString("access_token");}
    synchronized void logout()throws Exception{try{if(session!=null)auth("logout?scope=local",null,token());}finally{session=null;store.remove("session");store.remove("pkce");}}
    JSONArray rows(String table,String query)throws Exception{return new JSONArray(request(BuildConfig.SUPABASE_URL,"/rest/v1/"+table+"?"+query,"GET",null,token(),true));}
    JSONObject profile()throws Exception{String t=token();JSONObject u=new JSONObject(request(BuildConfig.SUPABASE_URL,"/auth/v1/user","GET",null,t,true));JSONArray a=rows("profiles","select=id,full_name,role,board,grade_level,education_level,subscription_tier,subscription_expires_at,is_profile_complete,sponsored_institution_name,streak&id=eq."+enc(u.getString("id"))+"&limit=1");if(a.length()==0)throw new IOException("Complete your profile on ilmai.study first");return a.getJSONObject(0);}
    JSONObject wallet()throws Exception{return new JSONObject(request(BuildConfig.STUDY_URL,"/api/mobile/wallet","GET",null,token(),false));}
    String chat(String message,JSONArray history)throws Exception{return request(BuildConfig.STUDY_URL,"/api/mobile/chat","POST",obj("message",message,"history",history,"source","ai_tutor"),token(),false);}
}
