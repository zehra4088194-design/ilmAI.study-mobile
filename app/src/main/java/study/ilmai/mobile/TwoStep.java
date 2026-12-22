package study.ilmai.mobile;

import android.graphics.Bitmap;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.common.BitMatrix;
import org.json.JSONObject;
import static study.ilmai.mobile.StudyApi.*;

final class TwoStep {
    private final MainActivity a;
    TwoStep(MainActivity host){a=host;}
    void home(){
        a.page("Two-step verification","Authenticator apps");
        a.task(a.api::factors,items->{
            boolean enabled=false;
            for(int i=0;i<items.length();i++){
                JSONObject factor=row(items,i);
                if(!"totp".equals(factor.optString("factor_type")))continue;
                String id=factor.getString("id");
                boolean active="verified".equals(factor.optString("status"));
                enabled|=active;
                a.card(str(factor,"friendly_name","Authenticator"),active?"Active":"Setup incomplete",null);
                if(active)a.link("Remove authenticator",()->a.push(()->verify(id,null)));
                else a.link("Discard incomplete setup",()->a.confirm("Discard setup?","This QR code will stop working.","Discard",()->
                    a.task(()->{a.api.deleteFactor(id);return true;},ok->home())));
            }
            if(!enabled)a.note("Add an authenticator to require a six-digit code at password sign-in.");
            a.btn("Set up authenticator",()->a.task(a.api::enrollTotp,factor->{
                String id=factor.getString("id");
                JSONObject totp=factor.getJSONObject("totp");
                a.push(()->verify(id,totp));
            }));
        });
    }
    private void verify(String id,JSONObject totp){
        boolean remove=totp==null;
        a.page(remove?"Remove authenticator":"Scan QR code","Enter the six-digit code from your authenticator app.");
        int flag=WindowManager.LayoutParams.FLAG_SECURE;
        boolean wasSecure=(a.getWindow().getAttributes().flags&flag)!=0;
        a.getWindow().addFlags(flag);
        a.release=()->{if(!wasSecure)a.getWindow().clearFlags(flag);};
        if(!remove){
            try{
                BitMatrix qr=new QRCodeWriter().encode(totp.getString("uri"),BarcodeFormat.QR_CODE,512,512);
                int[] pixels=new int[512*512];
                for(int y=0;y<512;y++)for(int x=0;x<512;x++)pixels[y*512+x]=qr.get(x,y)?0xff000000:0xffffffff;
                ImageView image=new ImageView(a);
                image.setImageBitmap(Bitmap.createBitmap(pixels,512,512,Bitmap.Config.ARGB_8888));
                image.setContentDescription("Authenticator setup QR code");
                a.body.addView(image,-1,a.dp(220));
            }catch(Exception e){a.note("Use manual setup below.");}
            a.note("Manual key · keep private");
            a.put(a.text(totp.optString("secret"),15,a.ink,true));
        }
        EditText code=a.field("Authenticator code","",1);
        code.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        a.btn(remove?"Verify and remove":"Verify and enable",()->{
            String otp=MainActivity.val(code);
            if(!otp.matches("[0-9]{6}")){a.toast("Enter six digits.");return;}
            code.setText("");
            a.task(()->{a.api.confirmTotp(id,otp,remove);return true;},ok->{a.toast(remove?"Authenticator removed":"Authenticator enabled");a.back();});
        });
    }
}
