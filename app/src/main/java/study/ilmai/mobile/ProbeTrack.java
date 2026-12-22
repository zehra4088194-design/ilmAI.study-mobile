package study.ilmai.mobile;

/** Sun-centred ecliptic coordinates, in AU. Dates use UTC epoch days. */
final class ProbeTrack {
    private final double[][] points;
    private final double auPerYear;
    ProbeTrack(double[][] points,double auPerYear){
        this.points=points;this.auPerYear=auPerYear;
    }
    static double radius(double[] p){return Math.hypot(Math.hypot(p[0],p[1]),p[2]);}
    double[] at(long day){
        double[] p=new double[3];
        for(int i=1;i<points.length;i++){
            double[] a=points[i-1],b=points[i];
            if(day>b[0])continue;
            double f=Math.max(0,(day-a[0])/(b[0]-a[0]));
            for(int j=0;j<3;j++)p[j]=a[j+1]+f*(b[j+1]-a[j+1]);
            return p;
        }
        double[] last=points[points.length-1];
        System.arraycopy(last,1,p,0,3);
        double growth=auPerYear*(day-last[0])/365.25/radius(p);
        for(int j=0;j<3;j++)p[j]*=1+growth;
        return p;
    }
}
