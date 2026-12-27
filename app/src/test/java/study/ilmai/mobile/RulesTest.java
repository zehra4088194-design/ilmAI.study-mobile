package study.ilmai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
public class RulesTest {
    static final String ID="12345678-aaaa-4444-8bcd-aabbccddeeff";
    @Test public void freeOnly(){
        assertTrue(Rules.fresh(ID,ID,"FREE",true,1000,10999));
        for(String tier:new String[]{"PRO","ELITE","free",null,"", "unknown"})assertFalse(Rules.fresh(ID,ID,tier,true,1000,1001));
        assertFalse(Rules.fresh(ID,ID,"FREE",false,1000,1001));
    }
    @Test public void noStaleIdentity(){
        assertFalse(Rules.fresh(ID,ID,"FREE",true,1,10001));
        assertFalse(Rules.fresh(ID,null,"FREE",true,1,2));
        assertFalse(Rules.fresh(ID,ID,"FREE",true,10,1));
        assertFalse(Rules.fresh("bad","bad","FREE",true,1,2));
    }
    @Test public void safePrint(){
        String[] options={"blue","yellow"};
        String paper=Rules.forPrint("Colour?",options,"secret",false);
        assertFalse(paper.contains("secret"));assertTrue(paper.contains("B)  yellow"));
        assertTrue(Rules.forPrint("Colour?",options,"secret",true).contains("secret"));
    }
    @Test public void adaptiveSelection(){
        assertEquals(0,Rules.adaptiveCount(0,0,7));
        assertEquals(3,Rules.adaptiveCount(2,6,10));
        assertEquals(5,Rules.adaptiveCount(3,6,8));
        assertEquals(10,Rules.adaptiveCount(9,10,12));
        assertEquals(2,Rules.adaptiveCount(10,10,2));
    }
    @Test public void profileWritesNeverRequestPrivateColumns(){
        assertEquals("id=eq."+ID+"&select=id",Rules.profileWriteFilter(ID,ID));
        assertThrows(IllegalArgumentException.class,()->Rules.profileWriteFilter(ID,"12345678-aaaa-4444-8bcd-aabbccddeeee"));
        assertThrows(IllegalArgumentException.class,()->Rules.profileWriteFilter("", ""));
        assertThrows(IllegalArgumentException.class,()->Rules.profileWriteFilter(null,null));
        assertThrows(IllegalArgumentException.class,()->Rules.profileWriteFilter(ID+"&select=*",ID+"&select=*"));
    }
    @Test public void counts(){
        assertThrows(IllegalArgumentException.class,()->Rules.count("5.2",50));
        assertThrows(IllegalArgumentException.class,()->Rules.count("21",20));
        assertThrows(IllegalArgumentException.class,()->Rules.count("-1",20));
        assertEquals(20,Rules.count("20",20));
    }
    @Test public void gates(){
        assertFalse(Rules.supports("https","auth","/callback"));
        assertTrue(Rules.supports("study.ilmai.mobile","auth","/callback"));
        assertNotEquals(Rules.fileName(ID,"tutor"),Rules.fileName("other","tutor"));
    }
    @Test public void moduleSearch(){
        assertTrue(Rules.matchesQuery("Age Counter - Calculate your age", "AGE counter"));
        assertTrue(Rules.matchesQuery("Space Exploration Plants", "  space   plants "));
        assertTrue(Rules.matchesQuery("Study planner",""));
        assertFalse(Rules.matchesQuery("AI tutor","teacher paper"));
    }
    @Test public void progress(){
        assertEquals(0,Rules.percent(0,0));assertEquals(75,Rules.percent(3,4));
        assertEquals(90,Rules.interval(60,true));assertEquals(0,Rules.interval(1,false));
    }
}
