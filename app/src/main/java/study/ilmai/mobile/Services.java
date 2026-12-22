package study.ilmai.mobile;

import android.os.Bundle;
import android.view.View;
import android.widget.*;
import com.google.android.gms.ads.*;
import com.google.android.gms.ads.rewarded.*;
import com.google.ads.mediation.admob.AdMobAdapter;
import com.google.android.ump.*;
import com.revenuecat.purchases.*;
import com.revenuecat.purchases.interfaces.*;
import com.revenuecat.purchases.models.StoreTransaction;
import org.json.JSONObject;
import java.util.function.Consumer;
import static study.ilmai.mobile.StudyApi.*;

final class Services {
    private final MainActivity a;
    private AdView banner;
    private LinearLayout slot;
    private boolean consentReady;
    private int stamp;
    private String identified="";
    private static boolean configured=false;
    private static boolean purchaseBusy=false;
    private static final String SAMPLE="ca-app-pub-3940256099942544/";
    Services(MainActivity a){this.a=a;}
    void identify(){
        if(!BuildConfig.DEBUG||!BuildConfig.TEST_STORE||!BuildConfig.RC_TEST_KEY.startsWith("test_")||a.owner.isEmpty())return;
        String uid=a.owner;
        if(!configured){
            Purchases.configure(new PurchasesConfiguration.Builder(a.getApplicationContext(),BuildConfig.RC_TEST_KEY).appUserID(uid).build());
            configured=true;identified=uid;
        }else if(!purchaseBusy){
            Purchases.getSharedInstance().logIn(uid,new LogInCallback(){
                public void onReceived(CustomerInfo info,boolean created){if(uid.equals(a.owner))identified=uid;}
                public void onError(PurchasesError error){identified="";}
            });
        }
    }
    boolean validBuyer(String uid){
        return configured&&BuildConfig.DEBUG&&BuildConfig.TEST_STORE&&!uid.isEmpty()&&uid.equals(a.owner)&&
            uid.equals(a.api.id())&&uid.equals(identified)&&uid.equals(Purchases.getSharedInstance().getAppUserID());
    }
    void billing(){
        String uid=a.owner;
        a.page("Membership","Your current plan is managed by Study");
        a.card(str(a.profile,"subscription_tier","Check plan"),str(a.profile,"subscription_expires_at","Shared with Online"),null);
        a.note("Plans purchased on the website appear here after payment confirmation.");
        a.link("Refresh membership",()->a.task(a.api::profile,updated->{
            if(!a.owner.equals(updated.optString("id")))return;
            a.profile=updated;
            billing();
        }));
        a.link("Contact support",()->a.external("/contact"));
        if(!validBuyer(uid)){
            a.note("Purchases are off in this build. Existing entitlements continue to come from your Study account.");return;
        }
        a.section("Test Store");a.note("These are simulated transactions. They do not grant paid access or wallet credits.");
        a.link("Restore test purchases",()->{
            if(!validBuyer(uid)||purchaseBusy)return;
            purchaseBusy=true;
            Purchases.getSharedInstance().restorePurchases(new ReceiveCustomerInfoCallback(){
                public void onReceived(CustomerInfo c){finish(uid,true);}
                public void onError(PurchasesError e){finish(uid,false);}
            });
        });
        int tag=a.epoch;
        Purchases.getSharedInstance().getOfferings(new ReceiveOfferingsCallback(){
            public void onError(PurchasesError error){if(a.valid(tag))a.note("Test catalog unavailable.");}
            public void onReceived(Offerings offers){
                if(!a.valid(tag)||!validBuyer(uid))return;
                Offering o=offers.getAll().get("default");if(o==null){a.note("Test products unavailable.");return;}
                for(com.revenuecat.purchases.Package p:o.getAvailablePackages()){
                    if(!p.getIdentifier().matches("(pro|elite)_(monthly|annual)"))continue;
                    String label=p.getIdentifier().replace('_',' ')+"    "+p.getProduct().getPrice().getFormatted();
                    a.btn(label,()->a.confirm("Simulate purchase?",label,"Test",()->{
                        if(!validBuyer(uid)||purchaseBusy)return;
                        purchaseBusy=true;
                        Purchases.getSharedInstance().purchase(new PurchaseParams.Builder(a,p).build(),new PurchaseCallback(){
                            public void onCompleted(StoreTransaction t,CustomerInfo info){finish(uid,true);}
                            public void onError(PurchasesError error,boolean cancelled){finish(uid,false);}
                        });
                    }));
                }
            }
        });
    }
    void finish(String uid,boolean ok){
        purchaseBusy=false;
        if(!a.isDestroyed()&&validBuyer(uid))a.toast(ok?"Test transaction completed. No credits granted.":"Test transaction cancelled or unavailable.");
    }
    void close(){identified="";consentReady=false;detach();}
    void pause(){stamp++;removeBanner();}
    void removeBanner(){if(banner!=null){banner.destroy();banner=null;}if(slot!=null)slot.removeAllViews();}
    void detach(){pause();slot=null;}
    void resume(){if(slot!=null&&BuildConfig.TEST_ADS&&BuildConfig.DEBUG)refreshBanner();}
    boolean allowed(JSONObject verification){
        return a.active&&a.owner.equals(a.api.id())&&Rules.fresh(a.owner,verification.optString("id"),verification.optString("tier"),
            Boolean.TRUE.equals(verification.opt("adEligible")),verification.optLong("adVerifiedAt"),System.currentTimeMillis());
    }
    void privacy(){
        ConsentInformation info=UserMessagingPlatform.getConsentInformation(a);
        if(info.getPrivacyOptionsRequirementStatus()==ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED){
            UserMessagingPlatform.showPrivacyOptionsForm(a,error->{consentReady=false;removeBanner();if(error!=null)a.toast("Privacy form unavailable.");});
        }else a.toast("No ad privacy form is required for this session.");
    }
    void prepare(Runnable done){
        if(!BuildConfig.DEBUG||!BuildConfig.TEST_ADS||!a.active)return;
        if(consentReady&&UserMessagingPlatform.getConsentInformation(a).canRequestAds()){done.run();return;}
        MobileAds.setRequestConfiguration(MobileAds.getRequestConfiguration().toBuilder()
            .setTagForChildDirectedTreatment(RequestConfiguration.TAG_FOR_CHILD_DIRECTED_TREATMENT_TRUE)
            .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_G).build());
        ConsentInformation info=UserMessagingPlatform.getConsentInformation(a);
        ConsentRequestParameters params=new ConsentRequestParameters.Builder().setTagForUnderAgeOfConsent(true).build();
        int tag=a.epoch;
        info.requestConsentInfoUpdate(a,params,()->{
            if(!a.valid(tag)||!a.active)return;
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(a,error->{
                if(error!=null||!info.canRequestAds()||!a.valid(tag)||!a.active)return;
                MobileAds.initialize(a,status->a.ui.post(()->{if(a.valid(tag)&&a.active&&info.canRequestAds()){consentReady=true;done.run();}}));
            });
        },error->{consentReady=false;removeBanner();});
    }
    AdRequest request(){
        Bundle b=new Bundle();b.putString("npa","1");
        return new AdRequest.Builder().addNetworkExtrasBundle(AdMobAdapter.class,b).build();
    }
    void banner(){
        if(!BuildConfig.DEBUG||!BuildConfig.TEST_ADS)return;
        slot=a.col();a.put(slot);resume();
    }
    void refreshBanner(){
        if(slot==null||!a.active)return;
        int token=++stamp;
        a.work.execute(()->{
            try{
                JSONObject state=a.api.wallet(true);
                a.ui.post(()->{
                    if(stamp!=token||slot==null)return;
                    if(!allowed(state)){removeBanner();return;}
                    long until=state.optLong("adVerifiedAt")+10000-System.currentTimeMillis();
                    int page=a.epoch;
                    a.ui.postDelayed(()->{if(a.valid(page)&&stamp==token)removeBanner();},Math.max(0,until));
                    if(banner==null)prepare(()->{
                        if(stamp!=token||slot==null||!allowed(state))return;
                        banner=new AdView(a);banner.setAdUnitId(SAMPLE+"6300978111");banner.setAdSize(AdSize.BANNER);
                        slot.addView(a.text("Advertisement",12,a.muted,false));slot.addView(banner);banner.loadAd(request());
                    });
                    a.ui.postDelayed(()->{if(a.valid(page)&&stamp==token&&a.active){removeBanner();refreshBanner();}},Math.max(1000,until));
                });
            }catch(Exception e){a.ui.post(()->{if(stamp==token)removeBanner();});}
        });
    }
    void paper(JSONObject data,MainActivity.Result<JSONObject> done){
        a.task(()->a.api.wallet(true),check->{
            if(!a.owner.equals(check.optString("id"))||!check.optBoolean("teacher")){a.toast("An authorized teacher account is required.");return;}
            String tier=check.optString("tier");
            if("PRO".equals(tier)||"ELITE".equals(tier)){submit(data,done);return;}
            if(!BuildConfig.DEBUG||!BuildConfig.TEST_ADS||!allowed(check)){
                a.note("Free generation requires two verified rewards. Rewarded ads are currently unavailable. You can reopen approved saved papers.");return;
            }
            a.confirm("Two rewarded ads","Choose to watch both ads for one paper. Closing either early cancels generation.","Continue",()->reward(data,done,1));
        });
    }
    void reward(JSONObject data,MainActivity.Result<JSONObject> done,int step){
        int tag=a.epoch;String owner=a.owner;
        a.task(()->a.api.wallet(true),check->{
            if(!allowed(check)||!check.optBoolean("teacher")){a.toast("Unable to confirm eligibility.");return;}
            prepare(()->{
                if(!a.valid(tag)||!allowed(check))return;
                RewardedAd.load(a,SAMPLE+"5224354917",request(),new RewardedAdLoadCallback(){
                    public void onAdFailedToLoad(LoadAdError e){if(a.valid(tag))a.toast("No test ad available.");}
                    public void onAdLoaded(RewardedAd ad){
                        if(!a.valid(tag)||!allowed(check))return;
                        ad.setServerSideVerificationOptions(new ServerSideVerificationOptions.Builder().setUserId(owner).setCustomData("study-paper").build());
                        boolean[] earned={false};
                        ad.setFullScreenContentCallback(new FullScreenContentCallback(){
                            public void onAdDismissedFullScreenContent(){
                                if(!a.valid(tag)||!owner.equals(a.owner)||!earned[0])return;
                                if(step==1)a.confirm("One ad completed","Watch the second ad to finish.","Continue",()->reward(data,done,2));
                                else a.confirm("Verification","The server must receive both verified rewards. No local credits are granted.","Check and generate",()->submit(data,done));
                            }
                            public void onAdFailedToShowFullScreenContent(AdError e){if(a.valid(tag))a.toast("Ad could not open.");}
                        });
                        ad.show(a,item->earned[0]=true);
                    }
                });
            });
        });
    }
    void submit(JSONObject data,MainActivity.Result<JSONObject> done){
        a.task(()->a.api.post("generate",data).getJSONObject("data"),done);
    }
}
