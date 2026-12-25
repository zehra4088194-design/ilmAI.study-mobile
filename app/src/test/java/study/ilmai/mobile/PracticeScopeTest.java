package study.ilmai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;

public class PracticeScopeTest {
    @Test public void defaultsFullOnlyWhenServerAllowsIt(){
        assertEquals("full",PracticeScope.select(null,true,true));
        assertEquals("full",PracticeScope.select(null,true,false));
        assertEquals("smart",PracticeScope.select(null,false,true));
        assertEquals("",PracticeScope.select(null,false,false));
        assertEquals("smart",PracticeScope.select("smart",true,true));
        assertEquals("smart",PracticeScope.select("full",false,true));
    }
    @Test public void preservesOldSmartAttemptsAndDistinctPaperKeys(){
        assertEquals("smart",PracticeScope.saved(null));
        assertEquals("full",PracticeScope.saved("full"));
        assertEquals("fullChapterIds",PracticeScope.chaptersField("full"));
        assertEquals("fullBookId",PracticeScope.bookField("full"));
        assertEquals("syllabusChapterIds",PracticeScope.chaptersField("smart"));
        assertEquals("syllabusBookId",PracticeScope.bookField("smart"));
        assertEquals("syllabus?scope=full&teacher=1&chaptersOnly=1",PracticeScope.catalog("full",true,null));
        assertEquals("syllabus?scope=smart&chaptersOnly=1",PracticeScope.catalog("smart",false,null));
    }
}
