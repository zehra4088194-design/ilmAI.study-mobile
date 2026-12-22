package study.ilmai.mobile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

final class LudoBoard extends View {
    private static final int[] COLORS = {0xffe11d48,0xff059669,0xffd97706,0xff0284c7};
    private static final int[][] PATH = {
        {6,1},{6,2},{6,3},{6,4},{6,5},{5,6},{4,6},{3,6},{2,6},{1,6},{0,6},{0,7},{0,8}
    };
    private final int[][] tokens;
    private final int seats;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    LudoBoard(Context context,int[][] positions,int count) {
        super(context);
        tokens=positions;
        seats=count;
        paint.setTextAlign(Paint.Align.CENTER);
    }

    @Override protected void onMeasure(int width,int height) {
        int size=MeasureSpec.getSize(width);
        setMeasuredDimension(size,size);
    }

    @Override protected void onDraw(Canvas canvas) {
        float cell=getWidth()/15f;
        canvas.scale(cell,cell);
        canvas.drawColor(0xfff1f5f9);
        for(int side=0;side<4;side++){
            canvas.save();
            canvas.rotate(side*90,7.5f,7.5f);
            paint.setColor(COLORS[side]);
            canvas.drawRect(0,0,6,6,paint);
            paint.setColor(Color.WHITE);
            canvas.drawRoundRect(.6f,.6f,5.4f,5.4f,.5f,.5f,paint);
            for(int i=0;i<13;i++){
                int x=PATH[i][1],y=PATH[i][0];
                paint.setColor(i==0?COLORS[side]:i==8?0xff94a3b8:0xffffffff);
                canvas.drawRect(x+.04f,y+.04f,x+.96f,y+.96f,paint);
            }
            paint.setColor(COLORS[side]);
            for(int x=1;x<=5;x++)canvas.drawRect(x+.04f,7.04f,x+.96f,7.96f,paint);
            canvas.restore();
        }
        for(int side=0;side<seats;side++){
            for(int i=0;i<4;i++){
                int position=tokens[side][i];
                float x=2+2*(i%2),y=2+2*(i/2);
                int rotation=side;
                if(position>=52){
                    x=position-52+1.5f;
                    y=7.5f;
                } else if(position>=0){
                    int[] point=PATH[position%13];
                    x=point[1]+.5f;
                    y=point[0]+.5f;
                    rotation+=position/13;
                }
                canvas.save();
                canvas.rotate(rotation*90,7.5f,7.5f);
                canvas.translate(x,y);
                canvas.rotate(-rotation*90);
                paint.setColor(0xff1e293b);
                canvas.drawCircle(0,0,.49f,paint);
                paint.setColor(COLORS[side]);
                canvas.drawCircle(0,0,.42f,paint);
                paint.setColor(Color.WHITE);
                paint.setTextSize(.61f);
                canvas.drawText(String.valueOf(i+1),0,.21f,paint);
                canvas.restore();
            }
        }
    }
}
