package study.ilmai.mobile;

final class LabPhysics {
    static final double EARTH_MU=398600.4418;
    static double orbitalSpeed(double altitude){return Math.sqrt(EARTH_MU/(6371+altitude));}
    static double minutes(double altitude){return 2*Math.PI*(6371+altitude)/orbitalSpeed(altitude)/60;}
    static double transferDays(double au){return 365.256/2*Math.pow((1+au)/2,1.5);}
    static double gamma(double beta){return 1/Math.sqrt(1-beta*beta);}
    static double rocket(double massRatio,double impulse){return 9.80665*impulse*Math.log(massRatio);}
    static double schwarzschild(double solarMass){return 2.95325*solarMass;}
    static double flux(double luminosity,double au){return luminosity/(au*au);}
}
