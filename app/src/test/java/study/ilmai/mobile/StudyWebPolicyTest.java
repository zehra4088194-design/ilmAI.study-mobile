package study.ilmai.mobile;

import org.junit.Test;
import static org.junit.Assert.*;

public class StudyWebPolicyTest {
    @Test public void developerBuildUsesLiveStudy() {
        assertEquals("https://ilmai.study/?source=android", StudyWebPolicy.startUrl("https://ilmai.study", true));
    }

    @Test public void releaseNeverUsesCheckoutEnabledPrimaryHost() {
        assertEquals("", StudyWebPolicy.startUrl("https://ilmai.study", false));
        assertEquals("", StudyWebPolicy.startUrl("", false));
        assertEquals("https://app.ilmai.study/?source=android", StudyWebPolicy.startUrl("https://app.ilmai.study", false));
        assertEquals("https://play.ilmai.study/?source=android", StudyWebPolicy.startUrl("https://play.ilmai.study", false));
    }

    @Test public void shortcutsUseOnlyAllowedRoutes() {
        assertEquals("https://ilmai.study/ai-tutor?source=android", StudyWebPolicy.url("https://ilmai.study",true,"tutor"));
        assertEquals("https://ilmai.study/library?source=android", StudyWebPolicy.url("https://ilmai.study",true,"library"));
        assertEquals("https://app.ilmai.study/scan?source=android", StudyWebPolicy.url("https://app.ilmai.study",false,"scan"));
        assertEquals("https://ilmai.study/?source=android", StudyWebPolicy.url("https://ilmai.study",true,"https://evil.example"));
    }

    @Test public void arbitraryUrlsCannotBecomeLaunchTargets() {
        for (String origin : new String[]{null,"http://app.ilmai.study", "https://app.ilmai.study.evil.example",
            "https://app.ilmai.study/checkout","https://evil.example","https://app.ilmai.study@evil.example"})
            assertEquals("", StudyWebPolicy.startUrl(origin, true));
    }
}
