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
import org.json.JSONArray;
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
    private static boolean identityBusy=false;
    private static final String SAMPLE="ca-app-pub-3940256099942544/";
    Services(MainActivity a){this.a=a;}
    static boolean transactionInProgress(){return purchaseBusy||identityBusy;}
    private boolean sandbox(){return BuildConfig.DEBUG&&BuildConfig.TEST_STORE&&BuildConfig.RC_TEST_KEY.startsWith("test_");}
    private boolean production(){return !BuildConfig.DEBUG&&BuildConfig.REVENUECAT_PUBLIC_KEY.startsWith("goog_");}
    private boolean account(String uid){return PlayBillingPolicy.validAccount(uid)&&uid.equals(a.owner)&&uid.equals(a.api.id());}
    void identify(){
        // Only the isolated debug Test Store initializes here. Real Play waits for
        // the authenticated server gate, and never configures an anonymous ID.
        if(sandbox()&&account(a.owner))prepareIdentity(a.owner,true,a.epoch,()->{});
    }
    private void prepareIdentity(String uid,boolean test,int tag,Runnable ready){
        if(!account(uid)||!a.valid(tag)||transactionInProgress()||(test?!sandbox():!production()))return;
        String key=test?BuildConfig.RC_TEST_KEY:BuildConfig.REVENUECAT_PUBLIC_KEY;
        try{
            if(!configured){
                Purchases.configure(new PurchasesConfiguration.Builder(a.getApplicationContext(),key).appUserID(uid).build());
                configured=true;
            }
            if(uid.equals(Purchases.getSharedInstance().getAppUserID())){
                identified=uid;if(validBuyer(uid,test)&&a.valid(tag))ready.run();return;
            }
            identified="";identityBusy=true;
            Purchases.getSharedInstance().logIn(uid,new LogInCallback(){
                public void onReceived(CustomerInfo info,boolean created){
                    identityBusy=false;
                    if(account(uid)&&uid.equals(Purchases.getSharedInstance().getAppUserID())){
                        identified=uid;if(a.valid(tag)&&validBuyer(uid,test))ready.run();
                    }
                }
                public void onError(PurchasesError error){
                    identityBusy=false;identified="";
                    if(a.valid(tag))a.note("Unable to identify your Study account with the store.");
                }
            });
        }catch(RuntimeException e){identified="";identityBusy=false;if(a.valid(tag))a.note("Store unavailable.");}
    }
    boolean validBuyer(String uid,boolean test){
        return configured&&(test?sandbox():production())&&PlayBillingPolicy.sameBuyer(uid,a.owner,a.api.id(),identified,
            Purchases.getSharedInstance().getAppUserID());
    }
    void billing(){
        String uid=a.owner;
        a.page("Membership","Your current plan is managed by Study");
        a.card(str(a.profile,"subscription_tier","Check plan"),str(a.profile,"subscription_expires_at","Shared with Online"),null);
        a.note("Signed in to Study as "+str(a.profile,"full_name","your current account")+". Confirm this is the account to receive your membership.");
        a.link("Refresh membership",()->refreshMembership(uid,false));
        a.link("Contact support",()->a.external("/contact"));
        if(!account(uid)){a.note("Sign in to your Study account before opening the store.");return;}
        if(sandbox()){testBilling(uid);return;}
        if(!production()){a.note("Purchases are off in this build. Existing entitlements continue to come from your Study account.");return;}
        a.link("Manage or cancel Google Play subscription",()->a.external("https://play.google.com/store/account/subscriptions?package=study.ilmai.mobile"));
        int tag=a.epoch;
        a.task(a.api::billingCatalog,catalog->{
            if(!account(uid)||!a.valid(tag))return;
            if(!catalogAvailable(catalog)){
                a.note("Google Play purchases are not available yet. Existing membership remains active according to Study.");
                return;
            }
            prepareIdentity(uid,false,tag,()->showPlayCatalog(uid,tag,catalog));
        },e->{if(a.valid(tag))a.note("Google Play billing is temporarily unavailable. Your existing account is unchanged.");});
    }
    private boolean catalogAvailable(JSONObject catalog){
        return Boolean.TRUE.equals(catalog.opt("available"))&&PlayBillingPolicy.OFFERING.equals(catalog.optString("offeringId"))&&catalog.optJSONArray("plans")!=null;
    }
    private JSONObject uniquePlan(JSONArray plans,String planId){
        if(plans==null||planId.isEmpty())return null;
        JSONObject result=null;
        for(int i=0;i<plans.length();i++){
            JSONObject p=plans.optJSONObject(i);
            if(p!=null&&planId.equals(p.optString("id"))){
                if(result!=null)return null;
                result=p;
            }
        }
        return result;
    }
    private boolean uniqueMapping(JSONArray plans,JSONObject plan){
        if(plan==null||plan.optString("id").isEmpty()||plan.optString("packageIdentifier").isEmpty()||plan.optString("productIdentifier").isEmpty()||
            !("monthly".equals(plan.optString("cycle"))||"annual".equals(plan.optString("cycle")))||
            !("PRO".equalsIgnoreCase(plan.optString("tier"))||"ELITE".equalsIgnoreCase(plan.optString("tier"))))return false;
        int matches=0;
        for(int i=0;i<plans.length();i++){
            JSONObject p=plans.optJSONObject(i);
            if(p!=null&&(plan.optString("id").equals(p.optString("id"))||plan.optString("packageIdentifier").equals(p.optString("packageIdentifier"))||
                plan.optString("productIdentifier").equals(p.optString("productIdentifier"))))matches++;
        }
        return matches==1;
    }
    private boolean priceAllowed(JSONObject plan,com.revenuecat.purchases.Package p){
        try{
            String code=p.getProduct().getPrice().getCurrencyCode();
            long micros=p.getProduct().getPrice().getAmountMicros();

            JSONArray approved=plan.optJSONArray("prices");
            if(approved!=null){
                for(int i=0;i<approved.length();i++){
                    JSONObject row=approved.optJSONObject(i);
                    if(row!=null&&PlayBillingPolicy.matchesPrice(row.optString("currency"),row.optLong("priceMinor",-1),code,micros))return true;
                }
            }else if(PlayBillingPolicy.matchesPrice(plan.optString("currency"),plan.optLong("priceMinor",-1),code,micros))return true;
            return false;
        }catch(RuntimeException invalid){return false;}
    }
    private boolean mapped(JSONObject plan,com.revenuecat.purchases.Package p){
        String productId=plan.optString("productIdentifier");
        com.revenuecat.purchases.models.SubscriptionOption option=p.getProduct().getDefaultOption();
        return PlayBillingPolicy.exactPackage(plan.optString("packageIdentifier"),productId,
            p.getIdentifier(),p.getProduct().getId())&&option!=null&&option.isBasePlan()&&!option.isPrepaid()&&
            option.getInstallmentsInfo()==null&&option.getId().equals(productId.substring(productId.indexOf(':')+1))&&priceAllowed(plan,p);
    }
    private void showPlayCatalog(String uid,int tag,JSONObject catalog){
        if(!a.valid(tag)||!validBuyer(uid,false)||!catalogAvailable(catalog))return;
        a.section("Google Play membership");
        a.note("Payments renew through Google Play until cancelled. Study grants membership and credits only after server verification.");
        a.link("Restore Google Play purchases",()->a.confirm("Restore purchase?","Restore purchases from the Google Play account to this same verified Study account. Do not restore another person's purchase.","Restore",()->restorePlay(uid,tag)));
        JSONArray plans=catalog.optJSONArray("plans");
        if(plans.length()==0){a.note(str(catalog,"reason","There are no new purchases available for this account."));return;}
        Purchases.getSharedInstance().getOfferings(new ReceiveOfferingsCallback(){
            public void onError(PurchasesError error){if(a.valid(tag))a.note("Google Play catalog unavailable.");}
            public void onReceived(Offerings offers){
                if(!a.valid(tag)||!validBuyer(uid,false))return;
                Offering offering=offers.getAll().get(PlayBillingPolicy.OFFERING);
                if(offering==null){a.note("No verified Google Play packages are available.");return;}
                int shown=0;
                for(int i=0;i<plans.length();i++){
                    JSONObject plan=plans.optJSONObject(i);
                    if(!uniqueMapping(plans,plan))continue;
                    com.revenuecat.purchases.Package match=null;
                    for(com.revenuecat.purchases.Package candidate:offering.getAvailablePackages()){
                        if(mapped(plan,candidate)){if(match!=null){match=null;break;}match=candidate;}
                    }
                    if(match==null)continue;
                    final com.revenuecat.purchases.Package pack=match;
                    final String label=str(plan,"displayName","Study membership")+" · "+plan.optString("cycle")+" · "+pack.getProduct().getPrice().getFormatted();
                    final long displayedMicros=pack.getProduct().getPrice().getAmountMicros();
                    final String displayedCurrency=pack.getProduct().getPrice().getCurrencyCode();
                    a.card(label,plan.optLong("credits",0)+" account credits per period. Auto-renewing Google Play subscription.",
                        ()->a.confirm("Continue to Google Play?",label+"\nCheck the account and total in the Play purchase sheet. You can cancel before buying.","Continue",
                            ()->verifyAndPurchase(uid,tag,plan,displayedMicros,displayedCurrency)));
                    shown++;
                }
                if(shown==0)a.note("No prices and products match the verified Study catalog. No purchase was started.");
            }
        });
    }
    private void verifyAndPurchase(String uid,int tag,JSONObject selected,long displayedMicros,String displayedCurrency){
        if(!a.active||!a.valid(tag)||!validBuyer(uid,false)||transactionInProgress())return;
        a.task(a.api::billingCatalog,catalog->{
            if(!catalogAvailable(catalog)||!a.valid(tag)||!a.active||!validBuyer(uid,false)||transactionInProgress()){a.note("Purchase is no longer available.");return;}
            JSONArray plans=catalog.optJSONArray("plans");
            JSONObject plan=uniquePlan(plans,selected.optString("id"));
            if(!uniqueMapping(plans,plan)||!selected.optString("packageIdentifier").equals(plan.optString("packageIdentifier"))||
                !selected.optString("productIdentifier").equals(plan.optString("productIdentifier"))||selected.optLong("credits")!=plan.optLong("credits")){
                a.note("The plan changed. Refresh before buying.");return;
            }
            Purchases.getSharedInstance().getOfferings(new ReceiveOfferingsCallback(){
                public void onError(PurchasesError error){if(a.valid(tag))a.note("Google Play catalog unavailable.");}
                public void onReceived(Offerings offers){
                    if(!a.active||!a.valid(tag)||!validBuyer(uid,false)||transactionInProgress())return;
                    Offering o=offers.getAll().get(PlayBillingPolicy.OFFERING);
                    com.revenuecat.purchases.Package match=null;
                    if(o!=null)for(com.revenuecat.purchases.Package candidate:o.getAvailablePackages()){
                        if(mapped(plan,candidate)&&displayedMicros==candidate.getProduct().getPrice().getAmountMicros()&&
                            displayedCurrency.equals(candidate.getProduct().getPrice().getCurrencyCode())){if(match!=null){match=null;break;}match=candidate;}
                    }
                    if(match==null){a.note("The Play price or product changed. Refresh before buying.");return;}
                    purchaseBusy=true;
                    try{
                        Purchases.getSharedInstance().purchase(new PurchaseParams.Builder(a,match).build(),new PurchaseCallback(){
                            public void onCompleted(StoreTransaction t,CustomerInfo info){finishPlay(uid,tag,true);}
                            public void onError(PurchasesError error,boolean cancelled){finishPlay(uid,tag,false);}
                        });
                    }catch(RuntimeException e){finishPlay(uid,tag,false);}
                }
            });
        },e->{if(a.valid(tag))a.note("Unable to recheck the verified catalog. No purchase started.");});
    }
    private void restorePlay(String uid,int tag){
        if(!a.active||!a.valid(tag)||!validBuyer(uid,false)||transactionInProgress())return;
        a.task(a.api::billingCatalog,catalog->{
            if(!catalogAvailable(catalog)||!a.active||!a.valid(tag)||!validBuyer(uid,false)||transactionInProgress())return;
            purchaseBusy=true;
            try{
                Purchases.getSharedInstance().restorePurchases(new ReceiveCustomerInfoCallback(){
                    public void onReceived(CustomerInfo info){finishPlay(uid,tag,true);}
                    public void onError(PurchasesError e){finishPlay(uid,tag,false);}
                });
            }catch(RuntimeException e){finishPlay(uid,tag,false);}
        },e->{if(a.valid(tag))a.note("Unable to verify your account before restoring.");});
    }
    private void finishPlay(String uid,int tag,boolean ok){
        purchaseBusy=false;
        if(a.isDestroyed()||!account(uid)||!a.valid(tag))return;
        if(!ok){a.toast("Google Play cancelled the request or it could not finish.");return;}
        a.note("Google Play returned. Waiting for Study to verify the membership and credits.");
        refreshMembership(uid,true);
    }
    private void refreshMembership(String uid,boolean afterStore){
        if(!account(uid)||transactionInProgress())return;
        a.task(()->{
            JSONObject status=obj("pending",false);
            if(production())try{status=a.api.billingReconcile();}catch(Exception unavailable){status=obj("pending",true);}
            JSONObject profile=a.api.profile();
            return obj("status",status,"profile",profile);
        },result->{
            if(!account(uid))return;
            JSONObject profile=result.getJSONObject("profile");
            if(!uid.equals(profile.optString("id")))return;
            a.profile=profile; // Authoritative server state only; no client token/credit grants.
            boolean pending=result.getJSONObject("status").optBoolean("pending",false);
            billing();
            if(pending)a.note("Verification is pending. Refresh membership again after Play finishes processing.");
            else if(afterStore)a.note("Study membership refreshed from the server.");
        },e->{a.note("Unable to refresh from Study. No local membership or credits were granted; refresh again later.");});
    }
    private void testBilling(String uid){
        int tag=a.epoch;
        prepareIdentity(uid,true,tag,()->{
            if(!validBuyer(uid,true)||!a.valid(tag))return;
            a.section("Test Store");a.note("These are simulated transactions. They do not grant paid access or wallet credits.");
            a.link("Restore test purchases",()->{
                if(!validBuyer(uid,true)||transactionInProgress())return;
                purchaseBusy=true;
                Purchases.getSharedInstance().restorePurchases(new ReceiveCustomerInfoCallback(){
                    public void onReceived(CustomerInfo c){finishTest(uid,true);}
                    public void onError(PurchasesError e){finishTest(uid,false);}
                });
            });
            Purchases.getSharedInstance().getOfferings(new ReceiveOfferingsCallback(){
                public void onError(PurchasesError error){if(a.valid(tag))a.note("Test catalog unavailable.");}
                public void onReceived(Offerings offers){
                    if(!a.valid(tag)||!validBuyer(uid,true))return;
                    Offering o=offers.getAll().get("default");if(o==null){a.note("Test products unavailable.");return;}
                    for(com.revenuecat.purchases.Package p:o.getAvailablePackages()){
                        if(!p.getIdentifier().matches("(pro|elite)_(monthly|annual)"))continue;
                        String label=p.getIdentifier().replace('_',' ')+"    "+p.getProduct().getPrice().getFormatted();
                        a.btn(label,()->a.confirm("Simulate purchase?",label,"Test",()->{
                            if(!validBuyer(uid,true)||transactionInProgress())return;
                            purchaseBusy=true;
                            Purchases.getSharedInstance().purchase(new PurchaseParams.Builder(a,p).build(),new PurchaseCallback(){
                                public void onCompleted(StoreTransaction t,CustomerInfo info){finishTest(uid,true);}
                                public void onError(PurchasesError error,boolean cancelled){finishTest(uid,false);}
                            });
                        }));
                    }
                }
            });
        });
    }
    void finishTest(String uid,boolean ok){
        purchaseBusy=false;
        if(!a.isDestroyed()&&validBuyer(uid,true))a.toast(ok?"Test transaction completed. No credits granted.":"Test transaction cancelled or unavailable.");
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
