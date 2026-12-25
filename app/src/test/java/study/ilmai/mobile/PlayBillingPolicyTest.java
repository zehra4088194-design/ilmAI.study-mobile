package study.ilmai.mobile;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlayBillingPolicyTest {
    private static final String UUID="123e4567-e89b-12d3-a456-426614174000";
    @Test public void acceptsOnlyFixedMembershipNavigation() {
        assertTrue(PlayBillingPolicy.membershipLink("android.intent.action.VIEW",PlayBillingPolicy.MEMBERSHIP_LINK));
        assertFalse(PlayBillingPolicy.membershipLink("android.intent.action.MAIN",PlayBillingPolicy.MEMBERSHIP_LINK));
        assertFalse(PlayBillingPolicy.membershipLink("android.intent.action.VIEW",PlayBillingPolicy.MEMBERSHIP_LINK+"?token=ignored"));
        assertFalse(PlayBillingPolicy.membershipLink("android.intent.action.VIEW",PlayBillingPolicy.MEMBERSHIP_LINK+"#fragment"));
        assertFalse(PlayBillingPolicy.membershipLink("android.intent.action.VIEW","study.ilmai.mobile://auth/callback"));
    }
    @Test public void rejectsAnonymousOrSwitchedAccount() {
        assertTrue(PlayBillingPolicy.sameBuyer(UUID,UUID,UUID,UUID,UUID));
        assertFalse(PlayBillingPolicy.sameBuyer("$RCAnonymousID:abc",UUID,UUID,UUID,UUID));
        assertFalse(PlayBillingPolicy.sameBuyer(UUID,UUID,UUID,UUID,"$RCAnonymousID:abc"));
        assertFalse(PlayBillingPolicy.sameBuyer(UUID,UUID,"other",UUID,UUID));
        assertFalse(PlayBillingPolicy.validAccount("1-1-1-1-1"));
        assertFalse(PlayBillingPolicy.validAccount(null));
    }
    @Test public void requiresExactApprovedRegionalPrice() {
        assertTrue(PlayBillingPolicy.matchesPrice("USD",299,"USD",2_990_000));
        assertTrue(PlayBillingPolicy.matchesPrice("PKR",82600,"PKR",826_000_000));
        assertFalse(PlayBillingPolicy.matchesPrice("USD",299,"PKR",2_990_000));
        assertFalse(PlayBillingPolicy.matchesPrice("USD",299,"USD",2_990_001));
        assertFalse(PlayBillingPolicy.matchesPrice("USD",0,"USD",0));
        assertFalse(PlayBillingPolicy.matchesPrice("XYZ",299,"XYZ",2_990_000));
        assertFalse(PlayBillingPolicy.matchesPrice("USD",Long.MAX_VALUE,"USD",2_990_000));
    }
    @Test public void requiresExactMappedBasePlanAndPackage() {
        assertTrue(PlayBillingPolicy.exactPackage("pro_monthly","study_student_pro:monthly","pro_monthly","study_student_pro:monthly"));
        assertFalse(PlayBillingPolicy.exactPackage("pro_monthly","study_student_pro:monthly","pro_monthly","study_student_pro:annual"));
        assertFalse(PlayBillingPolicy.exactPackage("pro_monthly","study_student_pro:monthly","parent_pro_monthly","study_parent_pro:monthly"));
        assertFalse(PlayBillingPolicy.exactPackage("pro_monthly","study_student_pro","pro_monthly","study_student_pro"));
    }
}
