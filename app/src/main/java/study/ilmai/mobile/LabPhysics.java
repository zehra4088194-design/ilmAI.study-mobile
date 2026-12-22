package study.ilmai.mobile;

final class LabPhysics {
    static final double EARTH_MU=398600.4418;
    static double orbitalSpeed(double altitude){return Math.sqrt(EARTH_MU/(6371+altitude));}
    static double minutes(double altitude){return 2*Math.PI*(6371+altitude)/orbitalSpeed(altitude)/60;}
    static double transferDays(double au){return 365.256/2*Math.pow((1+au)/2,1.5);}
    // Signed eccentricity keeps departure at the same end for inward transfers.
    static double transferAngle(double au,double fraction){
        double e=(au-1)/(au+1),mean=Math.PI*fraction,lo=0,hi=Math.PI;
        for(int i=0;i<36;i++){
            double angle=(lo+hi)/2;
            if(angle-e*Math.sin(angle)<mean)lo=angle;else hi=angle;
        }
        return (lo+hi)/2;
    }
    static double transferDeltaV(double au){
        double departure=Math.abs(Math.sqrt(2*au/(1+au))-1);
        double arrival=Math.abs(1-Math.sqrt(2/(1+au)))/Math.sqrt(au);
        return 29.7847*(departure+arrival);
    }
    static double gamma(double beta){return 1/Math.sqrt(1-beta*beta);}
    static double rocket(double massRatio,double impulse){return 9.80665*impulse*Math.log(massRatio);}
    static double schwarzschild(double solarMass){return 2.95325*solarMass;}
    static double flux(double luminosity,double au){return luminosity/(au*au);}
}
