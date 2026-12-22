package study.ilmai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;

public class SimulationTest {
    @Test public void transferOrbit(){
        assertEquals(0,LabPhysics.transferDeltaV(1),1e-9);
        assertEquals(5.59,LabPhysics.transferDeltaV(1.524),.03);
        for(double au:new double[]{.3,1,1.524,30})for(int i=0;i<=10;i++){
            double angle=LabPhysics.transferAngle(au,i/10.);
            assertEquals(Math.PI*i/10,angle-(au-1)/(au+1)*Math.sin(angle),1e-9);
        }
    }
    @Test public void allModesAndPractice(){
        assertEquals(14,Race.MODES.length);
        for(int m=0;m<14;m++){
            Race r=new Race(m,Race.track(m,0,0,20500),58,1,new int[4]);
            for(int i=0;i<60*150;i++)r.step(1f/60);
            assertEquals(Race.MODES[m],m!=10,r.finished);
            assertTrue(r.speed>0);
            if(m!=10){
                float stopped=r.time;r.step(1);assertEquals(stopped,r.time,0);
            }
        }
    }
    @Test public void racingCalendarAndTour(){
        assertEquals(9,Race.track(13,1,0,100));
        assertEquals(8,Race.track(12,1,0,100));
        assertEquals(6,Race.track(12,1,2,100));
        assertEquals(3,Race.track(8,1,0,103));
        assertEquals(5,Race.track(9,1,0,103));
        assertEquals("Solara XR",Race.name(58));
        assertEquals(347,Race.top(58));
        java.util.Set<String> fleet=new java.util.HashSet<>();
        for(int i=0;i<60;i++)fleet.add(Race.name(i));
        assertEquals(60,fleet.size());
    }
    @Test public void driftAndNitro(){
        Race r=new Race(4,0,3,1,new int[4]);
        r.sliding=true;r.target=.5f;r.boost=true;
        for(int i=0;i<900;i++)r.step(1f/60);
        assertTrue(r.success());
        assertEquals(1,r.boosts);
        assertTrue(r.nitro>=0&&r.nitro<=100);
        r.sliding=false;r.boost=false;r.brake=true;
        for(int i=0;i<200;i++)r.step(1f/60);
        assertEquals(0,r.speed,0);
    }
    @Test public void eliminationStopsLastDriver(){
        for(int mode:new int[]{3,6}){
            Race r=new Race(mode,9,58,1,new int[4]);
            r.brake=true;
            for(int i=0;i<1800;i++)r.step(1f/60);
            assertTrue(r.eliminated);
            assertTrue(r.finished);
            assertFalse(r.success());
        }
    }
    @Test public void manualThrottle(){
        Race r=new Race(11,0,0,1,new int[4]);r.manual=true;
        for(int i=0;i<120;i++)r.step(1f/60);
        assertEquals(0,r.distance,0);r.gas=true;
        for(int i=0;i<120;i++)r.step(1f/60);
        assertTrue(r.distance>0);float speed=r.speed;r.gas=false;r.step(.05f);assertTrue(r.speed<speed);
    }
    @Test public void orbitalReferenceValues(){
        assertEquals(7.67,LabPhysics.orbitalSpeed(400),.01);
        assertEquals(92.4,LabPhysics.minutes(400),.2);
        assertEquals(259,LabPhysics.transferDays(1.524),.5);
        assertEquals(1.66667,LabPhysics.gamma(.8),.0001);
        assertEquals(.25,LabPhysics.flux(1,2),.001);
        assertEquals(29.53,LabPhysics.schwarzschild(10),.01);
        assertEquals(0,LabPhysics.rocket(1,300),0);
    }
}
