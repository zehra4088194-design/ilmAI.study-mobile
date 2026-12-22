package study.ilmai.mobile;

import org.junit.Test;
import static org.junit.Assert.*;

public class SpaceSearchTest {
    @Test public void aliasesAndTopics(){
        for(String q:new String[]{"Voygar 1","Voyager1","voyager-1","VOYGER 1","وائجر 1"})
            assertEquals("voyager 1",SpaceTopic.normalize(q));
        for(SpaceTopic t:SpaceTopic.values()){
            assertSame(t,SpaceTopic.at(t.index));
            assertTrue(t.matches(t.title));
        }
        assertTrue(SpaceTopic.GALAXY.matches("Milky Way"));
        assertTrue(SpaceTopic.FABRIC.matches("space time"));
        assertTrue(SpaceTopic.ROCKET.matches("rocket"));
    }
    @Test public void encounterAndEscape(){
        ProbeTrack track=new ProbeTrack(new double[][]{{0,1,0,0},{100,0,3,4}},3.58);
        assertArrayEquals(new double[]{.5,1.5,2},track.at(50),1e-6);
        assertEquals(5,ProbeTrack.radius(track.at(100)),1e-6);
        assertEquals(5+4*3.58,ProbeTrack.radius(track.at(1561)),1e-6);
    }
}
