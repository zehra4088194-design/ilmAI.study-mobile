package study.ilmai.mobile;

import android.graphics.*;
import android.view.View;
import android.widget.*;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.json.*;
import static study.ilmai.mobile.Labs.format;

final class ProbeMap extends View {
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ProbeTrack track;
    private final String title;
    private final double[][] points;
    private long day;
    private double[] position;
    private final int today;
    ProbeMap(MainActivity a,JSONObject item){
        super(a);
        title=item.optString("title");
        JSONArray path=item.optJSONArray("track");
        points=new double[path.length()][4];
        for(int i=0;i<points.length;i++)for(int j=0;j<4;j++)points[i][j]=path.optJSONArray(i).optDouble(j);
        track=new ProbeTrack(points,item.optJSONObject("escape").optDouble("v"));
        today=(int)LocalDate.now(ZoneOffset.UTC).toEpochDay();
        a.body.addView(this,-1,a.dp(265));
        TextView date=a.text("",18,a.ink,true);a.put(date);
        TextView distance=a.note("");
        int start=(int)points[0][0];
        SeekBar time=new SeekBar(a);time.setContentDescription("Mission date");
        time.setMax(Math.max(today,(int)points[points.length-1][0])+3652-start);
        time.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int value,boolean touch){
                day=start+value;position=track.at(day);
                double r=ProbeTrack.radius(position);
                date.setText((day==today?"Today · ":"")+LocalDate.ofEpochDay(day)+" UTC");
                String info=format("%.2f AU from the Sun · %.2f billion km\nLight travel time from the Sun · %.2f hours",r,r*.1495978707,r*499.005/3600);
                distance.setText(info);setContentDescription(title+" · "+date.getText()+" · "+info);invalidate();
            }
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        a.put(time);time.setProgress(Math.max(1,today-start));
        a.pair("Launch",()->time.setProgress(0),"Today",()->time.setProgress(today-start));
        a.note("Estimated position, not live telemetry. The map looks down on the Solar System. Distances include motion above and below this plane. The model joins mission milestones, then assumes constant outward speed.");
    }
    @Override protected void onDraw(Canvas canvas){
        if(position==null)return;
        float w=getWidth(),h=getHeight(),cx=w/2,cy=h/2;
        pen.setColor(0xff081831);pen.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(0,0,w,h,32,32,pen);
        float scale=(float)(Math.min(w,h)*.37/Math.max(36,ProbeTrack.radius(position)));
        pen.setTextSize(getResources().getDisplayMetrics().scaledDensity*12);
        pen.setStrokeWidth(2);
        for(int radius:new int[]{30,121}){
            if(radius*scale>h*.4f)continue;
            pen.setStyle(Paint.Style.STROKE);pen.setColor(0xff3c6591);
            canvas.drawCircle(cx,cy,scale*radius,pen);
            pen.setStyle(Paint.Style.FILL);pen.setColor(0xff9fc3ec);
            canvas.drawText(radius+" AU",cx+5,cy-radius*scale-4,pen);
        }
        Path path=new Path();
        path.moveTo(cx+(float)points[0][1]*scale,cy-(float)points[0][2]*scale);
        for(double[] p:points)if(p[0]<=day)path.lineTo(cx+(float)p[1]*scale,cy-(float)p[2]*scale);
        float x=cx+(float)position[0]*scale,y=cy-(float)position[1]*scale;
        path.lineTo(x,y);pen.setStyle(Paint.Style.STROKE);pen.setColor(0xff64e4ce);canvas.drawPath(path,pen);
        pen.setStyle(Paint.Style.FILL);pen.setColor(0xffffc052);canvas.drawCircle(cx,cy,10,pen);
        canvas.drawText("Sun",cx+14,cy+pen.getTextSize(),pen);
        pen.setColor(0xff64e4ce);canvas.drawCircle(x,y,8,pen);
        canvas.drawText(title,Math.max(8,Math.min(x+10,w-pen.measureText(title)-8)),y-10,pen);
    }
}
