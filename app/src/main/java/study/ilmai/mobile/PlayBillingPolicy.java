package study.ilmai.mobile;

import java.util.UUID;

/** Pure validation for the fixed web-to-native navigation and verified Play catalog. */
final class PlayBillingPolicy {
    static final String OFFERING = "study_play";
    static final String MEMBERSHIP_LINK = "study.ilmai.mobile://billing/membership";
    private PlayBillingPolicy() {}
    static boolean membershipLink(String action,String uri) {
        return "android.intent.action.VIEW".equals(action) && MEMBERSHIP_LINK.equals(uri);
    }
    static boolean validAccount(String account) {
        if(account==null)return false;
        try{return UUID.fromString(account).toString().equals(account);}
        catch(IllegalArgumentException invalid){return false;}
    }
    static boolean sameBuyer(String expected,String owner,String signedIn,String identified,String sdkUser) {
        return validAccount(expected) && expected.equals(owner) && expected.equals(signedIn) &&
            expected.equals(identified) && expected.equals(sdkUser);
    }
    static boolean matchesPrice(String approvedCurrency,long minor,String actualCurrency,long micros) {
        if(approvedCurrency==null||!approvedCurrency.equals(actualCurrency)||minor<=0||micros<=0)return false;
        try{
            int digits=java.util.Currency.getInstance(actualCurrency).getDefaultFractionDigits();
            if(digits<0||digits>6)return false;
            long multiplier=1;
            for(int i=digits;i<6;i++)multiplier*=10;
            return Math.multiplyExact(minor,multiplier)==micros;
        }catch(RuntimeException invalid){return false;}
    }
    static boolean exactPackage(String expectedPackage,String expectedProduct,String actualPackage,String actualProduct) {
        return expectedPackage!=null && !expectedPackage.isEmpty() && expectedProduct!=null &&
            expectedProduct.indexOf(':')>0 && expectedProduct.indexOf(':')<expectedProduct.length()-1 &&
            expectedPackage.equals(actualPackage) && expectedProduct.equals(actualProduct);
    }
}
