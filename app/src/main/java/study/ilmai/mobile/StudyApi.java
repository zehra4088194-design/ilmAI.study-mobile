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
import java.util.UUID;
import java.util.function.Consumer;
import javax.net.ssl.HttpsURLConnection;

final class StudyApi {
    private static final String REDIRECT="study.ilmai.mobile://auth/callback";
    private static final String AUTH=BuildConfig.SUPABASE_URL+"/auth/v1/";
    private static final String REST=BuildConfig.SUPABASE_URL+"/rest/v1/";
    private static final String MOBILE=BuildConfig.STUDY_URL+"/api/mobile/";
    final SecureStore store;
    private volatile JSONObject session;
    StudyApi(Context c){
        store=new SecureStore(c);
        try {session=new JSONObject(store.get("session"));}catch(Exception ignored){}
    }
    static JSONObject obj(Object... pairs) {
        JSONObject o=new JSONObject();
        try {for(int i=0;i<pairs.length;i+=2)o.put((String)pairs[i],pairs[i+1]);}
        catch(JSONException e){throw new IllegalArgumentException(e);}
        return o;
    }
    static String enc(String s){return Uri.encode(s);}
    static String str(JSONObject o,String key,String fallback){
        if(o==null||o.isNull(key))return fallback;
        String s=o.optString(key); return s.trim().isEmpty()?fallback:s;
    }
    static JSONObject row(JSONArray a,int i){JSONObject x=a.optJSONObject(i);return x==null?new JSONObject():x;}
    static JSONArray array(JSONObject o,String k){JSONArray a=o==null?null:o.optJSONArray(k);return a==null?new JSONArray():a;}
    String id(){JSONObject current=session;return current==null?"":str(current.optJSONObject("user"),"id","");}
    boolean signedIn(){return !id().isEmpty();}
    private synchronized void save(JSONObject s)throws Exception{
        if(s.optString("access_token").isEmpty()||s.optString("refresh_token").isEmpty()||s.optJSONObject("user")==null||str(s.optJSONObject("user"),"id","").isEmpty())
            throw new IOException("Please check your email to complete sign-in.");
        if(!s.has("expires_at"))s.put("expires_at",System.currentTimeMillis()/1000+s.optLong("expires_in",3600));
        store.put("session",s.toString());session=s;
    }
    private synchronized String token()throws Exception {
        if(!signedIn())throw new IOException("Sign in again.");
        if(session.optLong("expires_at",0)<System.currentTimeMillis()/1000+180){
            String owner=id();
            JSONObject next=auth("token?grant_type=refresh_token",obj("refresh_token",session.getString("refresh_token")));
            if(!owner.equals(str(next.optJSONObject("user"),"id","")))throw new IOException("Session changed. Sign in again.");
            save(next);
        }
        return session.getString("access_token");
    }
    synchronized JSONArray factors()throws Exception{
        return array(new JSONObject(call(AUTH+"user","GET",null,token())),"factors");
    }
    synchronized JSONObject enrollTotp()throws Exception{
        return new JSONObject(call(AUTH+"factors","POST",obj("factor_type","totp","issuer","ilmAI Study",
            "friendly_name","Study "+System.currentTimeMillis()),token()));
    }
    private JSONObject verifyTotp(String id,String code,String access)throws Exception{
        String path=AUTH+"factors/"+enc(id);
        JSONObject challenge=new JSONObject(call(path+"/challenge","POST",obj(),access));
        return new JSONObject(call(path+"/verify","POST",obj("challenge_id",challenge.getString("id"),"code",code),access));
    }
    synchronized void confirmTotp(String id,String code,boolean remove)throws Exception{
        String account=id();
        JSONObject verified=verifyTotp(id,code,token());
        if(!account.equals(verified.getJSONObject("user").getString("id")))throw new IOException("Account changed.");
        save(verified);
        if(remove){
            deleteFactor(id);
            session.put("expires_at",0);
            token();
        }
    }
    synchronized void deleteFactor(String id)throws Exception{
        call(AUTH+"factors/"+enc(id),"DELETE",null,token());
    }
    private String send(String url,String method,byte[] bytes,String type,String bearer,Consumer<String> stream)throws Exception {
        boolean sb=url.startsWith(REST)||url.startsWith(AUTH);
        if(!sb&&!url.startsWith(MOBILE))throw new IOException("Unsupported destination.");
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setConnectTimeout(10000);
        c.setReadTimeout(url.startsWith(MOBILE+"wallet")?4500:125000);c.setRequestMethod(method);
        c.setRequestProperty("Accept","application/json, text/plain");
        if(sb)c.setRequestProperty("apikey",BuildConfig.SUPABASE_KEY);
        if(bearer!=null)c.setRequestProperty("Authorization","Bearer "+bearer);
        if(url.startsWith(REST)&&!method.equals("GET"))c.setRequestProperty("Prefer","return=representation");
        try{
            if(bytes!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type",type);
                c.setFixedLengthStreamingMode(bytes.length);try(OutputStream o=c.getOutputStream()){o.write(bytes);}}
            int status=c.getResponseCode();boolean ok=status>=200&&status<300;
            InputStream in=ok?c.getInputStream():c.getErrorStream();
            StringBuilder out=new StringBuilder();long last=0;
            if(in!=null)try(Reader r=new InputStreamReader(in,StandardCharsets.UTF_8)){
                char[] chunk=new char[4096];int n;
                while((n=r.read(chunk))!=-1){
                    if(out.length()+n>12*1024*1024)throw new IOException("Response too large.");
                    out.append(chunk,0,n);
                    if(ok&&stream!=null&&System.currentTimeMillis()-last>90){stream.accept(out.toString());last=System.currentTimeMillis();}
                }
            }
            if(!ok){
                String m="Unable to complete request ("+status+").";
                try{JSONObject e=new JSONObject(out.toString());m=str(e,"msg",str(e,"message",str(e,"error_description",str(e,"error",m))));}catch(JSONException ignored){}
                throw new IOException(m);
            }
            return out.toString();
        }finally{c.disconnect();}
    }
    private String call(String url,String verb,JSONObject data,String bearer)throws Exception{
        return send(url,verb,data==null?null:data.toString().getBytes(StandardCharsets.UTF_8),"application/json",bearer,null);
    }
    private JSONObject auth(String action,JSONObject data)throws Exception{
        String raw=call(AUTH+action,"POST",data,null);return raw.isEmpty()?new JSONObject():new JSONObject(raw);
    }
    // Keep a candidate session out of storage until password, MFA and link checks succeed.
    JSONObject switchCandidate(String link,String password,String code)throws Exception{
        String email=get("linked-target?id="+enc(link)).getJSONObject("data").getString("email");
        JSONObject next;
        try{
            next=verifyCredentials(email,password,code);
        }catch(IOException e){
            post("linked-attempt?id="+enc(link),obj("success",false));throw e;
        }
        if(!email.equalsIgnoreCase(next.getJSONObject("user").getString("email")))throw new IOException("Account changed.");
        call(MOBILE+"action/linked-attempt?id="+enc(link),"POST",obj("success",true),next.getString("access_token"));
        return next;
    }
    synchronized void activate(String expected,JSONObject next)throws Exception{
        if(!expected.equals(id())||expected.isEmpty())throw new IOException("Account changed.");
        save(next);
    }
    private JSONObject verifyCredentials(String email,String password,String code)throws Exception{
        JSONObject next=auth("token?grant_type=password",obj("email",email,"password",password));
        JSONArray factors=array(next.getJSONObject("user"),"factors");
        for(int i=0;i<factors.length();i++){
            JSONObject factor=row(factors,i);
            if(!"verified".equals(factor.optString("status")))continue;
            if(!"totp".equals(factor.optString("factor_type"))||!code.matches("[0-9]{6}"))
                throw new IOException("Enter your authenticator code or use Study web for other factors.");
            next=verifyTotp(factor.getString("id"),code,next.getString("access_token"));
            break;
        }
        return next;
    }
    synchronized void login(String email,String pass,String code)throws Exception{
        save(verifyCredentials(email,pass,code));
    }
    synchronized void updatePassword(String owner,String current,String replacement,String code)throws Exception{
        if(!owner.equals(id())||owner.isEmpty())throw new IOException("Session changed.");
        JSONObject verified=verifyCredentials(session.getJSONObject("user").getString("email"),current,code);
        if(!owner.equals(verified.getJSONObject("user").getString("id")))throw new IOException("Account mismatch.");
        call(AUTH+"user","PUT",obj("password",replacement),verified.getString("access_token"));
        save(verified);
    }
    synchronized boolean register(String name,String email,String pass,String role)throws Exception{
        JSONObject r=auth("signup",obj("email",email,"password",pass,"data",obj("full_name",name,"role",role)));
        if(!r.has("access_token"))return false;save(r);return true;
    }
    void recover(String email)throws Exception{auth("recover?redirect_to="+enc(BuildConfig.STUDY_URL+"/reset-password"),obj("email",email));}
    synchronized void reset(String email,String code,String password)throws Exception{
        JSONObject s=auth("verify",obj("email",email,"token",code,"type","recovery"));
        call(AUTH+"user","PUT",obj("password",password),s.getString("access_token"));save(s);
    }
    String googleUrl()throws Exception{
        byte[] b=new byte[32];new SecureRandom().nextBytes(b);
        int flags=Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING;
        String v=Base64.encodeToString(b,flags);
        String challenge=Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(v.getBytes(StandardCharsets.US_ASCII)),flags);
        store.put("pkce",obj("verifier",v,"time",System.currentTimeMillis()).toString());
        return AUTH+"authorize?provider=google&redirect_to="+enc(REDIRECT)+"&code_challenge="+enc(challenge)+"&code_challenge_method=s256";
    }
    synchronized void exchange(Uri uri)throws Exception{
        if(!Rules.supports(uri.getScheme(),uri.getHost(),uri.getPath())||signedIn())throw new IOException("Invalid sign-in redirect.");
        String code=uri.getQueryParameter("code"),raw=store.get("pkce");store.remove("pkce");
        if(raw==null||code==null)throw new IOException("Sign-in was cancelled or expired.");
        JSONObject p=new JSONObject(raw);long age=System.currentTimeMillis()-p.optLong("time");
        if(age<0||age>600000)throw new IOException("Sign-in expired.");
        save(auth("token?grant_type=pkce",obj("auth_code",code,"code_verifier",p.getString("verifier"))));
    }
    synchronized void clear(){store.remove("session");store.remove("pkce");session=null;}
    synchronized void logout(){try{call(AUTH+"logout?scope=local","POST",null,token());}catch(Exception ignored){}finally{clear();}}
    JSONArray rows(String table,String query)throws Exception{return new JSONArray(call(REST+table+"?"+query,"GET",null,token()));}
    JSONObject write(String table,String filter,JSONObject fields)throws Exception{
        String url=REST+table;
        if(filter!=null)url+="?"+filter;
        JSONArray changed=new JSONArray(call(url,fields==null?"DELETE":filter==null?"POST":"PATCH",fields,token()));
        if(changed.length()!=1)throw new IOException("No matching record. Refresh and try again.");
        return changed.getJSONObject(0);
    }
    JSONObject writeOwnProfile(String expectedId,JSONObject fields)throws Exception{
        // Settings only need an acknowledgement, not all profile columns.
        return write("profiles",Rules.profileWriteFilter(expectedId,id()),fields);
    }
    JSONArray leaders()throws Exception{return new JSONArray(call(REST+"rpc/get_leaderboard","POST",obj("p_limit",30,"p_offset",0),token()));}
    JSONObject profile()throws Exception{
        String q="select=id,full_name,username,date_of_birth,gender,role,board,grade_level,early_learning_class,education_level,subscription_tier,subscription_expires_at,is_profile_complete,ai_onboarding_complete,university_program,university_semester,sponsored_institution_name,streak,bio,xp,level,total_study_time,preferred_language&id=eq."+enc(id())+"&limit=1";
        JSONArray rows=rows("profiles",q);
        if(rows.length()==0){post("ensure",obj());rows=rows("profiles",q);}
        if(rows.length()==0||!id().equals(rows.getJSONObject(0).optString("id")))throw new IOException("Complete your Study profile first.");
        return rows.getJSONObject(0);
    }
    JSONObject wallet(boolean verify)throws Exception{return new JSONObject(call(MOBILE+"wallet"+(verify?"?verify=1":""),"GET",null,token()));}
    JSONObject billingCatalog()throws Exception{
        return new JSONObject(call(MOBILE+"billing/catalog","GET",null,token()));
    }
    JSONObject billingReconcile()throws Exception{
        // Never submit client entitlement, price, credits or transaction claims.
        return new JSONObject(call(MOBILE+"billing/reconcile","POST",obj(),token()));
    }
    JSONObject action(String verb,String path,JSONObject body)throws Exception{
        return new JSONObject(call(MOBILE+"action/"+path,verb,body,token()));
    }
    JSONObject get(String path)throws Exception{return action("GET",path,null);}
    JSONObject post(String path,JSONObject body)throws Exception{return action("POST",path,body);}
    String chat(String message,JSONArray history,Consumer<String> updates)throws Exception{
        return send(MOBILE+"chat","POST",obj("message",message,"history",history).toString().getBytes(StandardCharsets.UTF_8),"application/json",token(),updates);
    }
    JSONObject avatar(byte[] image)throws Exception{
        String b="Study"+UUID.randomUUID();
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        out.write(("--"+b+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"avatar.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(image);
        out.write(("\r\n--"+b+"--\r\n").getBytes(StandardCharsets.UTF_8));
        return new JSONObject(send(MOBILE+"action/profile-avatar","POST",out.toByteArray(),"multipart/form-data; boundary="+b,token(),null));
    }
    JSONObject scan(byte[] image,String kind,String language)throws Exception{
        String b="Study"+UUID.randomUUID();
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        out.write(("--"+b+"\r\nContent-Disposition: form-data; name=\"scan_type\"\r\n\r\n"+kind+"\r\n--"+b+"\r\nContent-Disposition: form-data; name=\"language\"\r\n\r\n"+language+"\r\n--"+b+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"page.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(image);out.write(("\r\n--"+b+"--\r\n").getBytes(StandardCharsets.UTF_8));
        return new JSONObject(send(MOBILE+"action/scan","POST",out.toByteArray(),"multipart/form-data; boundary="+b,token(),null));
    }

    void document(JSONObject data,File target)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(MOBILE+"action/document").openConnection();
        c.setRequestMethod("POST");c.setUseCaches(false);c.setConnectTimeout(12000);c.setReadTimeout(125000);
        c.setInstanceFollowRedirects(false);c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
        c.setRequestProperty("Authorization","Bearer "+token());byte[] bytes=data.toString().getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(bytes.length);
        try{
            try(OutputStream o=c.getOutputStream()){o.write(bytes);}
            if(c.getResponseCode()!=200)throw new IOException(c.getResponseCode()==403?"Your current plan does not include this download.":"Document unavailable. Try again later.");
            try(BufferedInputStream in=new BufferedInputStream(c.getInputStream());FileOutputStream out=new FileOutputStream(target)){
                in.mark(8);for(byte b:"%PDF-".getBytes(StandardCharsets.US_ASCII))if(in.read()!=b)throw new IOException("This resource is not a PDF.");in.reset();
                byte[] buffer=new byte[32768];int n,total=0;
                while((n=in.read(buffer))!=-1){total+=n;if(total>160*1024*1024)throw new IOException("Document exceeds 160 MB.");out.write(buffer,0,n);}
            }
        }catch(Exception e){target.delete();throw e;}finally{c.disconnect();}
    }
}
