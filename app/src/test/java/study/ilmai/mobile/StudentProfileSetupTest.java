package study.ilmai.mobile;

import org.junit.Test;
import static org.junit.Assert.*;

public class StudentProfileSetupTest {
    @Test public void studentsNeedExplicitServerCompletion(){
        assertFalse(StudentProfileSetup.hasAccess("student","required"));
        assertFalse(StudentProfileSetup.hasAccess("student","unavailable"));
        assertFalse(StudentProfileSetup.hasAccess("student","missing"));
        assertFalse(StudentProfileSetup.hasAccess("student",""));
        assertTrue(StudentProfileSetup.hasAccess("student","complete"));
        assertTrue(StudentProfileSetup.hasAccess("parent",""));
        assertTrue(StudentProfileSetup.hasAccess("teacher","required"));
        assertFalse(StudentProfileSetup.hasAccess("unknown","complete"));
        assertFalse(StudentProfileSetup.hasAccess("","complete"));
    }
    @Test public void noInventedClassOrGender(){
        assertTrue(StudentProfileSetup.choices(false).stream().anyMatch(c->c.mode.equals("early")&&c.value.equals("GRADE_1")));
        assertTrue(StudentProfileSetup.choices(false).stream().anyMatch(c->c.mode.equals("grade")&&c.value.equals("GRADE_9")));
        assertTrue(StudentProfileSetup.choices(false).stream().anyMatch(c->c.value.equals("A_LEVEL")));
        assertTrue(StudentProfileSetup.choices(false).stream().anyMatch(c->c.mode.equals("university")));
        assertFalse(StudentProfileSetup.choices(false).stream().anyMatch(c->c.value.equals("NOT_ENROLLED")));
        assertTrue(StudentProfileSetup.choices(true).stream().anyMatch(c->c.value.equals("NOT_ENROLLED")));
        assertTrue(StudentProfileSetup.validGender("girl"));
        assertTrue(StudentProfileSetup.validGender("boy"));
        assertFalse(StudentProfileSetup.validGender(""));
    }
}
