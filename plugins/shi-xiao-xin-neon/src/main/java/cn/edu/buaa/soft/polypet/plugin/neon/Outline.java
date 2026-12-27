package cn.edu.buaa.soft.polypet.plugin.neon;

import javafx.scene.image.*;

/** 按格处理。只从透明区域向内搜索浅色底边，深色线稿内的颜色原样保留。 */
final class Outline {
    private Outline() {}

    static Image clean(Image sheet,int left,int top,int w,int h) {
        int n=w*h;
        int[] argb=new int[n], queue=new int[n], alpha=new int[n];
        sheet.getPixelReader().getPixels(left,top,w,h,PixelFormat.getIntArgbInstance(),argb,0,w);
        int end=0;
        int[] distance=new int[n];
        for(int i=0;i<n;i++) {
            alpha[i]=argb[i]>>>24;
            if(alpha[i]<18) {
                queue[end++]=i;
                distance[i]=1;
                alpha[i]=0;
            }
        }
        int[] offsets={-1,1,-w,w,-w-1,-w+1,w-1,w+1};
        for(int pos=0;pos<end;pos++) {
            int i=queue[pos];
            if(distance[i]>=10) continue;
            for(int step:offsets) {
                int j=i+step;
                if(j<0 || j>=n || distance[j]!=0 || Math.abs(i%w-j%w)>1) continue;
                int c=argb[j], r=c>>16&255, g=c>>8&255, b=c&255;
                int light=Math.min(r,Math.min(g,b));
                if(light>155 || alpha[j]<80 || (g>150 && g>r+60 && g>b+60)) {
                    alpha[j]=0;
                    distance[j]=distance[i]+1;
                    queue[end++]=j;
                } else if(light>18 && (light>85 || Math.max(r,Math.max(g,b))-light<45)) {
                    // 由浅色底反推外层黑色线稿覆盖率，避免留下灰白像素。
                    alpha[j]=(255-light)*alpha[j]/255;
                    distance[j]=11;
                    argb[j]=0xff10141d;
                }
            }
        }
        int[] out=new int[n];
        for(int y=1;y<h-1;y++) for(int x=1;x<w-1;x++) {
            int i=y*w+x;
            int sum=0;
            boolean edge=false;
            for(int a=-1;a<=1;a++) for(int b=-1;b<=1;b++) {
                int v=alpha[i+a*w+b];
                edge|=v==0;
                sum+=v*(a==0?4:1)*(b==0?4:1);
            }
            if(!edge) { out[i]=alpha[i]<<24 | (argb[i]&0xffffff); continue; }
            int coverage=(sum+18)/36;
            coverage=Math.clamp((coverage-128)*12/10+128,0,255);
            if(coverage<14) coverage=0;
            int rgb=alpha[i]==0?0x10141d:argb[i]&0xffffff;
            out[i]=coverage<<24|rgb;
        }
        var result=new WritableImage(w,h);
        result.getPixelWriter().setPixels(0,0,w,h,PixelFormat.getIntArgbInstance(),out,0,w);
        return result;
    }
}
